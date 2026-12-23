package com.stowny.gui;

import com.stowny.STowny;
import com.stowny.model.PlayerData;
import com.stowny.model.Profession;
import com.stowny.model.Town;
import com.stowny.model.War;
import com.stowny.util.Items;
import com.stowny.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** /st admin : yoneticiler icin genel yonetim paneli (kasabalar, oyuncular, savaslar, ayarlar, sunucu). */
public class AdminPanel {

    /** Ayarlar sayfasindaki acma/kapama dugmeleri: {config yolu, gorunen ad, ikon, aciklama}. */
    private static final String[][] TOGGLES = {
            {"interact-guard.enabled", "Etkileşim kilidi", "IRON_DOOR", "Yabancılar kapı/sandık/köylü kullanamaz"},
            {"mobs.block-natural-hostile", "Doğal düşman engeli", "ZOMBIE_HEAD", "Towny dünyasında doğal canavar doğmaz"},
            {"mobs.block-breeding", "Çiftleşme engeli", "WHEAT", "Hayvan üretimi kapalı"},
            {"inventory-separation.enabled", "Envanter ayrımı", "CHEST", "Towny / diğer dünya envanterleri ayrı"},
            {"inventory-separation.keep-shared-on-death", "Ortak eşya ölümde kalır", "TOTEM_OF_UNDYING", "Oraxen/anahtar/shared eşyalar düşmez"},
            {"levels.override-xp-bar", "XP çubuğu kilidi", "EXPERIENCE_BOTTLE", "Vanilla XP çubuğunu Towny seviyesine kilitler"},
            {"levels.actionbar", "Seviye action bar", "NAME_TAG", "Hotbar üstünde seviye yazısı"},
            {"rebirth.skills.enabled", "Rebirth becerileri", "DIAMOND_PICKAXE", "Çoklu kırma / alan hasadı"},
            {"rebirth.broadcast", "Rebirth duyurusu", "BELL", "Rebirth yapılınca sunucuya duyur"},
            {"war.protect-core-chunk", "Merkez chunk koruması", "SHIELD", "Son chunk'a kadar fethedilemez"},
            {"combat.block-teleport-in-war", "Savaşta ışınlanma engeli", "ENDER_PEARL", "Savaşta /st spawn kapalı"},
    };

    /** Her zaman ACIK kalmasi gereken ayarlar: acilista otomatik acilir, panelden kapatilamaz. */
    private static final java.util.Set<String> LOCKED = java.util.Set.of(
            "interact-guard.enabled", "mobs.block-natural-hostile", "mobs.block-breeding",
            "inventory-separation.enabled", "inventory-separation.keep-shared-on-death",
            "rebirth.skills.enabled", "war.protect-core-chunk", "combat.block-teleport-in-war");

    private final STowny plugin;
    private final File overrideFile;

    public AdminPanel(STowny plugin) {
        this.plugin = plugin;
        this.overrideFile = new File(plugin.getDataFolder(), "admin-overrides.yml");
    }

    /** Acilista: panelden degistirilen ayarlari config uzerine uygular (config.yml dosyasina dokunmaz). */
    public void loadOverrides() {
        if (overrideFile.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(overrideFile);
            for (String k : y.getKeys(false)) {
                String path = k.replace('~', '.');
                if (y.isBoolean(k) && !LOCKED.contains(path)) plugin.getConfig().set(path, y.getBoolean(k));
            }
        }
        for (String k : LOCKED) plugin.getConfig().set(k, true);
    }

    private void persist(String path, boolean value) {
        plugin.getConfig().set(path, value);
        YamlConfiguration y = overrideFile.exists() ? YamlConfiguration.loadConfiguration(overrideFile) : new YamlConfiguration();
        y.set(path.replace('.', '~'), value);
        try { plugin.getDataFolder().mkdirs(); y.save(overrideFile); }
        catch (IOException ex) { plugin.getLogger().warning("admin-overrides.yml yazilamadi: " + ex); }
    }

