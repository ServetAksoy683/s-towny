package com.stowny.managers;

import com.destroystokyo.paper.event.player.PlayerSetSpawnEvent;
import com.stowny.STowny;
import com.stowny.model.ChunkPos;
import com.stowny.model.Town;
import com.stowny.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.DoubleChest;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.InventoryHolder;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Misafir (ziyaretci) sistemi.
 *
 * /st guest <Kasaba> [gun]      basvuru (gun = Minecraft gunu, 1 gun = guest.minutes-per-day gercek dakika)
 * /st guest confirm <oyuncu>    kasaba sahibi onaylar
 * /st guest reject <oyuncu>     reddeder
 * /st guest past                bekleyen basvurular
 * /st guest touch               sahibin dokundugu nesne/varlik misafirlere acilir (tekrar dokunmak izni kaldirir)
 * /st guest list | kick <oyuncu>
 *
 * Misafir: kapi/gecit/yatak kullanabilir, dokunulan nesneleri acabilir. Yatak spawn noktasi olmaz.
 * Sure bitince izinler tamamen kalkar. Kayit: guests.yml
 */
public class GuestManager implements Listener {

    private static final Set<String> RESERVED = Set.of("confirm", "reject", "past", "touch", "list", "kick", "clear",
            "onayla", "reddet", "bekleyen", "dokun", "liste", "cikar", "temizle", "help", "yardim");

    private static final class Guest {
        String name;
        long expires;
        long total;
        int days;
        int warned = Integer.MAX_VALUE;
    }

    private static final class Request {
        final String name;
        final int days;
        final long at;

        Request(String name, int days, long at) {
            this.name = name;
            this.days = days;
            this.at = at;
        }
    }

    private final STowny plugin;
    private final File file;
    private final Map<String, Map<UUID, Guest>> active = new HashMap<>();
    private final Map<String, Map<UUID, Request>> pending = new HashMap<>();
    private final Map<String, Set<String>> touchedBlocks = new HashMap<>();
    private final Map<String, Set<UUID>> touchedEntities = new HashMap<>();
    private final Map<UUID, Long> touchMode = new HashMap<>();
    private final Map<String, Long> debounce = new HashMap<>();
    private final Map<String, Long> applyCooldown = new HashMap<>();

