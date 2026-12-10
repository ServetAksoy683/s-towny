package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.util.Items;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Towny dunyasi ile diger dunyalar (SMP, lobi...) icin AYRI envanter/ender sandigi/XP.
 * Istisna: Kasa dunyalarinda (crate-worlds) kazanilan esyalar isaretlenir ve Towny'ye gecebilir.
 */
public class InventoryManager implements Listener {

    private final STowny plugin;
    private final File dir;
    private final NamespacedKey crateKey;
    private static final NamespacedKey ORAXEN_ID = new NamespacedKey("oraxen", "id");
    /** `stowny shared` ile verilen (BattlePass vb.) her dunyada gecerli esya. */
    private static final NamespacedKey PHOENIX_KEY = new NamespacedKey("phoenixcrates", "key");
    public static final NamespacedKey SHARED_ID = new NamespacedKey("stowny", "shared");
    private final Map<UUID, Map<String, Integer>> snapshots = new HashMap<>();
    private final Map<UUID, Map<Integer, ItemStack>> deathKept = new HashMap<>();

    public InventoryManager(STowny plugin) {
        this.plugin = plugin;
        this.dir = new File(plugin.getDataFolder(), "inventories");
        this.crateKey = new NamespacedKey(plugin, "crate_item");
    }

    public boolean enabled() {
        return plugin.getConfig().getBoolean("inventory-separation.enabled", true)
                && plugin.getConfig().getBoolean("world-restriction.enabled", false);
    }

    private String groupOf(World w) { return plugin.worlds().isAllowed(w) ? "towny" : "main"; }

    private boolean isCrateWorld(World w) {
        for (String s : plugin.getConfig().getStringList("inventory-separation.crate-worlds")) {
            if (s.equalsIgnoreCase(w.getName())) return true;
        }
        return false;
    }

    private File fileOf(UUID id) { return new File(dir, id + ".yml"); }

    // ---------------------------- kasa isareti ----------------------------
    public boolean isCrateItem(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(crateKey, PersistentDataType.BYTE);
    }

    /** Oraxen (oraxen:id) / config'teki shared-keys anahtarini tasiyan ozel esya mi? */
    public boolean hasSharedKey(ItemStack it) {
        if (Items.empty(it) || !it.hasItemMeta()) return false;
        var keys = it.getItemMeta().getPersistentDataContainer().getKeys();
        if (keys.isEmpty()) return false;
        // Kalici (config'ten bagimsiz): Oraxen, stowny shared ve PhoenixCrates anahtarlari HER ZAMAN ortak
        if (keys.contains(SHARED_ID) || keys.contains(ORAXEN_ID) || keys.contains(PHOENIX_KEY)) return true;
        List<String> cfg = plugin.getConfig().getStringList("inventory-separation.shared-keys");
        if (cfg.isEmpty()) return keys.contains(ORAXEN_ID);
        for (String k : cfg) {
            NamespacedKey nk = NamespacedKey.fromString(k.toLowerCase());
            if (nk != null && keys.contains(nk)) return true;
        }
        return false;
    }

    /** Dunyalar arasi ortak esya mi? Ozel esyalar + (acikse) kasa esyalari. */
    public boolean isShared(ItemStack it) {
        if (Items.empty(it)) return false;
        if (plugin.getConfig().getBoolean("inventory-separation.crate-transfer", true) && isCrateItem(it)) return true;
        return hasSharedKey(it);
    }