    public void open(Player p) {
        if (!p.hasPermission("stowny.admin")) { Msg.send(p, "<red>Yetkin yok."); return; }
        new Main().open(p);
    }

    private boolean allowed(Player p) {
        if (p.hasPermission("stowny.admin")) return true;
        p.closeInventory();
        return false;
    }

    private static void border(GuiHolder g, int rows) {
        ItemStack f = Items.make(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < rows * 9; i++) g.inv.setItem(i, f);
    }

    private static String ownerName(UUID id) {
        if (id == null) return "-";
        OfflinePlayer op = Bukkit.getOfflinePlayer(id);
        return op.getName() == null ? id.toString().substring(0, 8) : op.getName();
    }

    private static ItemStack head(UUID id, String name, List<String> lore) {
        ItemStack it = Items.make(Material.PLAYER_HEAD, 1, name, lore);
        if (it.getItemMeta() instanceof SkullMeta sm) {
            sm.setOwningPlayer(Bukkit.getOfflinePlayer(id));
            it.setItemMeta(sm);
        }
        return it;
    }

    // ============================== ANA MENU ==============================
    private class Main extends GuiHolder {
        Main() {
            super(3, Msg.mm("<dark_red><bold>Yönetici Paneli"));
            border(this, 3);
            inv.setItem(10, Items.make(Material.WHITE_BANNER, "<gold><bold>Kasabalar", "<gray>Toplam: <white>" + plugin.data().allTowns().size(),
                    "<dark_gray>Bilgi, ışınlan, kasa, sil"));
            inv.setItem(11, Items.make(Material.PLAYER_HEAD, "<aqua><bold>Oyuncular", "<gray>Çevrimiçi: <white>" + Bukkit.getOnlinePlayers().size(),
                    "<dark_gray>Para, seviye, meslek, rebirth"));
            inv.setItem(12, Items.make(Material.NETHERITE_SWORD, "<red><bold>Savaşlar", "<gray>Kayıtlı: <white>" + plugin.wars().all().size(),
                    "<dark_gray>Savaşı sonlandır"));
            inv.setItem(14, Items.make(Material.COMPARATOR, "<yellow><bold>Ayarlar", "<gray>Özellikleri aç / kapat",
                    "<dark_gray>Değişiklikler kalıcıdır"));
            inv.setItem(9, Items.make(Material.NETHER_STAR, "<light_purple><bold>Kendim", "<gray>Kendine para, XP, seviye,", "<gray>meslek seviyesi ve rebirth ver"));
            inv.setItem(15, Items.make(Material.WRITABLE_BOOK, "<green><bold>Verileri Kaydet", "<gray>Kasaba + oyuncu verisini diske yazar"));
            inv.setItem(16, Items.make(Material.PAPER, "<white><bold>Komutlar", "<gray>/st eco give|take|set", "<gray>/st give money <miktar> <kasaba>",
                    "<gray>/stowny shared|spawner|tspawner", "<gray>/st odul ... | /st market ..."));
            inv.setItem(22, Items.make(Material.BARRIER, "<red>Kapat"));
        }

        @Override
        public void onClick(Player p, int slot, ClickType click) {
            if (!allowed(p)) return;
            switch (slot) {
                case 9 -> new PlayerDetail(p.getUniqueId()).open(p);
                case 10 -> new Towns(0).open(p);
                case 11 -> new Players(0).open(p);
                case 12 -> new Wars().open(p);
                case 14 -> new Settings().open(p);
                case 15 -> {
                    plugin.data().save();
                    plugin.players().save();
                    Msg.send(p, "<green>Veriler kaydedildi.");
                }
                case 22 -> p.closeInventory();
                default -> { }
            }
        }
    }

    // ============================== SAYFALI LISTE TABANI ==============================
    private abstract class Paged extends GuiHolder {
        protected final int page;
        protected final int pages;

