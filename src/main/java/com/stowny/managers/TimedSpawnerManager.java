package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.util.Msg;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Sureli spawner: esya uzerinde "sure (dakika)" tasir. Yerlestirildigi anda sayac baslar (gercek zaman),
 * sure bitince blok kaldirilir. Kayit: timed-spawners.yml (yeniden baslatmaya dayanikli).
 */
public class TimedSpawnerManager implements Listener {

    private record Entry(String world, int x, int y, int z, long expires, UUID owner) { }

    private final STowny plugin;
    private final File file;
    private final NamespacedKey key;
    private static final NamespacedKey TYPE_KEY = NamespacedKey.fromString("stowny:spawner_type");
    private final Map<String, Entry> map = new HashMap<>();
    private final Set<String> warned = new HashSet<>();
    private final Set<String> expiring = new HashSet<>();

    public TimedSpawnerManager(STowny plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "timed-spawners.yml");
        this.key = new NamespacedKey(plugin, "timed_minutes");
        load();
    }

    public void startTask() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 100L, 100L);
    }

    // ----------------------------- esya -----------------------------

    public int maxMinutes() {
        return Math.max(1, plugin.getConfig().getInt("timed-spawner.max-minutes", 10080));
    }

    public ItemStack item(EntityType t, int minutes) {
        minutes = Math.max(1, Math.min(maxMinutes(), minutes));
        ItemStack it = new ItemStack(Material.SPAWNER, 1);
        BlockStateMeta meta = (BlockStateMeta) it.getItemMeta();
        CreatureSpawner cs = (CreatureSpawner) meta.getBlockState();
        cs.setSpawnedType(t);
        meta.setBlockState(cs);
        meta.displayName(Msg.mm("<!italic><#ffc857>" + DeliveryManager.prettyEntity(t) + " Spawner <gray>(<white>" + fmt(minutes) + "<gray>)"));
        List<Component> lore = new ArrayList<>();
        lore.add(Msg.mm("<!italic><gray>Süreli spawner"));
        lore.add(Msg.mm("<!italic><gray>Süre: <white>" + fmt(minutes)));
        lore.add(Msg.mm("<!italic><yellow>Yerleştirdiğin an süre başlar,"));
        lore.add(Msg.mm("<!italic><yellow>süre bitince kaybolur."));
        meta.lore(lore);
        meta.getPersistentDataContainer().set(key, PersistentDataType.INTEGER, minutes);
        meta.getPersistentDataContainer().set(TYPE_KEY, PersistentDataType.STRING, t.name());
        it.setItemMeta(meta);
        return it;
    }

    /** Normal (suresiz) spawner esyasina da tur etiketi koyar; yerlestirilince tur acikca ayarlanir. */
    public static void stampType(ItemMeta meta, EntityType t) {
        meta.getPersistentDataContainer().set(TYPE_KEY, PersistentDataType.STRING, t.name());
    }

    public static String fmt(long minutes) {
        long h = minutes / 60, m = minutes % 60;
        if (h > 0 && m > 0) return h + " sa " + m + " dk";
        if (h > 0) return h + " sa";
        return m + " dk";
    }

    private static String k(String w, int x, int y, int z) {
        return w + ":" + x + ":" + y + ":" + z;
    }

    // ----------------------------- olaylar -----------------------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        ItemStack it = e.getItemInHand();
        if (it == null || it.getType() != Material.SPAWNER || !it.hasItemMeta()) return;
        var pdc = it.getItemMeta().getPersistentDataContainer();
        Block b = e.getBlockPlaced();

        // Yaratik turunu yerlestirilen blokta acikca ayarla (esya verisi kaybolsa bile calissin)
        String typeName = pdc.get(TYPE_KEY, PersistentDataType.STRING);
        if (typeName != null) {
            try {
                EntityType t = EntityType.valueOf(typeName);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (b.getType() != Material.SPAWNER) return;
                    if (b.getState() instanceof CreatureSpawner cs) {
                        cs.setSpawnedType(t);
                        cs.update(true, false);
                    }
                });
            } catch (IllegalArgumentException ignored) { }
        }

        Integer minutes = pdc.get(key, PersistentDataType.INTEGER);
        if (minutes == null || minutes <= 0) return;
        long expires = System.currentTimeMillis() + minutes * 60_000L;
        String id = k(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
        map.put(id, new Entry(b.getWorld().getName(), b.getX(), b.getY(), b.getZ(), expires, e.getPlayer().getUniqueId()));
        warned.remove(id);
        save();
        Msg.send(e.getPlayer(), "<green>Spawner yerleştirildi. <gray>Süre: <white>" + fmt(minutes) + "<gray> sonra kaybolacak.");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (b.getType() != Material.SPAWNER) return;
        String id = k(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
        if (map.remove(id) != null) {
            warned.remove(id);
            e.setDropItems(false); // sureli spawner kirilinca esya olarak dusmez (sure kopyalanamasin)
            save();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        forget(e.blockList());
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        forget(e.blockList());
    }

    private void forget(List<Block> blocks) {
        boolean changed = false;
        for (Block b : blocks) {
            if (b.getType() != Material.SPAWNER) continue;
            if (map.remove(k(b.getWorld().getName(), b.getX(), b.getY(), b.getZ())) != null) changed = true;
        }
        if (changed) save();
    }

    // ----------------------------- sure takibi -----------------------------

    private void tick() {
        if (map.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Entry> en : new ArrayList<>(map.entrySet())) {
            Entry e = en.getValue();
            long left = e.expires() - now;
            if (left <= 0) {
                expire(en.getKey(), e);
            } else if (left <= 60_000L && warned.add(en.getKey())) {
                Player p = e.owner() == null ? null : Bukkit.getPlayer(e.owner());
                if (p != null) Msg.send(p, "<gold>⚠ Süreli spawner'ının süresi <white>1 dakika<gold> içinde bitecek!");
            }
        }
    }

    private void expire(String id, Entry e) {
        World w = Bukkit.getWorld(e.world());
        if (w == null) return; // dunya yuklu degil, sonra tekrar denenir
        if (!expiring.add(id)) return;
        w.getChunkAtAsync(e.x() >> 4, e.z() >> 4).thenAccept(c -> Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                Block b = w.getBlockAt(e.x(), e.y(), e.z());
                if (b.getType() == Material.SPAWNER) {
                    Location loc = b.getLocation().add(0.5, 0.5, 0.5);
                    b.setType(Material.AIR);
                    w.spawnParticle(Particle.SMOKE, loc, 30, 0.3, 0.3, 0.3, 0.02);
                    w.playSound(loc, Sound.BLOCK_FIRE_EXTINGUISH, 1f, 1f);
                }
                map.remove(id);
                warned.remove(id);
                save();
                Player p = e.owner() == null ? null : Bukkit.getPlayer(e.owner());
                if (p != null) Msg.send(p, "<red>Süreli spawner'ının süresi doldu ve kayboldu.");
            } finally {
                expiring.remove(id);
            }
        }));
    }

    // ----------------------------- kayit -----------------------------

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection s = y.getConfigurationSection("spawners");
        if (s == null) return;
        for (String id : s.getKeys(false)) {
            ConfigurationSection c = s.getConfigurationSection(id);
            if (c == null) continue;
            String o = c.getString("owner");
            UUID owner = null;
            try { if (o != null) owner = UUID.fromString(o); } catch (IllegalArgumentException ignored) { }
            String world = c.getString("world", "");
            int x = c.getInt("x"), yy = c.getInt("y"), z = c.getInt("z");
            map.put(k(world, x, yy, z), new Entry(world, x, yy, z, c.getLong("expires"), owner));
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<String, Entry> en : map.entrySet()) {
            Entry e = en.getValue();
            String p = "spawners." + en.getKey().replace('.', '_');
            y.set(p + ".world", e.world());
            y.set(p + ".x", e.x());
            y.set(p + ".y", e.y());
            y.set(p + ".z", e.z());
            y.set(p + ".expires", e.expires());
            if (e.owner() != null) y.set(p + ".owner", e.owner().toString());
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("timed-spawners.yml kaydedilemedi: " + ex.getMessage());
        }
    }
}
