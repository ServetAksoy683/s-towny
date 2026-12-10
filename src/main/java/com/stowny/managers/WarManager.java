package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.model.ChunkPos;
import com.stowny.model.Kingdom;
import com.stowny.model.Royal;
import com.stowny.model.Town;
import com.stowny.model.War;
import com.stowny.util.Msg;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Savas sistemi: ilan -> hazirlik -> bayrakla fetih -> blok geri yukleme. */
public class WarManager implements Listener {

    private static class Capture {
        final UUID player;
        final String warId;
        final long start;
        final long total;
        final BossBar bar;
        final ChunkPos chunk;

        Capture(UUID player, String warId, long total, BossBar bar, ChunkPos chunk) {
            this.chunk = chunk;
            this.player = player;
            this.warId = warId;
            this.start = System.currentTimeMillis();
            this.total = total;
            this.bar = bar;
        }
    }

    private final STowny plugin;
    private final File file;
    private final NamespacedKey flagKey;
    private final Map<String, War> wars = new HashMap<>();
    private final Map<UUID, Capture> captures = new HashMap<>();
    private final Map<String, Long> cooldowns = new HashMap<>();

    public WarManager(STowny plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "wars.yml");
        this.flagKey = new NamespacedKey(plugin, "war_flag");
        load();
    }

    public void startTask() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 5L);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> { if (!wars.isEmpty()) save(); }, 6000L, 6000L);
    }

    // ============================ SORGULAR ============================
    public War warOf(String townName) {
        if (townName == null) return null;
        for (War w : wars.values()) if (w.involves(townName)) return w;
        return null;
    }

    public War activeWarOf(String townName) {
        War w = warOf(townName);
        return w != null && w.active ? w : null;
    }

    public Map<String, War> all() { return wars; }

    /** Oyuncu, claim sahibi kasabaya karsi aktif savasta mi? */
    public boolean isEnemyAttack(Player p, Town claimTown) {
        Town mine = plugin.data().getTownOfPlayer(p.getUniqueId());
        if (mine == null || claimTown == null || mine.name.equalsIgnoreCase(claimTown.name)) return false;
        War w = activeWarOf(mine.name);
        return w != null && w.involves(claimTown.name);
    }

    public boolean areEnemies(Player a, Player b) {
        Town ta = plugin.data().getTownOfPlayer(a.getUniqueId());
        Town tb = plugin.data().getTownOfPlayer(b.getUniqueId());
        if (ta == null || tb == null) return false;
        War w = activeWarOf(ta.name);
        return w != null && w.involves(tb.name) && !ta.name.equalsIgnoreCase(tb.name);
    }

    /** {kademe-anahtari, kasaba-adi}: kademe arazi buyuklugune gore (town/kingdom/royal/country). */
    public String[] topOrg(Town t) {
        return new String[]{com.stowny.util.Tier.of(plugin, t).key, t.name};
    }

    /** Test: bekleme ve seviye sartsiz, savasi aninda baslatir. */
    public String declareTest(Player admin, Town target) {
        Town mine = plugin.data().getTownOfPlayer(admin.getUniqueId());
        if (mine == null) return "Önce bir kasabada olmalısın (savaşı açan taraf senin kasaban olur).";
        if (mine.name.equalsIgnoreCase(target.name)) return "Kendi kasabana savaş açamazsın.";
        if (warOf(mine.name) != null || warOf(target.name) != null) return "Taraflardan biri zaten savaşta.";
        long now = System.currentTimeMillis();
        War w = new War(UUID.randomUUID().toString().substring(0, 8), mine.name, target.name, now, now);
        wars.put(w.id, w);
        activate(w);
        return null;
    }

    // ============================ ILAN ============================
    public String declare(Player p, Town target) {
        Town mine = plugin.data().getTownOfPlayer(p.getUniqueId());
        if (mine == null) return "Savaş açmak için bir kasabada olmalısın.";
        if (!mine.isMayorOrAssistant(p.getUniqueId())) return "Savaşı sadece belediye başkanı veya yardımcısı açabilir.";
        int min = plugin.getConfig().getInt("war.min-level", 10);
        if (plugin.players().get(p.getUniqueId()).level < min) return "Savaş açmak için en az " + min + ". seviye olmalısın.";
        if (mine.name.equalsIgnoreCase(target.name)) return "Kendi kasabana savaş açamazsın.";
        if (warOf(mine.name) != null) return "Kasaban zaten bir savaşta.";
        if (warOf(target.name) != null) return "Karşı kasaba zaten bir savaşta.";
        long cd = cooldowns.getOrDefault(mine.name.toLowerCase(), 0L);
        if (cd > System.currentTimeMillis()) return "Yeni savaş için " + Msg.time(cd - System.currentTimeMillis()) + " beklemelisin.";
        if (target.claims.isEmpty()) return "Karşı kasabanın arazisi yok.";

        long now = System.currentTimeMillis();
        long prep = (long) (plugin.getConfig().getDouble("war.prep-hours", 24) * 3600_000L);
        War w = new War(UUID.randomUUID().toString().substring(0, 8), mine.name, target.name, now, now + prep);
        wars.put(w.id, w);
        save();

        String[] a = topOrg(mine);
        String[] d = topOrg(target);
        for (Player online : Bukkit.getOnlinePlayers()) {
            Town t = plugin.data().getTownOfPlayer(online.getUniqueId());
            if (t == null) continue;
            if (t.name.equalsIgnoreCase(target.name)) {
                online.sendMessage(Msg.mm(""));
                online.sendMessage(Msg.mm("<red><bold>⚔ SAVAŞ İLANI! ⚔"));
                online.sendMessage(Msg.mm("<yellow><bold>" + Msg.esc(a[1]) + " <gray>size savaş açtı!"));
                online.sendMessage(Msg.mm("<gray>Savaş <white>" + Msg.time(prep) + " <gray>sonra başlayacak. Hazırlan!"));
                online.sendMessage(Msg.mm(""));
                online.showTitle(Title.title(Msg.mm("<red><bold>SAVAŞ İLANI"), Msg.mm("<yellow>" + Msg.esc(a[1]) + " <gray>size savaş açtı")));
                online.playSound(online.getLocation(), Sound.EVENT_RAID_HORN, 1f, 1f);
            } else if (t.name.equalsIgnoreCase(mine.name)) {
                online.sendMessage(Msg.mm("<gold><bold>⚔ <yellow>" + Msg.esc(d[1]) + " <gray>kasabasına savaş açıldı. Başlangıç: <white>"
                        + Msg.time(prep) + " <gray>sonra."));
            }
        }
        return null;
    }

    // ============================ DONGU ============================
    private void tick() {
        long now = System.currentTimeMillis();
        for (War w : new ArrayList<>(wars.values())) {
            if (!w.active && now >= w.startAt) activate(w);
        }
        double durH = plugin.getConfig().getDouble("war.duration-hours", 24);
        if (durH > 0) {
            for (War w : new ArrayList<>(wars.values())) {
                if (w.active && now >= w.startAt + (long) (durH * 3600_000L)) timeout(w);
            }
        }
        for (Iterator<Capture> it = captures.values().iterator(); it.hasNext(); ) {
            Capture c = it.next();
            War w = wars.get(c.warId);
            Player p = Bukkit.getPlayer(c.player);
            String fail = null;
            if (w == null || !w.active) fail = "";
            else if (p == null || p.isDead()) fail = "";
            else if (!isFlag(p.getInventory().getItemInMainHand())) fail = "Bayrağı elinden bıraktın, fetih sıfırlandı!";
            else {
                Town mine = plugin.data().getTownOfPlayer(p.getUniqueId());
                Town here = townAt(p.getLocation());
                if (mine == null || here == null || !w.involves(mine.name) || !w.enemyOf(mine.name).equalsIgnoreCase(here.name)) {
                    fail = "Düşman arazisinden çıktın, fetih sıfırlandı!";
                } else if (!chunkOf(p.getLocation()).equals(c.chunk)) {
                    fail = "Fethettiğin chunk'tan çıktın, fetih sıfırlandı!";
                }
            }
            if (fail != null) {
                it.remove();
                if (p != null) {
                    p.hideBossBar(c.bar);
                    if (!fail.isEmpty()) {
                        p.sendMessage(Msg.mm("<red>✘ " + fail));
                        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                    }
                }
                continue;
            }
            long elapsed = now - c.start;
            float prog = (float) Math.max(0, Math.min(1, elapsed / (double) c.total));
            c.bar.progress(prog);
            c.bar.name(Msg.mm("<gold><bold>⚔ Fetih: <white>" + Msg.time(c.total - elapsed)));
            if (com.stowny.util.Bedrock.is(p)) {
                com.stowny.util.Bedrock.action(p, "<gold><bold>⚔ Fetih: <white>" + Msg.time(c.total - elapsed) + " " + Msg.bar(prog, 20), 1500);
            }
            if (elapsed >= c.total) {
                it.remove();
                p.hideBossBar(c.bar);
                Town winner = plugin.data().getTownOfPlayer(p.getUniqueId());
                if (winner != null) {
                    captureChunk(w, winner, p, c.chunk);
                    // iterator guvenligi: captureChunk/endWar captures'i degistirebilir
                    break;
                }
            }
        }
    }

    private Town townAt(Location l) {
        String owner = plugin.data().getClaimOwner(new ChunkPos(l.getWorld().getName(), l.getBlockX() >> 4, l.getBlockZ() >> 4));
        return owner == null ? null : plugin.data().getTown(owner);
    }

    private ChunkPos chunkOf(Location l) {
        return new ChunkPos(l.getWorld().getName(), l.getBlockX() >> 4, l.getBlockZ() >> 4);
    }

    /** Kasabanin ana (spawn) chunk'i mi? */
    private boolean isCoreChunk(Town t, ChunkPos c) {
        if (t.spawn == null || t.spawn.getWorld() == null) return false;
        return chunkOf(t.spawn).equals(c);
    }

    /** Spawn chunk'i, kasabanin baska chunk'i kaldigi surece fethedilemez. */
    private boolean coreProtected(Town t, ChunkPos c) {
        return plugin.getConfig().getBoolean("war.protect-core-chunk", true) && t.claims.size() > 1 && isCoreChunk(t, c);
    }

    /** Bayragin dikildigi TEK chunk fetheden kasabaya gecer. Kasabanin son chunk'i da gidince savas biter. */
    private void captureChunk(War w, Town winner, Player capturer, ChunkPos cp) {
        String ownerName = plugin.data().getClaimOwner(cp);
        Town loser = ownerName == null ? null : plugin.data().getTown(ownerName);
        if (loser == null || !w.enemyOf(winner.name).equalsIgnoreCase(loser.name)) return;
        if (coreProtected(loser, cp)) {
            Msg.send(capturer, "<red>Ana chunk (kasaba merkezi) en son fethedilir. Önce diğer chunk'ları al!");
            return;
        }
        com.stowny.util.Tier oldTier = com.stowny.util.Tier.of(plugin, winner);
        plugin.data().transferClaims(loser, winner, List.of(cp));
        if (loser.spawn != null && loser.spawn.getWorld() != null && loser.claims.size() > 0
                && !loser.claims.contains(chunkOf(loser.spawn))) {
            loser.spawn = null;
        }
        plugin.map().refreshTown(winner);
        plugin.map().refreshTown(loser);
        plugin.data().save();

        com.stowny.util.Tier newTier = com.stowny.util.Tier.of(plugin, winner);
        if (newTier != oldTier) {
            Bukkit.broadcast(Msg.mm("<gold><bold>★ <yellow>" + Msg.esc(winner.name)
                    + " <gray>büyüdü ve artık bir <gold><bold>" + newTier.label + "<gray> oldu!"));
        }
        long cxp = plugin.getConfig().getLong("war.chunk-xp", 100);
        if (cxp > 0) plugin.levels().addXp(capturer.getUniqueId(), cxp);

        int left = loser.claims.size();
        if (left <= 0) {
            endWar(w, winner, capturer);
            return;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            Town t = plugin.data().getTownOfPlayer(p.getUniqueId());
            if (t == null) continue;
            if (t.name.equalsIgnoreCase(winner.name)) {
                p.sendMessage(Msg.mm("<green><bold>⚑ Chunk fethedildi! <gray>(" + Msg.esc(capturer.getName()) + ") "
                        + "<yellow>" + Msg.esc(loser.name) + " <gray>kalan: <white>" + left + " chunk"));
                p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1f);
            } else if (t.name.equalsIgnoreCase(loser.name)) {
                p.sendMessage(Msg.mm("<red><bold>⚑ Bir chunk'ın ele geçirildi! <gray>Kalan: <white>" + left + " chunk"));
                p.playSound(p.getLocation(), Sound.ENTITY_WITHER_HURT, 0.6f, 1f);
            }
        }
    }

    /** Savas suresi doldu: arazi oldugu gibi kalir, kimse yikilmaz. */
    private void timeout(War w) {
        wars.remove(w.id);
        captures.values().removeIf(c -> {
            if (!c.warId.equals(w.id)) return false;
            Player cp = Bukkit.getPlayer(c.player);
            if (cp != null) cp.hideBossBar(c.bar);
            return true;
        });
        restore(w);
        long cd = (long) (plugin.getConfig().getDouble("war.cooldown-hours", 12) * 3600_000L);
        cooldowns.put(w.attacker.toLowerCase(), System.currentTimeMillis() + cd);
        cooldowns.put(w.defender.toLowerCase(), System.currentTimeMillis() + cd);
        for (Player p : Bukkit.getOnlinePlayers()) {
            Town t = plugin.data().getTownOfPlayer(p.getUniqueId());
            if (t != null && w.involves(t.name)) {
                removeFlags(p);
                p.sendMessage(Msg.mm("<yellow>⚔ Savaş süresi doldu. <gray>Ele geçirilen araziler olduğu gibi kaldı."));
            }
        }
        save();
    }

    private void activate(War w) {
        w.active = true;
        save();
        Town a = plugin.data().getTown(w.attacker);
        Town d = plugin.data().getTown(w.defender);
        if (a == null || d == null) {
            wars.remove(w.id);
            save();
            return;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            Town t = plugin.data().getTownOfPlayer(p.getUniqueId());
            if (t == null || !w.involves(t.name)) continue;
            p.sendMessage(Msg.mm(""));
            p.sendMessage(Msg.mm("<red><bold>⚔ SAVAŞ BAŞLADI! ⚔"));
            p.sendMessage(Msg.mm("<yellow>Düşman: <white>" + Msg.esc(topOrg(plugin.data().getTown(w.enemyOf(t.name)))[1])));
            p.sendMessage(Msg.mm("<gray>Bayrakla düşman arazisinde <white>sol tıkla<gray>: bayrağı diktiğin <white>chunk<gray> ele geçer. Kasaba, tüm chunk'ları gidince yıkılır!"));
            p.sendMessage(Msg.mm(""));
            p.showTitle(Title.title(Msg.mm("<red><bold>SAVAŞ BAŞLADI"), Msg.mm("<yellow>Bayrağı düşman arazisine taşı")));
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1f, 1f);
            giveFlag(p);
        }
    }

    // ============================ BAYRAK ============================
    public ItemStack flagItem() {
        ItemStack it = new ItemStack(Material.RED_BANNER);
        ItemMeta m = it.getItemMeta();
        m.displayName(Msg.item("<red><bold>⚑ Savaş Bayrağı"));
        m.lore(List.of(Msg.item("<gray>Düşman arazisinde <white>sol tıkla<gray>,"),
                Msg.item("<gray>sayaç dolana kadar elinde tut!"),
                Msg.item("<dark_red>Bırakılamaz • Taşınamaz")));
        m.getPersistentDataContainer().set(flagKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    public boolean isFlag(ItemStack it) {
        if (it == null || it.getType() != Material.RED_BANNER || !it.hasItemMeta()) return false;
        return it.getItemMeta().getPersistentDataContainer().has(flagKey, PersistentDataType.BYTE);
    }

    public void giveFlag(Player p) {
        for (ItemStack i : p.getInventory().getContents()) if (isFlag(i)) return;
        int slot = Math.max(0, Math.min(8, plugin.getConfig().getInt("war.flag-slot", 8)));
        ItemStack old = p.getInventory().getItem(slot);
        p.getInventory().setItem(slot, flagItem());
        if (!com.stowny.util.Items.empty(old)) com.stowny.util.Items.give(p, old);
    }

    public void removeFlags(Player p) {
        for (int i = 0; i < p.getInventory().getSize(); i++) {
            if (isFlag(p.getInventory().getItem(i))) p.getInventory().setItem(i, null);
        }
        if (isFlag(p.getInventory().getItemInOffHand())) p.getInventory().setItemInOffHand(null);
    }

    // ============================ BLOK KAYDI / GERI YUKLEME ============================
    private String bkey(Block b) { return b.getWorld().getName() + ";" + b.getX() + ";" + b.getY() + ";" + b.getZ(); }

    /** Savas altindaki kasabanin arazisinde degisen blogun ORIJINAL halini kaydeder. */
    public void record(Town claimTown, BlockState state) {
        if (claimTown == null) return;
        War w = activeWarOf(claimTown.name);
        if (w == null) return;
        int cap = plugin.getConfig().getInt("war.max-recorded-blocks", 200000);
        String k = state.getWorld().getName() + ";" + state.getX() + ";" + state.getY() + ";" + state.getZ();
        if (w.states.containsKey(k) || w.states.size() >= cap) return;
        w.states.put(k, state);
        w.data.put(k, state.getBlockData().getAsString());
    }

    private void restore(War w) {
        int n = 0;
        for (Map.Entry<String, String> e : w.data.entrySet()) {
            try {
                BlockState st = w.states.get(e.getKey());
                if (st != null) {
                    st.update(true, false);
                } else {
                    String[] a = e.getKey().split(";");
                    org.bukkit.World world = Bukkit.getWorld(a[0]);
                    if (world == null) continue;
                    world.getBlockAt(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]))
                            .setBlockData(Bukkit.createBlockData(e.getValue()), false);
                }
                n++;
            } catch (Exception ex) {
                plugin.getLogger().warning("Blok geri yuklenemedi: " + e.getKey());
            }
        }
        w.states.clear();
        w.data.clear();
        plugin.getLogger().info("Savas bitti, " + n + " blok eski haline getirildi.");
    }

    // ============================ SAVAS SONU ============================
    public void endWar(War w, Town winner, Player capturer) {
        Town loser = plugin.data().getTown(w.enemyOf(winner.name));
        wars.remove(w.id);
        for (Iterator<Capture> it = captures.values().iterator(); it.hasNext(); ) {
            Capture c = it.next();
            if (c.warId.equals(w.id)) {
                Player cp = Bukkit.getPlayer(c.player);
                if (cp != null) cp.hideBossBar(c.bar);
                it.remove();
            }
        }
        restore(w);

        // Fetih: kaybedenin arazisi kazanana gecer
        int taken = loser != null ? transferLand(winner, loser, capturer) : 0;

        double pct = plugin.getConfig().getDouble("war.plunder-percent", 10) / 100.0;
        double loot = 0;
        if (loser != null && pct > 0) {
            loot = Math.max(0, loser.balance * pct);
            loser.balance -= loot;
            winner.balance += loot;
        }
        long cd = (long) (plugin.getConfig().getDouble("war.cooldown-hours", 12) * 3600_000L);
        cooldowns.put(winner.name.toLowerCase(), System.currentTimeMillis() + cd);
        if (loser != null) cooldowns.put(loser.name.toLowerCase(), System.currentTimeMillis() + cd);
        plugin.data().save();
        save();

        String wName = topOrg(winner)[1];
        String lName = loser != null ? topOrg(loser)[1] : w.enemyOf(winner.name);
        boolean destroy = loser != null && plugin.getConfig().getBoolean("war.destroy-loser", true);
        long xp = plugin.getConfig().getLong("war.win-xp", 1500);
        for (java.util.UUID id : winner.residents) {
            plugin.levels().addXp(id, xp + (capturer != null && id.equals(capturer.getUniqueId()) ? xp / 2 : 0));
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            Town t = plugin.data().getTownOfPlayer(p.getUniqueId());
            if (t == null) continue;
            boolean win = t.name.equalsIgnoreCase(winner.name);
            boolean lose = loser != null && t.name.equalsIgnoreCase(loser.name);
            if (!win && !lose) continue;
            removeFlags(p);
            p.sendMessage(Msg.mm(""));
            if (win) {
                p.sendMessage(Msg.mm("<gradient:#55ff55:#ffff55><bold>══════════════════════════════"));
                p.sendMessage(Msg.mm("<green><bold>      ★ SAVAŞI KAZANDIN! ★"));
                p.sendMessage(Msg.mm("<yellow>   " + Msg.esc(lName) + " <gray>fethedildi!"));
                if (loot > 0) p.sendMessage(Msg.mm("<gold>   Ganimet: <white>+" + plugin.economy().format(loot) + " <gray>(kasaba kasasına)"));
                if (taken > 0) p.sendMessage(Msg.mm("<green>   Fethedilen arazi: <white>+" + taken + " chunk"));
                p.sendMessage(Msg.mm("<aqua>   +" + xp + " XP"));
                p.sendMessage(Msg.mm("<gradient:#ffff55:#55ff55><bold>══════════════════════════════"));
                p.showTitle(Title.title(Msg.mm("<green><bold>ZAFER!"), Msg.mm("<yellow>Savaşı kazandın")));
                p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            } else {
                p.sendMessage(Msg.mm("<gradient:#ff5555:#aa0000><bold>══════════════════════════════"));
                p.sendMessage(Msg.mm("<red><bold>      ✘ SAVAŞI KAYBETTİN! ✘"));
                p.sendMessage(Msg.mm("<yellow>   " + Msg.esc(wName) + " <gray>kasabanı fethetti."));
                if (loot > 0) p.sendMessage(Msg.mm("<dark_red>   Kaybedilen ganimet: <white>-" + plugin.economy().format(loot)));
                if (taken > 0) p.sendMessage(Msg.mm("<dark_red>   Kaybedilen arazi: <white>-" + taken + " chunk"));
                if (destroy) p.sendMessage(Msg.mm("<dark_red>   Kasaban yıkıldı. <gray>Yeniden kurmak için: <white>/st create [isim]"));
                p.sendMessage(Msg.mm("<gradient:#aa0000:#ff5555><bold>══════════════════════════════"));
                p.showTitle(Title.title(Msg.mm("<red><bold>YENİLGİ"), Msg.mm("<gray>Savaşı kaybettin")));
                p.playSound(p.getLocation(), Sound.ENTITY_WITHER_DEATH, 0.7f, 1f);
            }
            p.sendMessage(Msg.mm(""));
        }
        if (plugin.getConfig().getBoolean("war.broadcast", true)) {
            Bukkit.broadcast(Msg.mm("<gold><bold>⚔ <yellow>" + Msg.esc(wName) + " <gray>savaşta <yellow>" + Msg.esc(lName) + " <gray>kasabasını fethetti!"));
        }

        // Kaybeden kasaba tamamen silinir (mesajlar gittikten sonra): scoreboard'da kasaba adi/verisi kalmaz
        if (destroy) {
            plugin.map().removeTown(loser.name);
            plugin.data().removeTown(loser);
            plugin.guests().purgeTown(loser.name);
            plugin.data().save();
        }
    }

    /**
     * Kaybedenin arazisini kazanana devreder. war.transfer-percent (varsayilan 100): kaybedenin arazisinin yuzdesi;
     * 100'den azsa bayragin dikildigi yere en yakin chunk'lar once alinir. Devredilen chunk sayisini dondurur.
     */
    private int transferLand(Town winner, Town loser, Player capturer) {
        double pct = Math.max(0, Math.min(100, plugin.getConfig().getDouble("war.transfer-percent", 100)));
        List<ChunkPos> list = new ArrayList<>(loser.claims);
        if (list.isEmpty() || pct <= 0) return 0;
        if (pct < 100) {
            if (capturer != null) {
                final String rw = capturer.getWorld().getName();
                final int rx = capturer.getLocation().getBlockX() >> 4;
                final int rz = capturer.getLocation().getBlockZ() >> 4;
                list.sort(java.util.Comparator.comparingDouble(c ->
                        c.world().equals(rw) ? Math.pow(c.x() - rx, 2) + Math.pow(c.z() - rz, 2) : Double.MAX_VALUE));
            }
            int n = Math.max(1, (int) Math.ceil(list.size() * pct / 100.0));
            list = new ArrayList<>(list.subList(0, n));
        }
        com.stowny.util.Tier oldTier = com.stowny.util.Tier.of(plugin, winner);
        int moved = plugin.data().transferClaims(loser, winner, list);
        com.stowny.util.Tier newTier = com.stowny.util.Tier.of(plugin, winner);
        if (newTier != oldTier) {
            Bukkit.broadcast(Msg.mm("<gold><bold>★ <yellow>" + Msg.esc(winner.name)
                    + " <gray>büyüdü ve artık bir <gold><bold>" + newTier.label + "<gray> oldu!"));
        }

        // Kaybedenin spawn'i artik kendi arazisinde degilse sifirla
        if (loser.spawn != null && loser.spawn.getWorld() != null) {
            ChunkPos sp = new ChunkPos(loser.spawn.getWorld().getName(), loser.spawn.getBlockX() >> 4, loser.spawn.getBlockZ() >> 4);
            if (!loser.claims.contains(sp)) loser.spawn = null;
        }
        plugin.map().refreshTown(winner);
        plugin.map().refreshTown(loser);
        return moved;
    }

    /** Admin: savasi kazanani olmadan bitirir (bloklar geri gelir). */
    public boolean cancel(String townName) {
        War w = warOf(townName);
        if (w == null) return false;
        wars.remove(w.id);
        captures.values().removeIf(c -> {
            if (!c.warId.equals(w.id)) return false;
            Player p = Bukkit.getPlayer(c.player);
            if (p != null) p.hideBossBar(c.bar);
            return true;
        });
        restore(w);
        for (Player p : Bukkit.getOnlinePlayers()) {
            Town t = plugin.data().getTownOfPlayer(p.getUniqueId());
            if (t != null && w.involves(t.name)) {
                removeFlags(p);
                p.sendMessage(Msg.mm("<yellow>Savaş yönetici tarafından sonlandırıldı."));
            }
        }
        save();
        return true;
    }

    public void shutdown() {
        for (Capture c : captures.values()) {
            Player p = Bukkit.getPlayer(c.player);
            if (p != null) p.hideBossBar(c.bar);
        }
        captures.clear();
        save();
    }

    // ============================ EVENTLER ============================
    @EventHandler
    public void onSwing(PlayerAnimationEvent e) {
        if (e.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        Player p = e.getPlayer();
        if (captures.containsKey(p.getUniqueId())) return;
        if (!isFlag(p.getInventory().getItemInMainHand())) return;
        Town mine = plugin.data().getTownOfPlayer(p.getUniqueId());
        if (mine == null) return;
        War w = activeWarOf(mine.name);
        if (w == null) return;
        Town here = townAt(p.getLocation());
        if (here == null || !here.name.equalsIgnoreCase(w.enemyOf(mine.name))) return;
        ChunkPos target = chunkOf(p.getLocation());
        if (coreProtected(here, target)) {
            Msg.send(p, "<red>Bu ana chunk (kasaba merkezi). En son fethedilir, önce diğer chunk'ları al!");
            return;
        }

        double base = plugin.getConfig().getDouble("war.capture-seconds", 60);
        double perClaim = plugin.getConfig().getDouble("war.capture-extra-per-claim", 1.5);
        double per100 = plugin.getConfig().getDouble("war.capture-extra-per-100-blocks", 4);
        double max = plugin.getConfig().getDouble("war.capture-max-seconds", 600);
        double secs = base + perClaim * here.claims.size();
        if (here.spawn != null && here.spawn.getWorld() != null && here.spawn.getWorld().equals(p.getWorld())) {
            secs += per100 * (here.spawn.distance(p.getLocation()) / 100.0);
        }
        secs = Math.min(max, Math.max(base, secs));
        long total = (long) (secs * 1000);
        BossBar bar = BossBar.bossBar(Msg.mm("<gold><bold>⚔ Fetih: <white>" + Msg.time(total)), 0f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        captures.put(p.getUniqueId(), new Capture(p.getUniqueId(), w.id, total, bar, target));
        p.showBossBar(bar);
        p.sendMessage(Msg.mm("<gold>⚔ Chunk fethi başladı! <gray>Bayrağı elinden bırakma ve bu chunk'tan çıkma. (<white>" + Msg.time(total) + "<gray>)"));
        p.playSound(p.getLocation(), Sound.BLOCK_BELL_USE, 1f, 1f);
    }

    @EventHandler
    public void onHeld(PlayerItemHeldEvent e) {
        Capture c = captures.get(e.getPlayer().getUniqueId());
        if (c != null && !isFlag(e.getPlayer().getInventory().getItem(e.getNewSlot()))) {
            captures.remove(c.player);
            e.getPlayer().hideBossBar(c.bar);
            e.getPlayer().sendMessage(Msg.mm("<red>✘ Bayrağı bıraktın, fetih sıfırlandı!"));
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (isFlag(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (isFlag(e.getMainHandItem()) || isFlag(e.getOffHandItem())) e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        boolean flag = isFlag(e.getCurrentItem()) || isFlag(e.getCursor());
        if (!flag && e.getClick() == ClickType.NUMBER_KEY && e.getWhoClicked() instanceof Player p) {
            flag = isFlag(p.getInventory().getItem(e.getHotbarButton()));
        }
        if (!flag && e.getClick() == ClickType.SWAP_OFFHAND && e.getWhoClicked() instanceof Player p) {
            flag = isFlag(p.getInventory().getItemInOffHand());
        }
        if (flag) e.setCancelled(true);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (isFlag(e.getOldCursor())) e.setCancelled(true);
    }

    @EventHandler
    public void onPlaceFlag(BlockPlaceEvent e) {
        if (isFlag(e.getItemInHand())) e.setCancelled(true);
    }

    @EventHandler
    public void onEntityUse(PlayerInteractEntityEvent e) {
        if (isFlag(e.getPlayer().getInventory().getItemInMainHand())) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        e.getDrops().removeIf(this::isFlag);
        Capture c = captures.remove(e.getEntity().getUniqueId());
        if (c != null) e.getEntity().hideBossBar(c.bar);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> refreshFlag(p), 2L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> refreshFlag(p), 20L);
    }

    /** Savastaysa bayragi verir, savas yoksa kalan bayraklari siler. */
    public void refreshFlag(Player p) {
        if (!p.isOnline()) return;
        Town t = plugin.data().getTownOfPlayer(p.getUniqueId());
        War w = t == null ? null : activeWarOf(t.name);
        if (w != null && plugin.worlds().isAllowed(p.getWorld())) giveFlag(p);
        else removeFlags(p);
    }

    // ============================ KAYIT ============================
    private void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = y.getConfigurationSection("wars");
        if (sec != null) {
            for (String id : sec.getKeys(false)) {
                ConfigurationSection s = sec.getConfigurationSection(id);
                if (s == null) continue;
                War w = new War(id, s.getString("attacker", ""), s.getString("defender", ""), s.getLong("declared"), s.getLong("start"));
                w.active = s.getBoolean("active");
                for (String b : s.getStringList("blocks")) {
                    int i = b.lastIndexOf('|');
                    if (i > 0) w.data.put(b.substring(0, i), b.substring(i + 1));
                }
                wars.put(id, w);
            }
        }
        ConfigurationSection cd = y.getConfigurationSection("cooldowns");
        if (cd != null) for (String k : cd.getKeys(false)) cooldowns.put(k, cd.getLong(k));
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (War w : wars.values()) {
            String p = "wars." + w.id;
            y.set(p + ".attacker", w.attacker);
            y.set(p + ".defender", w.defender);
            y.set(p + ".declared", w.declaredAt);
            y.set(p + ".start", w.startAt);
            y.set(p + ".active", w.active);
            List<String> blocks = new ArrayList<>();
            for (Map.Entry<String, String> e : w.data.entrySet()) blocks.add(e.getKey() + "|" + e.getValue());
            y.set(p + ".blocks", blocks);
        }
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Long> e : cooldowns.entrySet()) if (e.getValue() > now) y.set("cooldowns." + e.getKey(), e.getValue());
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("wars.yml kaydedilemedi: " + ex.getMessage());
        }
    }
}