        Paged(String title, int page, int total) {
            super(6, Msg.mm(title));
            this.pages = Math.max(1, (total + 44) / 45);
            this.page = Math.max(0, Math.min(page, pages - 1));
            ItemStack f = Items.make(Material.BLACK_STAINED_GLASS_PANE, " ");
            for (int i = 45; i < 54; i++) inv.setItem(i, f);
            if (this.page > 0) inv.setItem(45, Items.make(Material.ARROW, "<yellow>◀ Önceki"));
            if (this.page < pages - 1) inv.setItem(53, Items.make(Material.ARROW, "<yellow>Sonraki ▶"));
            inv.setItem(49, Items.make(Material.BARRIER, "<red>Geri", "<gray>Sayfa " + (this.page + 1) + "/" + pages));
        }

        abstract Paged again(int page);

        abstract void pick(Player p, int index, ClickType click);

        @Override
        public void onClick(Player p, int slot, ClickType click) {
            if (!allowed(p)) return;
            if (slot == 49) { new Main().open(p); return; }
            if (slot == 45 && page > 0) { again(page - 1).open(p); return; }
            if (slot == 53 && page < pages - 1) { again(page + 1).open(p); return; }
            if (slot < 45) pick(p, page * 45 + slot, click);
        }
    }

    // ============================== KASABALAR ==============================
    private List<Town> townsSorted() {
        List<Town> l = new ArrayList<>(plugin.data().allTowns().values());
        l.sort(Comparator.comparing(t -> t.name.toLowerCase(java.util.Locale.ROOT)));
        return l;
    }

    private class Towns extends Paged {
        private final List<Town> list = townsSorted();

        Towns(int page) {
            super("<dark_red>Kasabalar", page, plugin.data().allTowns().size());
            for (int i = 0; i < 45; i++) {
                int idx = this.page * 45 + i;
                if (idx >= list.size()) break;
                Town t = list.get(idx);
                inv.setItem(i, Items.make(Material.WHITE_BANNER, "<gold><bold>" + Msg.esc(t.name),
                        "<gray>Başkan: <white>" + Msg.esc(ownerName(t.mayor)),
                        "<gray>Sakin: <white>" + t.residents.size() + " <gray>• Chunk: <white>" + t.claims.size(),
                        "<gray>Kasa: <gold>" + Msg.num(t.balance),
                        "<yellow>Tıkla: yönet"));
            }
        }

        @Override Paged again(int pg) { return new Towns(pg); }

        @Override
        void pick(Player p, int index, ClickType click) {
            if (index < list.size()) new TownDetail(list.get(index).name).open(p);
        }
    }

    private class TownDetail extends GuiHolder {
        private final String name;
        private boolean confirmDelete;

        TownDetail(String name) {
            super(3, Msg.mm("<dark_red>Kasaba: <white>" + Msg.esc(name)));
            this.name = name;
            render();
        }

        private void render() {
            border(this, 3);
            Town t = plugin.data().getTown(name);
            if (t == null) { inv.setItem(13, Items.make(Material.BARRIER, "<red>Kasaba bulunamadı")); inv.setItem(22, Items.make(Material.ARROW, "<yellow>Geri")); return; }
            War w = plugin.wars().warOf(t.name);
            inv.setItem(4, Items.make(Material.WHITE_BANNER, "<gold><bold>" + Msg.esc(t.name),
                    "<gray>Başkan: <white>" + Msg.esc(ownerName(t.mayor)),
                    "<gray>Sakin: <white>" + t.residents.size() + " <gray>• Yardımcı: <white>" + t.assistants.size(),
                    "<gray>Chunk: <white>" + t.claims.size() + " <gray>• PvP: <white>" + (t.pvpEnabled ? "açık" : "kapalı"),
                    "<gray>Kasa: <gold>" + Msg.num(t.balance),
                    "<gray>Savaş: " + (w == null ? "<green>yok" : "<red>var")));
            inv.setItem(10, Items.make(Material.ENDER_PEARL, "<aqua>Kasabaya ışınlan", t.spawn == null ? "<red>Spawn yok" : "<gray>Spawn noktasına gider"));
            inv.setItem(12, Items.make(Material.GOLD_INGOT, "<green>Kasaya para ekle", "<gray>Sol tık: <white>+1000", "<gray>Shift+sol: <white>+10000"));
            inv.setItem(13, Items.make(Material.IRON_INGOT, "<red>Kasadan para çek", "<gray>Sol tık: <white>-1000", "<gray>Shift+sol: <white>-10000"));
            inv.setItem(14, w == null ? Items.make(Material.GRAY_DYE, "<gray>Savaş yok")
                    : Items.make(Material.RED_DYE, "<red>Savaşı sonlandır", "<gray>Bloklar geri gelir"));
            inv.setItem(16, confirmDelete
                    ? Items.make(Material.TNT, "<dark_red><bold>EMİN MİSİN? Tekrar tıkla", "<gray>Kasaba kalıcı olarak silinir!")
                    : Items.make(Material.LAVA_BUCKET, "<dark_red><bold>Kasabayı sil", "<gray>Önce bir kez tıkla, sonra onayla"));
            inv.setItem(22, Items.make(Material.ARROW, "<yellow>Geri"));
        }