    public ItemStack tag(ItemStack it) {
        ItemMeta m = it.getItemMeta();
        if (m == null) return it;
        m.getPersistentDataContainer().set(crateKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    private String keyOf(ItemStack it) {
        return Base64.getEncoder().encodeToString(it.asOne().serializeAsBytes());
    }

    private Map<String, Integer> count(PlayerInventory inv) {
        Map<String, Integer> m = new HashMap<>();
        for (ItemStack s : inv.getStorageContents()) {
            if (Items.empty(s)) continue;
            m.merge(keyOf(s), s.getAmount(), Integer::sum);
        }
        return m;
    }

    /** Kasa dunyasindan cikarken: giris aninda olmayan (yeni) esyalari isaretler. */
    private void diffTag(Player p) {
        Map<String, Integer> before = snapshots.remove(p.getUniqueId());
        if (before == null) return;
        PlayerInventory inv = p.getInventory();
        Map<String, Integer> excess = new HashMap<>();
        for (Map.Entry<String, Integer> e : count(inv).entrySet()) {
            int ex = e.getValue() - before.getOrDefault(e.getKey(), 0);
            if (ex > 0) excess.put(e.getKey(), ex);
        }
        if (excess.isEmpty()) return;
        ItemStack[] c = inv.getStorageContents();
        for (int i = 0; i < c.length; i++) {
            ItemStack s = c[i];
            if (Items.empty(s) || isCrateItem(s)) continue;
            String k = keyOf(s);
            int ex = excess.getOrDefault(k, 0);
            if (ex <= 0) continue;
            if (s.getAmount() <= ex) {
                excess.put(k, ex - s.getAmount());
                inv.setItem(i, tag(s.clone()));
            } else {
                ItemStack tagged = s.clone();
                tagged.setAmount(ex);
                tag(tagged);
                ItemStack rest = s.clone();
                rest.setAmount(s.getAmount() - ex);
                inv.setItem(i, rest);
                excess.put(k, 0);
                Items.give(p, tagged);
            }
        }
    }

    // ---------------------------- takas ----------------------------
    private void swap(Player p, String from, String to) {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(fileOf(p.getUniqueId()));
        PlayerInventory inv = p.getInventory();

        // Ortak esyalar (Oraxen/ozel esyalar + kasa esyalari) HER IKI YONDE de oyuncuyla birlikte tasinir.
        // slot -> esya (zirh/offhand slotlari korunur)
        Map<Integer, ItemStack> carry = new LinkedHashMap<>();
        ItemStack[] cur = inv.getContents();
        for (int i = 0; i < cur.length; i++) {
            if (isShared(cur[i])) {
                carry.put(i, cur[i].clone());
                inv.setItem(i, null);
            }
        }

        write(y, from, p);
        load(y, to, p);
        y.set("active", to);
        for (Map.Entry<Integer, ItemStack> en : carry.entrySet()) {
            int slot = en.getKey();
            if (slot >= 0 && slot < inv.getSize() && Items.empty(inv.getItem(slot))) inv.setItem(slot, en.getValue());
            else Items.give(p, en.getValue());
        }
        try {
            dir.mkdirs();
            y.save(fileOf(p.getUniqueId()));
        } catch (IOException e) {
            plugin.getLogger().warning("Envanter kaydedilemedi (" + p.getName() + "): " + e.getMessage());
        }
    }

    private void write(YamlConfiguration y, String g, Player p) {
        String base = "groups." + g;
        y.set(base, null);
        ItemStack[] c = p.getInventory().getContents();
        for (int i = 0; i < c.length; i++) {
            if (!Items.empty(c[i])) y.set(base + ".inv." + i, Items.encode(c[i]));
        }
        ItemStack[] e = p.getEnderChest().getContents();
        for (int i = 0; i < e.length; i++) {
            if (!Items.empty(e[i])) y.set(base + ".ender." + i, Items.encode(e[i]));
        }
        y.set(base + ".level", p.getLevel());
        y.set(base + ".exp", (double) p.getExp());
    }

    private void load(YamlConfiguration y, String g, Player p) {
        String base = "groups." + g;
        PlayerInventory inv = p.getInventory();
        inv.clear();
        p.getEnderChest().clear();
        var invSec = y.getConfigurationSection(base + ".inv");
        if (invSec != null) {
            for (String k : invSec.getKeys(false)) {
                try { inv.setItem(Integer.parseInt(k), Items.decode(invSec.getString(k))); } catch (Exception ignored) { }
            }
        }
        var enSec = y.getConfigurationSection(base + ".ender");
        if (enSec != null) {
            for (String k : enSec.getKeys(false)) {
                try { p.getEnderChest().setItem(Integer.parseInt(k), Items.decode(enSec.getString(k))); } catch (Exception ignored) { }
            }
        }
        p.setLevel(y.getInt(base + ".level", 0));
        p.setExp((float) y.getDouble(base + ".exp", 0));
    }

    private void sync(Player p) {
        if (!enabled() || !p.isOnline()) return;
        File f = fileOf(p.getUniqueId());
        String active = f.exists() ? YamlConfiguration.loadConfiguration(f).getString("active", "main") : "main";
        String now = groupOf(p.getWorld());
        if (!active.equals(now)) swap(p, active, now);
        if (isCrateWorld(p.getWorld())) snapshots.put(p.getUniqueId(), count(p.getInventory()));
    }

    // ---------------------------- eventler ----------------------------
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> sync(p), 5L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        snapshots.remove(e.getPlayer().getUniqueId());
        // Olu ekranindayken cikarsa esyalar kaybolmasin: hemen envantere geri koy
        Map<Integer, ItemStack> pending = deathKept.remove(e.getPlayer().getUniqueId());
        if (pending != null) restore(e.getPlayer(), pending);
    }

    /** Oraxen/ozel esyalar oluncede dusmez; yeniden dogunca ayni slotlara geri verilir. */
    @EventHandler(priority = org.bukkit.event.EventPriority.HIGH)
    public void onDeath(org.bukkit.event.entity.PlayerDeathEvent e) {
        if (!plugin.getConfig().getBoolean("inventory-separation.keep-shared-on-death", true)) return;
        if (e.getKeepInventory()) return;
        Player p = e.getEntity();
        Map<Integer, ItemStack> kept = new LinkedHashMap<>();
        ItemStack[] c = p.getInventory().getContents();
        for (int i = 0; i < c.length; i++) {
            if (hasSharedKey(c[i])) kept.put(i, c[i].clone());
        }
        if (kept.isEmpty()) return;
        // Dusen esyalar arasindan bu esyalari cikar (her biri bir kez)
        List<ItemStack> keepList = new ArrayList<>(kept.values());
        e.getDrops().removeIf(d -> {
            for (java.util.Iterator<ItemStack> it = keepList.iterator(); it.hasNext(); ) {
                if (it.next().equals(d)) { it.remove(); return true; }
            }
            return false;
        });
        deathKept.put(p.getUniqueId(), kept);
    }

    @EventHandler
    public void onRespawn(org.bukkit.event.player.PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        if (!deathKept.containsKey(p.getUniqueId())) return;
        // Dunya degisimi/envanter takasi bittikten sonra geri ver
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Map<Integer, ItemStack> kept = deathKept.remove(p.getUniqueId());
            if (kept != null && p.isOnline()) restore(p, kept);
        }, 3L);
    }

    private void restore(Player p, Map<Integer, ItemStack> kept) {
        PlayerInventory inv = p.getInventory();
        for (Map.Entry<Integer, ItemStack> en : kept.entrySet()) {
            int slot = en.getKey();
            if (slot >= 0 && slot < inv.getSize() && Items.empty(inv.getItem(slot))) inv.setItem(slot, en.getValue());
            else Items.give(p, en.getValue());
        }
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        if (!enabled()) return;
        Player p = e.getPlayer();
        if (isCrateWorld(e.getFrom())) diffTag(p);
        String from = groupOf(e.getFrom());
        String to = groupOf(p.getWorld());
        if (!from.equals(to)) swap(p, from, to);
        if (isCrateWorld(p.getWorld())) snapshots.put(p.getUniqueId(), count(p.getInventory()));
    }
}
