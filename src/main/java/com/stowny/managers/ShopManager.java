package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.model.ChunkPos;
import com.stowny.model.Town;
import com.stowny.util.Items;
import com.stowny.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Sandik magazasi: bir sandikta birden fazla urun, ayri fiyatlar, acik/kapali, satis istatistigi. */
public class ShopManager implements Listener {

    public static class Product {
        public ItemStack item;
        public double price;

        public Product(ItemStack item, double price) {
            this.item = item;
            this.price = price;
        }
    }

    public static class Shop {
        public UUID owner;
        public String name = "Mağaza";
        public boolean open = true;
        public int sales;
        public double earned;
        public final List<Product> products = new ArrayList<>();
        public final List<String> locs = new ArrayList<>();
    }

    private final STowny plugin;
    private final File file;
    private final Map<String, Shop> byLoc = new HashMap<>();
    private final Set<Shop> shops = new LinkedHashSet<>();

    public ShopManager(STowny plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "shops.yml");
        load();
    }

    public static String key(Location l) {
        return l.getWorld().getName() + ";" + l.getBlockX() + ";" + l.getBlockY() + ";" + l.getBlockZ();
    }

    public Shop shopAt(Block b) { return byLoc.get(key(b.getLocation())); }

    public Set<Shop> all() { return shops; }

    public int maxProducts() { return Math.max(1, Math.min(7, plugin.getConfig().getInt("shop.max-products", 7))); }

    private List<Location> halves(Block b) {
        List<Location> out = new ArrayList<>();
        if (!(b.getState() instanceof Container c)) return out;
        InventoryHolder h = c.getInventory().getHolder();
        if (h instanceof DoubleChest dc) {
            if (dc.getLeftSide() instanceof Container l) out.add(l.getLocation());
            if (dc.getRightSide() instanceof Container r) out.add(r.getLocation());
        }
        if (out.isEmpty()) out.add(b.getLocation());
        return out;
    }

    /** @return hata mesaji, basariliysa null */
    public String create(Player p, Block b, String name, Shop[] out) {
        Material t = b.getType();
        if (t != Material.CHEST && t != Material.TRAPPED_CHEST && t != Material.BARREL) return "Bir sandığa (veya varile) bakmalısın.";
        if (shopAt(b) != null) return "Bu sandık zaten bir mağaza.";
        long mine = shops.stream().filter(s -> s.owner.equals(p.getUniqueId())).count();
        int limit = plugin.getConfig().getInt("shop.max-shops-per-player", 5);
        if (mine >= limit) return "En fazla " + limit + " mağaza açabilirsin.";
        Town owner = ownerTown(b.getLocation());
        if (plugin.getConfig().getBoolean("shop.require-own-claim", true)) {
            if (owner == null || !owner.isResident(p.getUniqueId())) return "Mağazayı sadece kendi kasabanın arazisinde açabilirsin.";
        } else if (owner != null && !owner.canBreak(p.getUniqueId())) {
            return "Bu arazide mağaza açamazsın.";
        }
        Shop s = new Shop();
        s.owner = p.getUniqueId();
        if (name != null && !name.isBlank()) s.name = name;
        for (Location l : halves(b)) {
            String k = key(l);
            if (byLoc.containsKey(k)) return "Bu sandığın diğer yarısı başka bir mağazaya ait.";
            s.locs.add(k);
        }
        for (String k : s.locs) byLoc.put(k, s);
        shops.add(s);
        save();
        if (out != null && out.length > 0) out[0] = s;
        return null;
    }

    public void remove(Shop s) {
        for (String k : s.locs) byLoc.remove(k);
        shops.remove(s);
        save();
    }

    public String addProduct(Shop s, ItemStack item) {
        if (Items.empty(item) || plugin.wars().isFlag(item)) return "Bu eşya mağazaya eklenemez.";
        if (s.products.size() >= maxProducts()) return "Bir mağazada en fazla " + maxProducts() + " ürün olabilir.";
        ItemStack one = item.clone();
        one.setAmount(1);
        for (Product p : s.products) if (p.item.isSimilar(one)) return "Bu ürün zaten ekli.";
        s.products.add(new Product(one, plugin.getConfig().getDouble("shop.default-price", 10)));
        save();
        return null;
    }

    private Inventory inventoryOf(Shop s) {
        String[] a = s.locs.get(0).split(";");
        org.bukkit.World w = Bukkit.getWorld(a[0]);
        if (w == null) return null;
        Block b = w.getBlockAt(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]));
        return b.getState() instanceof Container c ? c.getInventory() : null;
    }

    public int stock(Shop s, Product pr) {
        Inventory inv = inventoryOf(s);
        if (inv == null) return 0;
        int total = 0;
        for (ItemStack it : inv.getContents()) if (it != null && it.isSimilar(pr.item)) total += it.getAmount();
        return total;
    }

    public String buy(Player buyer, Shop s, Product pr, int qty) {
        if (!s.open) return "Mağaza şu an kapalı.";
        Inventory inv = inventoryOf(s);
        if (inv == null) return "Mağaza şu an kullanılamıyor.";
        if (stock(s, pr) < qty) return "Mağazada yeterli stok yok.";
        double total = pr.price * qty;
        OfflinePlayer owner = Bukkit.getOfflinePlayer(s.owner);
        if (!plugin.economy().has(buyer, total)) return "Yetersiz bakiye. Gerekli: " + plugin.economy().format(total);
        ItemStack take = pr.item.clone();
        take.setAmount(qty);
        if (!inv.removeItem(take).isEmpty()) return "Stok alınamadı, tekrar dene.";
        plugin.economy().withdraw(buyer, total);
        plugin.economy().deposit(owner, total);
        Items.give(buyer, take.clone());
        s.sales += qty;
        s.earned += total;
        save();
        Msg.send(buyer, "<green>Satın alındı: <white>" + qty + "x <gray>→ <white>-" + plugin.economy().format(total));
        Player op = owner.getPlayer();
        if (op != null) Msg.send(op, "<green>Mağazandan satış: <white>" + buyer.getName() + " <gray>" + qty + " adet, <white>+" + plugin.economy().format(total));
        if (!buyer.getUniqueId().equals(s.owner)) {
            long xp = Math.min(plugin.getConfig().getLong("shop.xp-cap", 30), 2 + (long) (total / 50));
            plugin.levels().addXp(buyer.getUniqueId(), xp);
            plugin.levels().addXp(s.owner, xp + 3);
            plugin.quests().progress(buyer.getUniqueId(), QuestManager.Type.TRADE, 1);
            plugin.quests().progress(s.owner, QuestManager.Type.TRADE, 1);
        }
        return null;
    }

    private Town ownerTown(Location l) {
        String n = plugin.data().getClaimOwner(new ChunkPos(l.getWorld().getName(), l.getBlockX() >> 4, l.getBlockZ() >> 4));
        return n == null ? null : plugin.data().getTown(n);
    }

    public boolean canManage(Player p, Shop s) {
        return p.getUniqueId().equals(s.owner) || p.hasPermission("stowny.admin");
    }

    // ---------------------------- eventler ----------------------------
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND || e.getClickedBlock() == null) return;
        Shop s = shopAt(e.getClickedBlock());
        if (s == null) return;
        Player p = e.getPlayer();
        boolean manage = canManage(p, s);
        if (manage && !p.isSneaking()) return; // sahip sandigi normal acar
        e.setCancelled(true);
        if (manage) plugin.menus().openShopSetup(p, s, -1);
        else plugin.menus().openShop(p, s);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(BlockBreakEvent e) {
        Shop s = shopAt(e.getBlock());
        if (s == null) return;
        if (!canManage(e.getPlayer(), s)) {
            e.setCancelled(true);
            Msg.send(e.getPlayer(), "<red>Bu bir mağaza sandığı, kıramazsın.");
        } else if (!e.isCancelled()) {
            remove(s);
            Msg.send(e.getPlayer(), "<yellow>Mağaza kaldırıldı.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onExplode(EntityExplodeEvent e) { e.blockList().removeIf(b -> shopAt(b) != null); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onExplode(BlockExplodeEvent e) { e.blockList().removeIf(b -> shopAt(b) != null); }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHopper(InventoryMoveItemEvent e) {
        Location l = e.getSource().getLocation();
        if (l != null && byLoc.containsKey(key(l))) e.setCancelled(true);
    }

    // ---------------------------- kayit ----------------------------
    private void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = y.getConfigurationSection("shops");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection c = sec.getConfigurationSection(id);
            if (c == null) continue;
            try {
                Shop s = new Shop();
                s.owner = UUID.fromString(c.getString("owner"));
                s.name = c.getString("name", "Mağaza");
                s.open = c.getBoolean("open", true);
                s.sales = c.getInt("sales");
                s.earned = c.getDouble("earned");
                s.locs.addAll(c.getStringList("locs"));
                if (c.contains("item")) { // eski tek urunlu kayit
                    s.products.add(new Product(Items.decode(c.getString("item")), c.getDouble("price")));
                }
                ConfigurationSection ps = c.getConfigurationSection("products");
                if (ps != null) {
                    for (String k : ps.getKeys(false)) {
                        s.products.add(new Product(Items.decode(ps.getString(k + ".item")), ps.getDouble(k + ".price")));
                    }
                }
                shops.add(s);
                for (String k : s.locs) byLoc.put(k, s);
            } catch (Exception ex) {
                plugin.getLogger().warning("Bozuk magaza kaydi atlandi: " + id);
            }
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        int i = 0;
        for (Shop s : shops) {
            String p = "shops." + (i++);
            y.set(p + ".owner", s.owner.toString());
            y.set(p + ".name", s.name);
            y.set(p + ".open", s.open);
            y.set(p + ".sales", s.sales);
            y.set(p + ".earned", s.earned);
            y.set(p + ".locs", s.locs);
            int j = 0;
            for (Product pr : s.products) {
                y.set(p + ".products." + j + ".item", Items.encode(pr.item));
                y.set(p + ".products." + j + ".price", pr.price);
                j++;
            }
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("shops.yml kaydedilemedi: " + e.getMessage());
        }
    }
}