        @Override
        public void onClick(Player p, int slot, ClickType click) {
            if (!allowed(p)) return;
            Town t = plugin.data().getTown(name);
            if (slot == 22 || t == null) { new Towns(0).open(p); return; }
            double step = click.isShiftClick() ? 10000 : 1000;
            switch (slot) {
                case 10 -> {
                    if (t.spawn != null && t.spawn.getWorld() != null) { p.closeInventory(); p.teleport(t.spawn); }
                }
                case 12 -> { t.balance += step; plugin.data().save(); render(); }
                case 13 -> { t.balance = Math.max(0, t.balance - step); plugin.data().save(); render(); }
                case 14 -> {
                    if (plugin.wars().warOf(t.name) != null) {
                        plugin.wars().cancel(t.name);
                        Msg.send(p, "<green>Savaş sonlandırıldı.");
                        render();
                    }
                }
                case 16 -> {
                    if (!confirmDelete) { confirmDelete = true; render(); return; }
                    plugin.wars().cancel(t.name);
                    plugin.map().removeTown(t.name);
                    plugin.data().removeTown(t);
                    plugin.guests().purgeTown(t.name);
                    plugin.bossbar().refreshAll();
                    Msg.send(p, "<green>Kasaba silindi: <white>" + Msg.esc(name));
                    new Towns(0).open(p);
                }
                default -> { }
            }
        }
    }

    // ============================== OYUNCULAR ==============================
    private class Players extends Paged {
        private final List<Player> list = new ArrayList<>(Bukkit.getOnlinePlayers());

        Players(int page) {
            super("<dark_red>Oyuncular", page, Bukkit.getOnlinePlayers().size());
            for (int i = 0; i < 45; i++) {
                int idx = this.page * 45 + i;
                if (idx >= list.size()) break;
                Player o = list.get(idx);
                PlayerData d = plugin.players().get(o.getUniqueId());
                Town t = plugin.data().getTownOfPlayer(o.getUniqueId());
                inv.setItem(i, head(o.getUniqueId(), "<aqua><bold>" + Msg.esc(o.getName()),
                        List.of("<gray>Kasaba: <white>" + (t == null ? "-" : Msg.esc(t.name)),
                                "<gray>Seviye: <white>" + d.level + " <gray>• Para: <gold>" + Msg.num(plugin.economy().balance(o.getUniqueId())),
                                "<yellow>Tıkla: yönet")));
            }
        }

        @Override Paged again(int pg) { return new Players(pg); }

        @Override
        void pick(Player p, int index, ClickType click) {
            if (index < list.size() && list.get(index).isOnline()) new PlayerDetail(list.get(index).getUniqueId()).open(p);
        }
    }

    private class PlayerDetail extends GuiHolder {
        private final UUID target;
        private final int[] profSlots = {19, 22, 25};

