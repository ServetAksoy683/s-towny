package com.stowny.gui;

import com.stowny.STowny;
import com.stowny.managers.LevelManager;
import com.stowny.managers.MarketManager;
import com.stowny.managers.QuestManager;
import com.stowny.managers.ShopManager;
import com.stowny.model.PlayerData;
import com.stowny.model.Profession;
import com.stowny.util.Items;
import com.stowny.util.Msg;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Meslekler, seviye, gorev, market ve magaza menuleri (dokunmatik/Bedrock dostu: tek tikla calisir). */
public class Menus {

    private final STowny plugin;

    public Menus(STowny plugin) {
        this.plugin = plugin;
    }

    private ItemStack nav(Material m, String name, String... lore) { return Items.make(m, name, lore); }

    private ItemStack pane(Material m) { return Items.make(m, " "); }

    /** Cerceve: ust/alt satir + yan sutunlar. */
    private void frame(GuiHolder g, int rows, Material pane) {
        for (int i = 0; i < rows * 9; i++) {
            int r = i / 9, c = i % 9;
            if (r == 0 || r == rows - 1 || c == 0 || c == 8) g.inv.setItem(i, pane(pane));
        }
    }

    // =========================== BOLGE SECIMI ===========================
    public void openRegions(Player p) {
        if (org.bukkit.Bukkit.isPrimaryThread()) new RegionMenu(plugin).open(p);
        else org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) new RegionMenu(plugin).open(p); });
    }

    // =========================== MESLEKLER ===========================
    public void openProfessions(Player p) { new ProfMenu(p).open(p); }

    private class ProfMenu extends GuiHolder {
        private final int[] iconSlots = {10, 13, 16};
        private final int[] infoSlots = {19, 22, 25};

        ProfMenu(Player p) {
            super(4, Msg.mm("<dark_gray>Meslekler"));
            frame(this, 4, Material.BLACK_STAINED_GLASS_PANE);
            for (int i = 0; i < 36; i++) if (inv.getItem(i) == null) inv.setItem(i, pane(Material.GRAY_STAINED_GLASS_PANE));
            PlayerData d = plugin.players().get(p.getUniqueId());
            plugin.quests().ensureToday(d);
            inv.setItem(4, Items.make(Material.NAME_TAG, "<gold><bold>Mesleğin",
                    d.active == null ? "<gray>Henüz bir meslek seçmedin." : "<gray>Aktif meslek: " + d.active.colored(),
                    "<dark_gray>Sadece aktif mesleğin kazanç sağlar."));
            Profession[] order = Profession.values();
            for (int i = 0; i < 3; i++) {
                Profession pr = order[i];
                int[] st = d.prof(pr);
                boolean max = st[0] >= Profession.MAX_LEVEL;
                long need = plugin.professions().xpFor(st[0]);
                boolean active = d.active == pr;
                List<String> lore = new ArrayList<>();
                lore.add(active ? "<green><bold>● AKTİF" : d.active == null ? "<yellow>Seçmek için tıkla" : "<red>Önce mevcut meslekten ayrıl");
                lore.add("");
                lore.add("<gray>Seviye: <white>" + st[0] + "<gray>/" + Profession.MAX_LEVEL);
                lore.add(max ? "<gold>Maksimum seviye!" : Msg.bar(st[1] / (double) need, 16) + " <gray>" + st[1] + "/" + need);
                int rbN = d.rebirth(pr);
                lore.add("<gray>Para: <green>x" + Msg.num(plugin.professions().moneyMult(st[0]) * plugin.professions().rebirthMoney(rbN))
                        + " <gray>XP: <aqua>x" + Msg.num(plugin.professions().xpMult(st[0]) * plugin.professions().rebirthXp(rbN)));
                lore.add("<gray>Rebirth: <yellow>" + rbN + "<gray>/" + plugin.professions().maxRebirth());
                lore.add(plugin.professions().skillText(pr, rbN));
                if (max && rbN < plugin.professions().maxRebirth()) lore.add("<gold>Rebirth hazır! <gray>Sağ tık: <white>/st rebirth");
                lore.add("<gray>Bugün: <gold>" + Msg.num(d.earnedToday.getOrDefault(pr, 0.0))
                        + "<gray>/" + Msg.num(plugin.professions().dailyCap(st[0]) * plugin.professions().rebirthMoney(rbN)));
                ItemStack it = Items.make(pr.icon, 1, pr.colored(), lore);
                inv.setItem(iconSlots[i], active ? Items.glow(it) : it);
                inv.setItem(infoSlots[i], Items.make(Material.BOOK, pr.color + "Kazanç listesi", "<gray>Hangi blok ne kadar kazandırır?"));
            }
            inv.setItem(31, d.active == null
                    ? Items.make(Material.GRAY_DYE, "<gray>Meslekten ayrıl", "<dark_gray>Aktif bir mesleğin yok.")
                    : Items.make(Material.RED_DYE, "<red><bold>Meslekten Ayrıl", "<gray>Şu an: " + d.active.colored(),
                            "<gray>Seviyen ve ilerlemen korunur,", "<gray>sonra başka meslek seçebilirsin."));
            inv.setItem(35, nav(Material.BARRIER, "<red>Kapat"));
        }

        @Override
        public void onClick(Player p, int slot, ClickType click) {
            Profession[] order = Profession.values();
            for (int i = 0; i < 3; i++) {
                if (slot == iconSlots[i]) {
                    if (click == ClickType.RIGHT || click == ClickType.SHIFT_RIGHT) { p.closeInventory(); plugin.professions().rebirth(p, new String[]{order[i].key()}); return; }
                    choose(p, order[i]); return;
                }
                if (slot == infoSlots[i]) { new ProfDetail(order[i], 0, p).open(p); return; }
            }
            if (slot == 31) {
                PlayerData d = plugin.players().get(p.getUniqueId());
                if (d.active != null) {
                    Msg.send(p, "<yellow>" + d.active.display + " mesleğinden ayrıldın. Yeni bir meslek seçebilirsin.");
                    d.active = null;
                    plugin.players().markDirty();
                    openProfessions(p);
                }
            } else if (slot == 35) p.closeInventory();
        }

        private void choose(Player p, Profession pr) {
            PlayerData d = plugin.players().get(p.getUniqueId());
            if (d.active == pr) return;
            if (d.active != null) { Msg.send(p, "<red>Önce mevcut mesleğinden ayrılmalısın."); return; }
            d.active = pr;
            plugin.players().markDirty();
            Msg.send(p, "<green>Artık bir " + pr.colored() + "<green> oldun! Mesleğin bloklarını kırarak kazan.");
            openProfessions(p);
        }
    }

    private class ProfDetail extends GuiHolder {
        private final Profession prof;
        private final int page;
        private final int pages;

        ProfDetail(Profession prof, int page, Player p) {
            super(6, Msg.mm(prof.color + "<bold>" + prof.display + " <dark_gray>- Kazançlar"));
            this.prof = prof;
            List<Map.Entry<Material, double[]>> list = plugin.professions().sorted(prof);
            this.pages = Math.max(1, (list.size() + 44) / 45);
            this.page = Math.max(0, Math.min(page, pages - 1));
            int lvl = plugin.players().get(p.getUniqueId()).prof(prof)[0];
            int rbD = plugin.players().get(p.getUniqueId()).rebirth(prof);
            for (int i = 0; i < 45; i++) {
                int idx = this.page * 45 + i;
                if (idx >= list.size()) continue;
                Map.Entry<Material, double[]> e = list.get(idx);
                double xp = e.getValue()[0] * plugin.professions().xpMult(lvl) * plugin.professions().rebirthXp(rbD);
                double money = e.getValue()[1] * plugin.professions().moneyMult(lvl) * plugin.professions().rebirthMoney(rbD);
                Material icon = e.getKey().isItem() ? e.getKey() : Material.PAPER;
                inv.setItem(i, Items.make(icon, 1, prof.color + e.getKey().name().replace('_', ' '),
                        List.of("<gray>XP: <aqua>+" + Msg.num(xp), "<gray>Para: <gold>+" + Msg.num(money), "<dark_gray>(seviyene göre)")));
            }
            ItemStack b = pane(Material.BLACK_STAINED_GLASS_PANE);
            for (int i = 45; i < 54; i++) inv.setItem(i, b);
            if (this.page > 0) inv.setItem(45, nav(Material.ARROW, "<yellow>« Önceki"));
            inv.setItem(49, nav(Material.BARRIER, "<red>Geri <gray>(" + (this.page + 1) + "/" + pages + ")"));
            if (this.page < pages - 1) inv.setItem(53, nav(Material.ARROW, "<yellow>Sonraki »"));
        }

        @Override
        public void onClick(Player p, int slot, ClickType click) {
            if (slot == 45 && page > 0) new ProfDetail(prof, page - 1, p).open(p);
            else if (slot == 53 && page < pages - 1) new ProfDetail(prof, page + 1, p).open(p);
            else if (slot == 49) openProfessions(p);
        }
    }

    // =========================== SEVIYE ===========================
    private static final int[] LEVEL_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};

    public void openLevels(Player p, int page) { new LevelMenu(p, page).open(p); }

    private class LevelMenu extends GuiHolder {
        private final int page;
        private final int pages;
        private final List<Integer> levels = new ArrayList<>(plugin.levels().rewards().keySet());

        LevelMenu(Player p, int page) {
            super(6, Msg.mm("<dark_gray>Seviye Ödülleri"));
            this.pages = Math.max(1, (levels.size() + LEVEL_SLOTS.length - 1) / LEVEL_SLOTS.length);
            this.page = Math.max(0, Math.min(page, pages - 1));
            frame(this, 6, Material.BLACK_STAINED_GLASS_PANE);
            PlayerData d = plugin.players().get(p.getUniqueId());

            long need = d.level >= LevelManager.MAX ? 1 : plugin.levels().xpFor(d.level);
            inv.setItem(4, Items.make(Material.EXPERIENCE_BOTTLE, "<gold><bold>Seviye " + d.level + " <gray>/ " + LevelManager.MAX,
                    d.level >= LevelManager.MAX ? "<gold>Maksimum seviye!" : Msg.bar(d.xp / (double) need, 20),
                    d.level >= LevelManager.MAX ? "" : "<gray>" + d.xp + " / " + need + " XP"));

            for (int i = 0; i < LEVEL_SLOTS.length; i++) {
                int idx = this.page * LEVEL_SLOTS.length + i;
                if (idx >= levels.size()) break;
                int lvl = levels.get(idx);
                LevelManager.Reward r = plugin.levels().rewards().get(lvl);
                boolean reached = d.level >= lvl;
                boolean claimed = d.claimedRewards.contains(lvl);
                List<String> lore = new ArrayList<>();
                if (r.money > 0) lore.add("<gold>⛁ " + plugin.economy().format(r.money));
                if (!r.items.isEmpty()) lore.add("<white>▣ " + r.items.size() + " eşya");
                if (!r.commands.isEmpty()) lore.add("<light_purple>✦ Özel ödül");
                if (!r.description.isEmpty()) lore.add("<dark_gray>" + r.description);
                lore.add("");
                ItemStack it;
                if (claimed) {
                    lore.add("<green>✔ Alındı");
                    it = Items.make(Material.LIME_STAINED_GLASS_PANE, "<green>Seviye " + lvl, lore);
                } else if (reached) {
                    lore.add("<yellow>▶ Almak için tıkla!");
                    it = Items.glow(Items.make(Material.CHEST, "<yellow><bold>Seviye " + lvl, lore));
                } else {
                    lore.add("<red>🔒 " + (lvl - d.level) + " seviye kaldı");
                    it = Items.make(Material.RED_STAINED_GLASS_PANE, "<gray>Seviye " + lvl, lore);
                }
                inv.setItem(LEVEL_SLOTS[i], it);
            }
            if (this.page > 0) inv.setItem(45, nav(Material.ARROW, "<yellow>« Önceki sayfa"));
            inv.setItem(47, Items.make(Material.CLOCK, "<aqua>Günlük XP", "<gray>24 saatte bir alınır.", "<yellow>▶ Tıkla"));
            inv.setItem(49, nav(Material.BARRIER, "<red>Kapat", "<gray>Sayfa " + (this.page + 1) + "/" + pages));
            inv.setItem(51, Items.make(Material.WRITABLE_BOOK, "<green>Günlük Görevler", "<yellow>▶ Tıkla"));
            if (this.page < pages - 1) inv.setItem(53, nav(Material.ARROW, "<yellow>Sonraki sayfa »"));
        }

        @Override
        public void onClick(Player p, int slot, ClickType click) {
            if (slot == 45 && page > 0) openLevels(p, page - 1);
            else if (slot == 53 && page < pages - 1) openLevels(p, page + 1);
            else if (slot == 47) { plugin.commands().daily(p); openLevels(p, page); }
            else if (slot == 49) p.closeInventory();
            else if (slot == 51) openQuests(p);
            else {
                for (int i = 0; i < LEVEL_SLOTS.length; i++) {
                    if (LEVEL_SLOTS[i] != slot) continue;
                    int idx = page * LEVEL_SLOTS.length + i;
                    if (idx < levels.size()) {
                        if (!plugin.levels().claim(p, levels.get(idx))) Msg.send(p, "<red>Bu ödülü şu an alamazsın.");
                        openLevels(p, page);
                    }
                    return;
                }
            }
        }
    }

    // =========================== GOREVLER ===========================
    public void openQuests(Player p) { new QuestMenu(p).open(p); }

    private class QuestMenu extends GuiHolder {
        QuestMenu(Player p) {
            super(3, Msg.mm("<dark_gray>Günlük Görevler"));
            for (int i = 0; i < 27; i++) inv.setItem(i, pane(Material.GRAY_STAINED_GLASS_PANE));
            PlayerData d = plugin.players().get(p.getUniqueId());
            plugin.quests().ensureToday(d);
            int[] slots = {11, 13, 15};
            for (int i = 0; i < d.quests.size() && i < 3; i++) {
                PlayerData.QuestProgress q = d.quests.get(i);
                QuestManager.Template t = plugin.quests().template(q.id);
                if (t == null) continue;
                Material mat = q.done ? Material.LIME_DYE : switch (t.diff()) {
                    case EASY -> Material.PAPER;
                    case MEDIUM -> Material.MAP;
                    case HARD -> Material.FILLED_MAP;
                };
                inv.setItem(slots[i], Items.make(mat, 1, t.diff().color + "<bold>" + t.diff().label + " Görev", List.of(
                        "<white>" + t.title(),
                        Msg.bar(q.progress / (double) t.target(), 16) + " <gray>" + q.progress + "/" + t.target(),
                        "",
                        "<gray>Ödül: <gold>" + plugin.economy().format(t.money()) + "<gray> + <aqua>" + t.xp() + " XP",
                        q.done ? "<green>✔ Tamamlandı" : "<yellow>Devam ediyor")));
            }
            inv.setItem(22, Items.make(Material.CLOCK, "<aqua>Yenilenmeye: <white>" + Msg.time(plugin.quests().nextResetMillis())));
            inv.setItem(18, nav(Material.ARROW, "<yellow>« Seviye menüsü"));
        }

        @Override
        public void onClick(Player p, int slot, ClickType click) {
            if (slot == 18) openLevels(p, 0);
        }
    }

    // =========================== MARKET ===========================
    public void openMarket(Player p, int page) { new MarketMenu(page).open(p); }

    private class MarketMenu extends GuiHolder {
        private final int page;
        private final int pages;
        private final List<MarketManager.Entry> list = new ArrayList<>(plugin.market().entries().values());

        MarketMenu(int page) {
            super(6, Msg.mm("<dark_gray>Market"));
            this.pages = Math.max(1, (list.size() + 44) / 45);
            this.page = Math.max(0, Math.min(page, pages - 1));
            for (int i = 0; i < 45; i++) {
                int idx = this.page * 45 + i;
                if (idx < list.size()) inv.setItem(i, plugin.market().icon(list.get(idx)));
            }
            ItemStack b = pane(Material.BLACK_STAINED_GLASS_PANE);
            for (int i = 45; i < 54; i++) inv.setItem(i, b);
            if (this.page > 0) inv.setItem(45, nav(Material.ARROW, "<yellow>« Önceki sayfa"));
            inv.setItem(49, Items.make(Material.GOLD_INGOT, "<gold>Sayfa " + (this.page + 1) + "/" + pages));
            if (this.page < pages - 1) inv.setItem(53, nav(Material.ARROW, "<yellow>Sonraki sayfa »"));
        }

        @Override
        public void onClick(Player p, int slot, ClickType click) {
            if (slot == 45 && page > 0) openMarket(p, page - 1);
            else if (slot == 53 && page < pages - 1) openMarket(p, page + 1);
            else if (slot >= 0 && slot < 45) {
                int idx = page * 45 + slot;
                if (idx < list.size()) plugin.market().buy(p, list.get(idx));
            }
        }
    }

    // =========================== MAGAZA: MUSTERI ===========================
    private static final int[] PRODUCT_SLOTS = {10, 11, 12, 13, 14, 15, 16};

    public void openShop(Player p, ShopManager.Shop s) { new ShopMenu(p, s).open(p); }

    private class ShopMenu extends GuiHolder {
        private final ShopManager.Shop shop;

        ShopMenu(Player p, ShopManager.Shop s) {
            super(4, Msg.mm("<dark_gray>" + Msg.esc(s.name)));
            this.shop = s;
            frame(this, 4, Material.BLACK_STAINED_GLASS_PANE);
            for (int i = 0; i < 36; i++) if (inv.getItem(i) == null) inv.setItem(i, pane(Material.GRAY_STAINED_GLASS_PANE));
            String ownerName = plugin.getServer().getOfflinePlayer(s.owner).getName();
            inv.setItem(4, Items.make(Material.CHEST, "<gold><bold>" + Msg.esc(s.name),
                    "<gray>Sahibi: <white>" + (ownerName == null ? "?" : ownerName),
                    "<gray>Bakiyen: <white>" + plugin.economy().format(plugin.economy().balance(p.getUniqueId())),
                    s.open ? "<green>● Açık" : "<red>● Kapalı"));
            for (int i = 0; i < s.products.size() && i < PRODUCT_SLOTS.length; i++) {
                ShopManager.Product pr = s.products.get(i);
                int stock = plugin.shops().stock(s, pr);
                ItemStack show = pr.item.clone();
                show.setAmount(1);
                var meta = show.getItemMeta();
                List<net.kyori.adventure.text.Component> lore = new ArrayList<>(meta.lore() == null ? List.of() : meta.lore());
                lore.add(Msg.item(""));
                lore.add(Msg.item("<gray>Birim fiyat: <gold>" + plugin.economy().format(pr.price)));
                lore.add(Msg.item(stock > 0 ? "<gray>Stok: <white>" + stock : "<red>Stok yok"));
                if (stock > 0 && s.open) lore.add(Msg.item("<yellow>▶ Satın almak için tıkla"));
                meta.lore(lore);
                show.setItemMeta(meta);
                inv.setItem(PRODUCT_SLOTS[i], show);
            }
            if (s.products.isEmpty()) inv.setItem(13, Items.make(Material.BARRIER, "<red>Bu mağazada henüz ürün yok"));
            inv.setItem(31, nav(Material.BARRIER, "<red>Kapat"));
        }

        @Override
        public void onClick(Player p, int slot, ClickType click) {
            if (slot == 31) { p.closeInventory(); return; }
            for (int i = 0; i < PRODUCT_SLOTS.length; i++) {
                if (PRODUCT_SLOTS[i] == slot && i < shop.products.size()) {
                    if (!shop.open) { Msg.send(p, "<red>Mağaza şu an kapalı."); return; }
                    if (plugin.shops().stock(shop, shop.products.get(i)) <= 0) { Msg.send(p, "<red>Bu ürün tükendi."); return; }
                    new QtyMenu(p, shop, shop.products.get(i)).open(p);
                    return;
                }
            }
        }
    }

    private class QtyMenu extends GuiHolder {
        private final ShopManager.Shop shop;
        private final ShopManager.Product product;
        private final int[] qty = {1, 4, 8, 16, 32, 64};

        QtyMenu(Player p, ShopManager.Shop s, ShopManager.Product pr) {
            super(3, Msg.mm("<dark_gray>Kaç adet?"));
            this.shop = s;
            this.product = pr;
            for (int i = 0; i < 27; i++) inv.setItem(i, pane(Material.GRAY_STAINED_GLASS_PANE));
            int stock = plugin.shops().stock(s, pr);
            ItemStack show = pr.item.clone();
            show.setAmount(1);
            inv.setItem(4, show);
            inv.setItem(22, Items.make(Material.PAPER, "<gold>Birim: " + plugin.economy().format(pr.price),
                    "<gray>Stok: <white>" + stock, "<gray>Bakiyen: <white>" + plugin.economy().format(plugin.economy().balance(p.getUniqueId()))));
            for (int i = 0; i < qty.length; i++) {
                boolean ok = stock >= qty[i];
                inv.setItem(10 + i, Items.make(ok ? Material.LIME_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE, qty[i],
                        (ok ? "<green>" : "<red>") + qty[i] + " adet",
                        "<gray>Toplam: <gold>" + plugin.economy().format(pr.price * qty[i]), ok ? "<yellow>▶ Satın al" : "<red>Yeterli stok yok"));
            }
            inv.setItem(18, nav(Material.ARROW, "<yellow>« Geri"));
        }

        @Override
        public void onClick(Player p, int slot, ClickType click) {
            if (slot == 18) { openShop(p, shop); return; }
            if (slot >= 10 && slot < 10 + qty.length) {
                String err = plugin.shops().buy(p, shop, product, qty[slot - 10]);
                if (err != null) Msg.send(p, "<red>" + err);
                new QtyMenu(p, shop, product).open(p);
            }
        }
    }

    // =========================== MAGAZA: SAHIP (AYAR) ===========================
    public void openShopSetup(Player p, ShopManager.Shop s, int selected) { new SetupMenu(p, s, selected).open(p); }

    private class SetupMenu extends GuiHolder {
        private final ShopManager.Shop shop;
        private final int sel;
        private boolean confirmDelete;

        SetupMenu(Player p, ShopManager.Shop s, int selected) {
            super(5, Msg.mm("<dark_gray>Mağaza Ayarları"));
            this.shop = s;
            this.sel = selected >= 0 && selected < s.products.size() ? selected : -1;
            frame(this, 5, Material.BLACK_STAINED_GLASS_PANE);
            for (int i = 0; i < 45; i++) if (inv.getItem(i) == null) inv.setItem(i, pane(Material.GRAY_STAINED_GLASS_PANE));

            inv.setItem(4, Items.make(Material.CHEST, "<gold><bold>" + Msg.esc(s.name),
                    "<gray>Satılan: <white>" + s.sales + " adet", "<gray>Kazanç: <gold>" + plugin.economy().format(s.earned),
                    "<dark_gray>İsim: /st shop ad <isim>"));
            inv.setItem(2, s.open
                    ? Items.make(Material.LIME_DYE, "<green><bold>Mağaza AÇIK", "<gray>Kapatmak için tıkla")
                    : Items.make(Material.RED_DYE, "<red><bold>Mağaza KAPALI", "<gray>Açmak için tıkla"));
            inv.setItem(6, Items.make(Material.HOPPER, "<aqua>Ürün ekle",
                    "<gray>Aşağıdaki <white>kendi envanterinden<gray> bir eşyaya tıkla.",
                    "<gray>Ürünler: <white>" + s.products.size() + "<gray>/" + plugin.shops().maxProducts()));

            for (int i = 0; i < PRODUCT_SLOTS.length; i++) {
                if (i >= shop.products.size()) {
                    inv.setItem(PRODUCT_SLOTS[i], Items.make(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "<dark_gray>Boş ürün yuvası"));
                    continue;
                }
                ShopManager.Product pr = shop.products.get(i);
                ItemStack show = pr.item.clone();
                show.setAmount(1);
                var meta = show.getItemMeta();
                List<net.kyori.adventure.text.Component> lore = new ArrayList<>(meta.lore() == null ? List.of() : meta.lore());
                lore.add(Msg.item(""));
                lore.add(Msg.item("<gray>Fiyat: <gold>" + plugin.economy().format(pr.price)));
                lore.add(Msg.item("<gray>Stok: <white>" + plugin.shops().stock(shop, pr)));
                lore.add(Msg.item(i == sel ? "<green>● Seçili" : "<yellow>▶ Fiyat için tıkla"));
                meta.lore(lore);
                show.setItemMeta(meta);
                inv.setItem(PRODUCT_SLOTS[i], i == sel ? Items.glow(show) : show);
            }

            if (sel >= 0) {
                double price = shop.products.get(sel).price;
                inv.setItem(28, Items.make(Material.RED_CONCRETE, "<red>-100", "<gray>Sağ tık: -10"));
                inv.setItem(29, Items.make(Material.RED_STAINED_GLASS_PANE, "<red>-10", "<gray>Sağ tık: -1"));
                inv.setItem(30, Items.make(Material.PINK_STAINED_GLASS_PANE, "<red>-1", "<gray>Sağ tık: -0,1"));
                inv.setItem(31, Items.make(Material.GOLD_INGOT, "<gold><bold>" + plugin.economy().format(price), "<gray>Birim fiyat"));
                inv.setItem(32, Items.make(Material.LIME_STAINED_GLASS_PANE, "<green>+1", "<gray>Sağ tık: +0,1"));
                inv.setItem(33, Items.make(Material.GREEN_STAINED_GLASS_PANE, "<green>+10", "<gray>Sağ tık: +1"));
                inv.setItem(34, Items.make(Material.GREEN_CONCRETE, "<green>+100", "<gray>Sağ tık: +10"));
                inv.setItem(40, Items.make(Material.ORANGE_DYE, "<red>Ürünü kaldır", "<gray>Seçili ürünü mağazadan çıkarır."));
            } else {
                inv.setItem(31, Items.make(Material.PAPER, "<gray>Bir ürün seç", "<dark_gray>Fiyatı ayarlamak için", "<dark_gray>üstteki bir ürüne tıkla."));
            }
            inv.setItem(36, nav(Material.BARRIER, "<red>Kapat"));
            inv.setItem(44, Items.make(Material.TNT, "<dark_red>Mağazayı sil", "<gray>SHIFT + tıkla"));
        }

        @Override
        public void onClick(Player p, int slot, ClickType click) {
            if (slot == 36) { p.closeInventory(); return; }
            if (slot == 2) { shop.open = !shop.open; plugin.shops().save(); openShopSetup(p, shop, sel); return; }
            if (slot == 44) {
                if (click.isShiftClick()) { plugin.shops().remove(shop); Msg.send(p, "<yellow>Mağaza silindi."); p.closeInventory(); }
                else Msg.send(p, "<red>Silmek için SHIFT + tıkla.");
                return;
            }
            for (int i = 0; i < PRODUCT_SLOTS.length; i++) {
                if (PRODUCT_SLOTS[i] == slot && i < shop.products.size()) { openShopSetup(p, shop, i); return; }
            }
            if (sel < 0) return;
            ShopManager.Product pr = shop.products.get(sel);
            if (slot == 40) { shop.products.remove(sel); plugin.shops().save(); openShopSetup(p, shop, -1); return; }
            double[][] steps = {{28, 100, 10}, {29, 10, 1}, {30, 1, 0.1}, {32, 1, 0.1}, {33, 10, 1}, {34, 100, 10}};
            for (double[] st : steps) {
                if ((int) st[0] != slot) continue;
                double amt = click.isRightClick() ? st[2] : st[1];
                pr.price = Math.max(0.01, Math.round((pr.price + (slot < 31 ? -amt : amt)) * 100.0) / 100.0);
                plugin.shops().save();
                openShopSetup(p, shop, sel);
                return;
            }
        }

        @Override
        public void onBottomClick(Player p, ItemStack item, ClickType click) {
            String err = plugin.shops().addProduct(shop, item);
            if (err != null) { Msg.send(p, "<red>" + err); return; }
            openShopSetup(p, shop, shop.products.size() - 1);
        }
    }
}