    public GuestManager(STowny plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "guests.yml");
        load();
    }

    public static boolean isReserved(String townName) {
        return townName != null && RESERVED.contains(townName.toLowerCase(Locale.ROOT));
    }

    public void startTask() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 100L, 100L);
    }

    // ----------------------------- ayarlar -----------------------------

    private long dayMs() {
        return Math.max(1000L, (long) (plugin.getConfig().getDouble("guest.minutes-per-day", 20) * 60_000L));
    }

    private int maxDays() {
        return Math.max(1, plugin.getConfig().getInt("guest.max-days", 30));
    }

    private String daysText(int days) {
        return days + " Minecraft günü <gray>(≈ " + Msg.time(days * dayMs()) + ")";
    }

    private static String key(Town t) {
        return t.name.toLowerCase();
    }

    private static String key(String townName) {
        return townName.toLowerCase();
    }

    // ----------------------------- sorgular (koruma sistemi kullanir) -----------------------------

    private Guest activeOf(Town t, UUID id) {
        Map<UUID, Guest> m = active.get(key(t));
        if (m == null) return null;
        Guest g = m.get(id);
        return g != null && g.expires > System.currentTimeMillis() ? g : null;
    }

    public boolean isGuest(UUID id, Town t) {
        return t != null && activeOf(t, id) != null;
    }

    public boolean isTouched(Town t, Block b) {
        Set<String> s = touchedBlocks.get(key(t));
        if (s == null || s.isEmpty()) return false;
        for (Block h : halves(b)) {
            if (s.contains(bkey(h))) return true;
        }
        return false;
    }

    public boolean isTouched(Town t, Entity e) {
        Set<UUID> s = touchedEntities.get(key(t));
        return s != null && s.contains(e.getUniqueId());
    }

    public boolean inTouchMode(Player p) {
        Long until = touchMode.get(p.getUniqueId());
        if (until == null) return false;
        if (until < System.currentTimeMillis()) {
            touchMode.remove(p.getUniqueId());
            return false;
        }
        return true;
    }

    private static String bkey(Block b) {
        return b.getWorld().getName() + ";" + b.getX() + ";" + b.getY() + ";" + b.getZ();
    }

    /** Blogun kendisi; buyuk sandiksa (her tur sandik) iki yarisi birlikte. */
    public static List<Block> halves(Block b) {
        List<Block> out = new ArrayList<>(2);
        out.add(b);
        BlockState st = b.getState();
        if (st instanceof Chest chest) {
            InventoryHolder h = chest.getInventory().getHolder();
            if (h instanceof DoubleChest dc) {
                addHalf(out, dc.getLeftSide());
                addHalf(out, dc.getRightSide());
            }
        }
        return out;
    }

    private static void addHalf(List<Block> out, InventoryHolder h) {
        if (h instanceof BlockState bs) {
            Block o = bs.getBlock();
            if (!out.contains(o)) out.add(o);
        }
    }

    private Town townAt(Location l) {
        if (l == null || l.getWorld() == null) return null;
        String owner = plugin.data().getClaimOwner(new ChunkPos(l.getWorld().getName(), l.getBlockX() >> 4, l.getBlockZ() >> 4));
        return owner == null ? null : plugin.data().getTown(owner);
    }

    // ----------------------------- komutlar -----------------------------

    public void command(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) {
            Msg.send(s, "<red>Bu komut sadece oyuncular içindir.");
            return;
        }
        if (a.length == 0) {
            help(p);
            return;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "confirm", "onayla" -> confirm(p, a);
            case "reject", "reddet" -> reject(p, a);
            case "past", "bekleyen", "bekleyenler" -> past(p);
            case "touch", "dokun" -> touch(p, a);
            case "list", "liste" -> list(p);
            case "kick", "cikar" -> kick(p, a);
            case "help", "yardim" -> help(p);
            default -> apply(p, a);
        }
    }

    private void help(Player p) {
        Msg.send(p, "<gold><bold>🏠 Misafir Sistemi");
        Msg.send(p, "<yellow>/st guest <KasabaAdı> [gün] <gray>- ziyaretçi başvurusu (gün = Minecraft günü)");
        Msg.send(p, "<yellow>/st guest confirm <oyuncu> <gray>- başvuruyu onayla (kasaba sahibi)");
        Msg.send(p, "<yellow>/st guest reject <oyuncu> <gray>- başvuruyu reddet");
        Msg.send(p, "<yellow>/st guest past <gray>- bekleyen başvurular");
        Msg.send(p, "<yellow>/st guest touch <gray>- dokunduğun nesneyi misafirlere aç/kapat");
        Msg.send(p, "<yellow>/st guest list <gray>- aktif misafirler");
        Msg.send(p, "<yellow>/st guest kick <oyuncu> <gray>- misafirliği bitir");
    }

    private Town mayorTown(Player p) {
        Town t = plugin.data().getTownOfPlayer(p.getUniqueId());
        if (t == null || !t.mayor.equals(p.getUniqueId())) {
            Msg.send(p, "<red>Bu komutu sadece kasaba sahibi (belediye başkanı) kullanabilir.");
            return null;
        }
        return t;
    }

    private void apply(Player p, String[] a) {
        Town t = plugin.data().getTown(a[0]);
        if (t == null) {
            Msg.send(p, "<red>Kasaba bulunamadı: <white>" + Msg.esc(a[0]) + "<gray>. Komutlar için: <white>/st guest");
            return;
        }
        UUID id = p.getUniqueId();
        if (t.isResident(id)) {
            Msg.send(p, "<red>Zaten bu kasabanın sakinisin.");
            return;
        }
        int days = 1;
        if (a.length >= 2) {
            try {
                days = Integer.parseInt(a[1]);
            } catch (NumberFormatException ex) {
                Msg.send(p, "<red>Gün sayısı bir sayı olmalı. <gray>Kullanım: <white>/st guest " + Msg.esc(t.name) + " <gün>");
                return;
            }
        }
        if (days < 1 || days > maxDays()) {
            Msg.send(p, "<red>Gün sayısı 1 ile " + maxDays() + " arasında olmalı.");
            return;
        }
        Guest cur = activeOf(t, id);
        if (cur != null) {
            Msg.send(p, "<yellow>Zaten <white>" + Msg.esc(t.name) + "<yellow> kasabasında misafirsin. Kalan süre: <white>"
                    + Msg.time(cur.expires - System.currentTimeMillis()));
            return;
        }
        long now = System.currentTimeMillis();
        String ck = id + "|" + key(t);
        Long last = applyCooldown.get(ck);
        if (last != null && now - last < 30_000L) {
            Msg.send(p, "<red>Çok sık başvuru yapıyorsun, biraz bekle.");
            return;
        }
        applyCooldown.put(ck, now);

        pending.computeIfAbsent(key(t), k -> new HashMap<>()).put(id, new Request(p.getName(), days, now));
        save();

        Msg.send(p, "<green>✔ Başvurun <white>" + Msg.esc(t.name) + "<green> kasabasına gönderildi: <white>" + daysText(days));
        Msg.send(p, "<gray>Kasaba sahibi onaylayınca bildirim alacaksın.");

        String n = p.getName();
        plugin.notices().send(t.mayor, "<gold><bold>🏠 Ziyaretçi başvurusu <gray>» <yellow>" + Msg.esc(n)
                + "<gray> kasabanda <white>" + daysText(days) + "<gray> kalmak istiyor. "
                + "<click:run_command:'/st guest confirm " + n + "'><green>[Onayla]</green></click> "
                + "<click:run_command:'/st guest reject " + n + "'><red>[Reddet]</red></click>");
    }

    private Map.Entry<UUID, Request> findPending(Town t, String name) {
        Map<UUID, Request> m = pending.get(key(t));
        if (m == null) return null;
        for (Map.Entry<UUID, Request> en : m.entrySet()) {
            if (en.getValue().name.equalsIgnoreCase(name)) return en;
        }
        return null;
    }

    private Map.Entry<UUID, Request> pickPending(Player p, Town t, String[] a, String usage) {
        if (a.length >= 2) {
            Map.Entry<UUID, Request> en = findPending(t, a[1]);
            if (en == null) {
                Msg.send(p, "<red>Bu isimde bekleyen başvuru yok: <white>" + Msg.esc(a[1]) + "<gray>. Liste: <white>/st guest past");
            }
            return en;
        }
        Map<UUID, Request> m = pending.get(key(t));
        if (m != null && m.size() == 1) return m.entrySet().iterator().next();
        Msg.send(p, "<yellow>Kullanım: <white>" + usage);
        return null;
    }

    private void confirm(Player p, String[] a) {
        Town t = mayorTown(p);
        if (t == null) return;
        Map.Entry<UUID, Request> en = pickPending(p, t, a, "/st guest confirm <oyuncu>");
        if (en == null) return;
        UUID target = en.getKey();
        Request r = en.getValue();
        pending.get(key(t)).remove(target);
        if (t.isResident(target)) {
            save();
            Msg.send(p, "<yellow>Bu oyuncu zaten kasabanın sakini.");
            return;
        }
        long total = r.days * dayMs();
        Guest g = new Guest();
        g.name = r.name;
        g.days = r.days;
        g.total = total;
        g.expires = System.currentTimeMillis() + total;
        active.computeIfAbsent(key(t), k -> new HashMap<>()).put(target, g);
        save();

        Msg.send(p, "<green>✔ <white>" + Msg.esc(r.name) + "<green> misafir olarak onaylandı: <white>" + daysText(r.days));
        plugin.notices().send(target, "<green><bold>🏠 Başvurun onaylandı! <yellow>" + Msg.esc(t.name)
                + "<gray> kasabasında <white>" + daysText(r.days) + "<gray> misafirsin. "
                + "Kapıları ve yatakları kullanabilir, kasaba sahibinin izin verdiği nesnelere dokunabilirsin.");
    }

    private void reject(Player p, String[] a) {
        Town t = mayorTown(p);
        if (t == null) return;
        Map.Entry<UUID, Request> en = pickPending(p, t, a, "/st guest reject <oyuncu>");
        if (en == null) return;
        pending.get(key(t)).remove(en.getKey());
        save();
        Msg.send(p, "<yellow>✘ <white>" + Msg.esc(en.getValue().name) + "<yellow> adlı oyuncunun başvurusu reddedildi.");
        plugin.notices().send(en.getKey(), "<red><bold>🏠 Başvurun reddedildi. <yellow>" + Msg.esc(t.name)
                + "<gray> kasabası misafir olarak kabul etmedi.");
    }

    private void past(Player p) {
        Town t = mayorTown(p);
        if (t == null) return;
        cleanRequests();
        Map<UUID, Request> m = pending.get(key(t));
        if (m == null || m.isEmpty()) {
            Msg.send(p, "<gray>Bekleyen misafir başvurusu yok.");
            return;
        }
        long now = System.currentTimeMillis();
        Msg.send(p, "<gold><bold>🏠 Bekleyen başvurular <gray>(" + m.size() + ")");
        for (Request r : m.values()) {
            Msg.send(p, "<yellow>• " + Msg.esc(r.name) + " <gray>- <white>" + daysText(r.days) + " <dark_gray>(" + Msg.time(now - r.at) + " önce) "
                    + "<click:run_command:'/st guest confirm " + r.name + "'><green>[Onayla]</green></click> "
                    + "<click:run_command:'/st guest reject " + r.name + "'><red>[Reddet]</red></click>");
        }
    }

    private void list(Player p) {
        Town t = mayorTown(p);
        if (t == null) return;
        Map<UUID, Guest> m = active.get(key(t));
        long now = System.currentTimeMillis();
        boolean any = false;
        if (m != null) {
            for (Guest g : m.values()) {
                if (g.expires <= now) continue;
                if (!any) Msg.send(p, "<gold><bold>🏠 Aktif misafirler");
                any = true;
                Msg.send(p, "<yellow>• " + Msg.esc(g.name) + " <gray>- kalan: <white>" + Msg.time(g.expires - now));
            }
        }
        if (!any) Msg.send(p, "<gray>Aktif misafir yok.");
    }

    private void kick(Player p, String[] a) {
        Town t = mayorTown(p);
        if (t == null) return;
        if (a.length < 2) {
            Msg.send(p, "<yellow>Kullanım: <white>/st guest kick <oyuncu>");
            return;
        }
        Map<UUID, Guest> m = active.get(key(t));
        UUID found = null;
        if (m != null) {
            for (Map.Entry<UUID, Guest> en : m.entrySet()) {
                if (en.getValue().name.equalsIgnoreCase(a[1])) {
                    found = en.getKey();
                    break;
                }
            }
        }
        if (found == null) {
            Msg.send(p, "<red>Bu isimde aktif misafir yok: <white>" + Msg.esc(a[1]));
            return;
        }
        Guest g = m.remove(found);
        save();
        Msg.send(p, "<yellow>✘ <white>" + Msg.esc(g.name) + "<yellow> adlı misafirin izinleri kaldırıldı.");
        plugin.notices().send(found, "<red><bold>🏠 <yellow>" + Msg.esc(t.name)
                + "<red> kasabasındaki misafirliğin sona erdirildi. <gray>Artık izinlerin yok.");
    }

    private void touch(Player p, String[] a) {
        Town t = mayorTown(p);
        if (t == null) return;
        if (a.length >= 2 && (a[1].equalsIgnoreCase("clear") || a[1].equalsIgnoreCase("temizle"))) {
            touchedBlocks.remove(key(t));
            touchedEntities.remove(key(t));
            save();
            Msg.send(p, "<yellow>Misafirlere açılan tüm nesneler sıfırlandı.");
            return;
        }
        if (inTouchMode(p)) {
            touchMode.remove(p.getUniqueId());
            Msg.send(p, "<yellow>Dokunma modu kapatıldı.");
            return;
        }
        int secs = Math.max(5, plugin.getConfig().getInt("guest.touch-seconds", 60));
        touchMode.put(p.getUniqueId(), System.currentTimeMillis() + secs * 1000L);
        Msg.send(p, "<green>✔ Dokunma modu açık <gray>(" + secs + " sn).");
        Msg.send(p, "<gray>Misafirlerin kullanabilmesini istediğin <white>sandık, fırın, düğme, köylü, zırh askısı<gray> vb. nesneye <white>sağ tıkla<gray>.");
        Msg.send(p, "<gray>Aynı nesneye tekrar dokunursan izin kalkar. Kapatmak için tekrar <white>/st guest touch<gray>, hepsini silmek için <white>/st guest touch clear<gray>.");
        Msg.send(p, "<dark_gray>Kapılar, geçitler ve yataklar zaten tüm misafirlere açıktır.");
    }

    // ----------------------------- dokunma (koruma dinleyicisi cagirir) -----------------------------

    private boolean debounced(String k) {
        long now = System.currentTimeMillis();
        Long last = debounce.get(k);
        if (last != null && now - last < 400L) return true;
        debounce.put(k, now);
        return false;
    }

    private static String pretty(String enumName) {
        return enumName.toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    public void touchBlock(Player p, Block b, boolean doorLike, boolean shop) {
        Town t = plugin.data().getTownOfPlayer(p.getUniqueId());
        if (t == null || !t.mayor.equals(p.getUniqueId())) {
            touchMode.remove(p.getUniqueId());
            return;
        }
        if (debounced(p.getUniqueId() + "|b|" + bkey(b))) return;
        if (shop) {
            Msg.send(p, "<red>Mağaza sandıkları misafirlere açılamaz.");
            return;
        }
        if (doorLike) {
            Msg.send(p, "<yellow>Kapılar, geçitler ve yataklar zaten tüm misafirlere açık.");
            return;
        }
        Town owner = townAt(b.getLocation());
        if (owner == null || !owner.name.equalsIgnoreCase(t.name)) {
            Msg.send(p, "<red>Bu nesne senin kasabanın arazisinde değil.");
            return;
        }
        Set<String> s = touchedBlocks.computeIfAbsent(key(t), k -> new HashSet<>());
        List<Block> hs = halves(b);
        boolean exists = false;
        for (Block h : hs) {
            if (s.contains(bkey(h))) exists = true;
        }
        String what = pretty(b.getType().name()) + (hs.size() > 1 ? " (büyük sandık)" : "");
        if (exists) {
            for (Block h : hs) s.remove(bkey(h));
            save();
            Msg.send(p, "<yellow>✘ <white>" + what + "<yellow> artık misafirlere kapalı.");
        } else {
            for (Block h : hs) s.add(bkey(h));
            save();
            Msg.send(p, "<green>✔ <white>" + what + "<green> misafirlerin kullanımına açıldı.");
        }
    }

    public void touchEntity(Player p, Entity en) {
        Town t = plugin.data().getTownOfPlayer(p.getUniqueId());
        if (t == null || !t.mayor.equals(p.getUniqueId())) {
            touchMode.remove(p.getUniqueId());
            return;
        }
        if (debounced(p.getUniqueId() + "|e|" + en.getUniqueId())) return;
        Town owner = townAt(en.getLocation());
        if (owner == null || !owner.name.equalsIgnoreCase(t.name)) {
            Msg.send(p, "<red>Bu varlık senin kasabanın arazisinde değil.");
            return;
        }
        Set<UUID> s = touchedEntities.computeIfAbsent(key(t), k -> new HashSet<>());
        String what = pretty(en.getType().name());
        if (s.remove(en.getUniqueId())) {
            save();
            Msg.send(p, "<yellow>✘ <white>" + what + "<yellow> artık misafirlere kapalı.");
        } else {
            s.add(en.getUniqueId());
            save();
            Msg.send(p, "<green>✔ <white>" + what + "<green> misafirlerin kullanımına açıldı.");
        }
    }

    // ----------------------------- sure takibi -----------------------------

    private void tick() {
        long now = System.currentTimeMillis();
        boolean changed = false;

        for (Iterator<Map.Entry<String, Map<UUID, Guest>>> ti = active.entrySet().iterator(); ti.hasNext(); ) {
            Map.Entry<String, Map<UUID, Guest>> te = ti.next();
            Town t = plugin.data().getTown(te.getKey());
            if (t == null) {
                ti.remove();
                changed = true;
                continue;
            }
            for (Iterator<Map.Entry<UUID, Guest>> gi = te.getValue().entrySet().iterator(); gi.hasNext(); ) {
                Map.Entry<UUID, Guest> ge = gi.next();
                Guest g = ge.getValue();
                long left = g.expires - now;
                if (left <= 0) {
                    gi.remove();
                    changed = true;
                    plugin.notices().send(ge.getKey(), "<red><bold>⌛ <yellow>" + Msg.esc(t.name)
                            + "<red> kasabasındaki misafirlik süren doldu. <gray>Artık izinlerin kalmadı.");
                    plugin.notices().send(t.mayor, "<gray>⌛ <white>" + Msg.esc(g.name) + "<gray> adlı misafirin süresi doldu.");
                    continue;
                }
                int th = nextWarn(g, left);
                if (th > 0) {
                    g.warned = th;
                    changed = true;
                    Player gp = Bukkit.getPlayer(ge.getKey());
                    if (gp != null && gp.isOnline()) {
                        Msg.send(gp, "<gold><bold>⏳ <yellow>" + Msg.esc(t.name) + "<gold> kasabasındaki misafirlik süren dolmak üzere: <white>"
                                + Msg.time(left) + " <gray>(≈ " + Msg.num(left / (double) dayMs()) + " Minecraft günü)");
                        gp.playSound(gp.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1f);
                    }
                }
            }
            if (te.getValue().isEmpty()) ti.remove();
        }

        if (cleanRequests()) changed = true;

        // Silinmis kasabalarin dokunma kayitlari
        if (touchedBlocks.keySet().removeIf(k -> plugin.data().getTown(k) == null)) changed = true;
        if (touchedEntities.keySet().removeIf(k -> plugin.data().getTown(k) == null)) changed = true;

        touchMode.values().removeIf(u -> u < now);
        debounce.values().removeIf(v -> now - v > 5000L);
        applyCooldown.values().removeIf(v -> now - v > 60_000L);

        if (changed) save();
    }

    /** Uyari esigi (dk): kalan sure esigin altinda, esik toplam sureden kucuk ve daha once uyarilmamissa. */
    private int nextWarn(Guest g, long left) {
        int best = 0;
        for (int m : plugin.getConfig().getIntegerList("guest.warn-minutes")) {
            long ms = m * 60_000L;
            if (m <= 0 || ms >= g.total || left > ms || m >= g.warned) continue;
            if (best == 0 || m < best) best = m;
        }
        return best;
    }

    /** Suresi dolmus / kasabasi silinmis basvurulari temizler. */
    private boolean cleanRequests() {
        long now = System.currentTimeMillis();
        long max = (long) (plugin.getConfig().getDouble("guest.request-expire-hours", 48) * 3_600_000L);
        boolean changed = false;
        for (Iterator<Map.Entry<String, Map<UUID, Request>>> ti = pending.entrySet().iterator(); ti.hasNext(); ) {
            Map.Entry<String, Map<UUID, Request>> te = ti.next();
            if (plugin.data().getTown(te.getKey()) == null) {
                ti.remove();
                changed = true;
                continue;
            }
            if (te.getValue().values().removeIf(r -> now - r.at > max)) changed = true;
            if (te.getValue().isEmpty()) ti.remove();
        }
        return changed;
    }

    public int pendingCount(Town t) {
        cleanRequests();
        Map<UUID, Request> m = pending.get(key(t));
        return m == null ? 0 : m.size();
    }

    // ----------------------------- kasaba silme / yeniden adlandirma -----------------------------

    public void purgeTown(String townName) {
        String k = key(townName);
        active.remove(k);
        pending.remove(k);
        touchedBlocks.remove(k);
        touchedEntities.remove(k);
        save();
    }

    public void renameTown(String oldName, String newName) {
        String o = key(oldName), n = key(newName);
        if (o.equals(n)) return;
        Map<UUID, Guest> a = active.remove(o);
        if (a != null) active.put(n, a);
        Map<UUID, Request> p = pending.remove(o);
        if (p != null) pending.put(n, p);
        Set<String> b = touchedBlocks.remove(o);
        if (b != null) touchedBlocks.put(n, b);
        Set<UUID> e = touchedEntities.remove(o);
        if (e != null) touchedEntities.put(n, e);
        save();
    }

    // ----------------------------- olaylar -----------------------------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            Town t = plugin.data().getTownOfPlayer(p.getUniqueId());
            if (t == null || !t.mayor.equals(p.getUniqueId())) return;
            int n = pendingCount(t);
            if (n > 0) {
                Msg.send(p, "<gold>🏠 Bekleyen <white>" + n + "<gold> misafir başvurun var. <gray>Görmek için: <white>/st guest past");
            }
        }, 100L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        touchMode.remove(e.getPlayer().getUniqueId());
    }

    /** Dokunulan blok kirilirsa kaydi silinir (yerine konan baska blok izinli sayilmasin). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (touchedBlocks.isEmpty()) return;
        Block b = e.getBlock();
        Town t = townAt(b.getLocation());
        if (t == null) return;
        Set<String> s = touchedBlocks.get(key(t));
        if (s != null && s.remove(bkey(b))) save();
    }

    /** Misafir yatagi kullanabilir ama orasi dogma noktasi olmaz. */
    @EventHandler(ignoreCancelled = true)
    public void onSetSpawn(PlayerSetSpawnEvent e) {
        Location l = e.getLocation();
        if (l == null) return;
        String cause = e.getCause().name();
        if (cause.equals("PLUGIN") || cause.equals("COMMAND")) return;
        Player p = e.getPlayer();
        Town t = townAt(l);
        if (t == null || !isGuest(p.getUniqueId(), t)) return;
        e.setCancelled(true);
        e.setNotifyPlayer(false);
        Msg.send(p, "<gray>Misafir olarak yatağı kullandın ama burası doğma noktan olmadı.");
    }

    // ----------------------------- kayit -----------------------------

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);

        ConfigurationSection a = y.getConfigurationSection("active");
        if (a != null) {
            for (String town : a.getKeys(false)) {
                ConfigurationSection ts = a.getConfigurationSection(town);
                if (ts == null) continue;
                for (String u : ts.getKeys(false)) {
                    try {
                        ConfigurationSection c = ts.getConfigurationSection(u);
                        if (c == null) continue;
                        Guest g = new Guest();
                        g.name = c.getString("name", "?");
                        g.expires = c.getLong("expires");
                        g.total = c.getLong("total");
                        g.days = c.getInt("days", 1);
                        g.warned = c.getInt("warned", Integer.MAX_VALUE);
                        active.computeIfAbsent(town, k -> new HashMap<>()).put(UUID.fromString(u), g);
                    } catch (IllegalArgumentException ignored) { }
                }
            }
        }

        ConfigurationSection p = y.getConfigurationSection("pending");
        if (p != null) {
            for (String town : p.getKeys(false)) {
                ConfigurationSection ts = p.getConfigurationSection(town);
                if (ts == null) continue;
                for (String u : ts.getKeys(false)) {
                    try {
                        ConfigurationSection c = ts.getConfigurationSection(u);
                        if (c == null) continue;
                        pending.computeIfAbsent(town, k -> new HashMap<>()).put(UUID.fromString(u),
                                new Request(c.getString("name", "?"), c.getInt("days", 1), c.getLong("at")));
                    } catch (IllegalArgumentException ignored) { }
                }
            }
        }

        ConfigurationSection t = y.getConfigurationSection("touched");
        if (t != null) {
            for (String town : t.getKeys(false)) {
                ConfigurationSection c = t.getConfigurationSection(town);
                if (c == null) continue;
                touchedBlocks.put(town, new HashSet<>(c.getStringList("blocks")));
                Set<UUID> ents = new HashSet<>();
                for (String u : c.getStringList("entities")) {
                    try {
                        ents.add(UUID.fromString(u));
                    } catch (IllegalArgumentException ignored) { }
                }
                touchedEntities.put(town, ents);
            }
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<String, Map<UUID, Guest>> te : active.entrySet()) {
            for (Map.Entry<UUID, Guest> ge : te.getValue().entrySet()) {
                String path = "active." + te.getKey() + "." + ge.getKey();
                Guest g = ge.getValue();
                y.set(path + ".name", g.name);
                y.set(path + ".expires", g.expires);
                y.set(path + ".total", g.total);
                y.set(path + ".days", g.days);
                y.set(path + ".warned", g.warned);
            }
        }
        for (Map.Entry<String, Map<UUID, Request>> te : pending.entrySet()) {
            for (Map.Entry<UUID, Request> re : te.getValue().entrySet()) {
                String path = "pending." + te.getKey() + "." + re.getKey();
                y.set(path + ".name", re.getValue().name);
                y.set(path + ".days", re.getValue().days);
                y.set(path + ".at", re.getValue().at);
            }
        }
        Set<String> towns = new HashSet<>(touchedBlocks.keySet());
        towns.addAll(touchedEntities.keySet());
        for (String town : towns) {
            Set<String> b = touchedBlocks.get(town);
            Set<UUID> en = touchedEntities.get(town);
            if ((b == null || b.isEmpty()) && (en == null || en.isEmpty())) continue;
            y.set("touched." + town + ".blocks", b == null ? new ArrayList<String>() : new ArrayList<>(b));
            List<String> ids = new ArrayList<>();
            if (en != null) for (UUID u : en) ids.add(u.toString());
            y.set("touched." + town + ".entities", ids);
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("guests.yml kaydedilemedi: " + ex.getMessage());
        }
    }
}