        PlayerDetail(UUID target) {
            super(4, Msg.mm("<dark_red>Oyuncu: <white>" + Msg.esc(ownerName(target))));
            this.target = target;
            render();
        }

        private void render() {
            border(this, 4);
            PlayerData d = plugin.players().get(target);
            inv.setItem(4, head(target, "<aqua><bold>" + Msg.esc(ownerName(target)),
                    List.of("<gray>Para: <gold>" + Msg.num(plugin.economy().balance(target)),
                            "<gray>Seviye: <white>" + d.level + " <gray>• XP: <white>" + d.xp,
                            "<gray>Aktif meslek: " + (d.active == null ? "<white>-" : d.active.colored()))));
            inv.setItem(10, Items.make(Material.GOLD_INGOT, "<green>Para ver", "<gray>Sol: <white>+1000 <gray>• Shift+sol: <white>+10000"));
            inv.setItem(11, Items.make(Material.IRON_INGOT, "<red>Para al", "<gray>Sol: <white>-1000 <gray>• Shift+sol: <white>-10000"));
            inv.setItem(13, Items.make(Material.EXPERIENCE_BOTTLE, "<aqua>Towny seviyesi", "<gray>Sol: <white>+1 <gray>• Sağ: <white>-1",
                    "<gray>Shift: <white>±10", "<dark_gray>XP sıfırlanır"));
            inv.setItem(14, Items.make(Material.EXPERIENCE_BOTTLE, 1, "<aqua>Towny XP ver", "<gray>Sol: <white>+1000 <gray>• Shift+sol: <white>+10000",
                    "<gray>Sağ: <white>-1000", "<dark_gray>Seviye atlama otomatik"));
            inv.setItem(15, Items.make(Material.ENDER_PEARL, "<aqua>Yanına ışınlan"));
            inv.setItem(16, Items.make(Material.ENDER_EYE, "<aqua>Seni ona ışınla (çek)"));
            Profession[] order = Profession.values();
            for (int i = 0; i < 3; i++) {
                Profession pr = order[i];
                int[] st = d.prof(pr);
                inv.setItem(profSlots[i], Items.make(pr.icon, pr.colored(),
                        "<gray>Seviye: <white>" + st[0] + "<gray>/" + Profession.MAX_LEVEL + " <gray>• Rebirth: <yellow>" + d.rebirth(pr),
                        "<gray>Sol: <white>seviye +1 <gray>• Sağ: <white>seviye -1",
                        "<gray>Shift+sol: <white>rebirth +1 <gray>• Shift+sağ: <white>rebirth -1"));
            }
            inv.setItem(31, Items.make(Material.ARROW, "<yellow>Geri"));
        }

        @Override
        public void onClick(Player p, int slot, ClickType click) {
            if (!allowed(p)) return;
            if (slot == 31) { new Players(0).open(p); return; }
            OfflinePlayer op = Bukkit.getOfflinePlayer(target);
            Player online = Bukkit.getPlayer(target);
            PlayerData d = plugin.players().get(target);
            double money = click.isShiftClick() ? 10000 : 1000;
            switch (slot) {
                case 10 -> plugin.economy().deposit(op, money);
                case 11 -> { double have = plugin.economy().balance(target); plugin.economy().withdraw(op, Math.min(money, have)); }
                case 13 -> {
                    int delta = (click.isRightClick() ? -1 : 1) * (click.isShiftClick() ? 10 : 1);
                    d.level = Math.max(1, Math.min(com.stowny.managers.LevelManager.MAX, d.level + delta));
                    d.xp = 0;
                    plugin.players().markDirty();
                }
                case 14 -> {
                    long amt = click.isShiftClick() ? 10000 : 1000;
                    if (click.isRightClick()) d.xp = Math.max(0, d.xp - amt);
                    else plugin.levels().addXp(target, amt);
                    plugin.players().markDirty();
                }
                case 15 -> { if (online != null) { p.closeInventory(); p.teleport(online.getLocation()); } return; }
                case 16 -> { if (online != null) { online.teleport(p.getLocation()); } return; }
                default -> {
                    Profession[] order = Profession.values();
                    for (int i = 0; i < 3; i++) {
                        if (slot != profSlots[i]) continue;
                        Profession pr = order[i];
                        int[] st = d.prof(pr);
                        if (click.isShiftClick()) {
                            int r = d.rebirth(pr) + (click.isRightClick() ? -1 : 1);
                            d.rebirth.put(pr, Math.max(0, Math.min(plugin.professions().maxRebirth(), r)));
                        } else {
                            st[0] = Math.max(1, Math.min(Profession.MAX_LEVEL, st[0] + (click.isRightClick() ? -1 : 1)));
                            st[1] = 0;
                        }
                        plugin.players().markDirty();
                    }
                }
            }
            render();
        }
    }

    // ============================== SAVASLAR ==============================
    private class Wars extends GuiHolder {
        private final List<War> list = new ArrayList<>(plugin.wars().all().values());

        Wars() {
            super(6, Msg.mm("<dark_red>Savaşlar"));
            ItemStack f = Items.make(Material.BLACK_STAINED_GLASS_PANE, " ");
            for (int i = 45; i < 54; i++) inv.setItem(i, f);
            inv.setItem(49, Items.make(Material.BARRIER, "<red>Geri"));
            for (int i = 0; i < Math.min(45, list.size()); i++) {
                War w = list.get(i);
                inv.setItem(i, Items.make(w.active ? Material.NETHERITE_SWORD : Material.WOODEN_SWORD,
                        "<red><bold>" + Msg.esc(w.attacker) + " <gray>→ <white>" + Msg.esc(w.defender),
                        "<gray>Durum: " + (w.active ? "<red>aktif" : "<yellow>hazırlık"),
                        "<yellow>Sol tık: savaşı sonlandır"));
            }
        }

        @Override
        public void onClick(Player p, int slot, ClickType click) {
            if (!allowed(p)) return;
            if (slot == 49) { new Main().open(p); return; }
            if (slot < 45 && slot < list.size()) {
                plugin.wars().cancel(list.get(slot).defender);
                Msg.send(p, "<green>Savaş sonlandırıldı.");
                new Wars().open(p);
            }
        }
    }

    // ============================== AYARLAR ==============================
    private class Settings extends GuiHolder {
        Settings() {
            super(4, Msg.mm("<dark_red>Ayarlar"));
            border(this, 4);
            for (int i = 0; i < TOGGLES.length && i < 21; i++) {
                String[] t = TOGGLES[i];
                boolean locked = LOCKED.contains(t[0]);
                boolean on = locked || plugin.getConfig().getBoolean(t[0], false);
                Material m = Material.matchMaterial(t[2]);
                ItemStack it = Items.make(m == null ? Material.PAPER : m, (on ? "<green>● " : "<red>○ ") + t[1],
                        "<gray>" + t[3], on ? "<green>AÇIK" : "<red>KAPALI",
                        locked ? "<gold>🔒 Sistem gereği hep açık" : "<yellow>Tıkla: değiştir");
                inv.setItem(slotFor(i), on ? Items.glow(it) : it);
            }
            inv.setItem(31, Items.make(Material.ARROW, "<yellow>Geri"));
        }

        private int slotFor(int i) { return 10 + (i / 7) * 9 + (i % 7); }

        @Override
        public void onClick(Player p, int slot, ClickType click) {
            if (!allowed(p)) return;
            if (slot == 31) { new Main().open(p); return; }
            for (int i = 0; i < TOGGLES.length && i < 21; i++) {
                if (slot == slotFor(i)) {
                    if (LOCKED.contains(TOGGLES[i][0])) { Msg.send(p, "<gold>🔒 Bu ayar sistem gereği her zaman açık, kapatılamaz."); return; }
                    boolean now = !plugin.getConfig().getBoolean(TOGGLES[i][0], false);
                    persist(TOGGLES[i][0], now);
                    new Settings().open(p);
                    return;
                }
            }
        }
    }
}
