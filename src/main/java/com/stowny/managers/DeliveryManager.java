package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.util.Items;
import com.stowny.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Magaza teslimati: urunler oyuncu TOWNY DUNYASINDAYKEN teslim edilir.
 * Oyuncu baska dunyadaysa ya da cevrimdisiysa teslimat siraya alinir (deliveries.yml, yeniden baslatmaya dayanikli)
 * ve oyuncu Towny dunyasina girince envanterine verilir.
 *
 * Konsol komutlari:
 *   stowny teslim &lt;oyuncu&gt; &lt;MATERIAL&gt; [adet] [carpan]
 *   stowny teslimkomut &lt;oyuncu&gt; &lt;komut...&gt;   (%player% yerine oyuncu adi gelir)
 */
public class DeliveryManager implements Listener {

    private static final int MAX_TOTAL = 3200;

    private final STowny plugin;
    private final File file;
    private final Map<UUID, List<String>> queue = new HashMap<>();

    public DeliveryManager(STowny plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "deliveries.yml");
        load();
    }

    /** Bekleyen teslimatlari her 5 saniyede kontrol eder (olaylar kacarsa diye yedek). */
    public void startTask() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (queue.isEmpty()) return;
            for (Player p : Bukkit.getOnlinePlayers()) flush(p);
        }, 100L, 100L);
    }

    public boolean inTowny(Player p) {
        String w = plugin.getConfig().getString("delivery.world", plugin.getConfig().getString("regions.world", "Towny"));
        return p.getWorld().getName().equalsIgnoreCase(w);
    }

    // ----------------------------- teslimat -----------------------------

    /** @return true: hemen teslim edildi, false: Towny'ye girince teslim edilmek uzere siraya alindi. */
    public boolean submit(OfflinePlayer target, String entry) {
        Player p = target.getPlayer();
        if (p != null && p.isOnline() && inTowny(p)) {
            run(p, entry);
            return true;
        }
        queue.computeIfAbsent(target.getUniqueId(), k -> new ArrayList<>()).add(entry);
        save();
        if (p != null && p.isOnline()) {
            Msg.send(p, "<gold>🎁 Mağaza ürünün hazır! <gray>Towny dünyasına girince envanterine teslim edilecek.");
        }
        return false;
    }

    public static String itemEntry(Material m, int amount) {
        return "item|" + m.name() + "|" + amount;
    }

    public static String spawnerEntry(EntityType t, int amount) {
        return "spawner|" + t.name() + "|" + amount;
    }

    /** "zombie", "ZOMBIE", "zombie_spawn_egg" veya "zombie_spawner" -> EntityType (yoksa null). */
    public static EntityType parseEntity(String s) {
        String n = s.trim().toUpperCase(Locale.ROOT);
        if (n.endsWith("_SPAWN_EGG")) n = n.substring(0, n.length() - 10);
        else if (n.endsWith("_SPAWNER")) n = n.substring(0, n.length() - 8);
        try {
            EntityType t = EntityType.valueOf(n);
            return t.isSpawnable() && t.isAlive() ? t : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public static ItemStack spawner(EntityType t, int amount) {
        ItemStack it = new ItemStack(Material.SPAWNER, amount);
        BlockStateMeta meta = (BlockStateMeta) it.getItemMeta();
        CreatureSpawner cs = (CreatureSpawner) meta.getBlockState();
        cs.setSpawnedType(t);
        meta.setBlockState(cs);
        TimedSpawnerManager.stampType(meta, t);
        meta.displayName(Msg.mm("<!italic><#ffc857>" + pretty(t) + " Spawner"));
        it.setItemMeta(meta);
        return it;
    }

    public static String timedEntry(EntityType t, int minutes) {
        return "tspawner|" + t.name() + "|" + minutes;
    }

    public static String prettyEntity(EntityType t) { return pretty(t); }

    private static String pretty(EntityType t) {
        StringBuilder sb = new StringBuilder();
        for (String w : t.name().toLowerCase(Locale.ROOT).split("_")) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    public static String commandEntry(String command) {
        return "cmd|" + (command.startsWith("/") ? command.substring(1) : command);
    }

    public int pending(UUID id) {
        List<String> l = queue.get(id);
        return l == null ? 0 : l.size();
    }

    private void flush(Player p) {
        if (!p.isOnline() || !inTowny(p)) return;
        List<String> list = queue.remove(p.getUniqueId());
        if (list == null || list.isEmpty()) return;
        save();
        Msg.send(p, "<gold>🎁 Mağaza ürünlerin teslim ediliyor...");
        for (String e : list) run(p, e);
    }

    private void run(Player p, String entry) {
        int i = entry.indexOf('|');
        if (i < 0) return;
        String type = entry.substring(0, i), body = entry.substring(i + 1);
        try {
            if (type.equals("item")) {
                String[] parts = body.split("\\|");
                Material m = Material.matchMaterial(parts[0]);
                int total = Integer.parseInt(parts[1]);
                if (m == null || !m.isItem() || total <= 0) return;
                int max = Math.max(1, m.getMaxStackSize());
                int left = total;
                while (left > 0) {
                    int n = Math.min(max, left);
                    Items.give(p, new ItemStack(m, n));
                    left -= n;
                }
                Msg.send(p, "<green>+ <white>" + total + "x " + pretty(m) + "<green> teslim edildi.");
            } else if (type.equals("spawner")) {
                String[] parts = body.split("\\|");
                EntityType et = parseEntity(parts[0]);
                int total = Integer.parseInt(parts[1]);
                if (et == null || total <= 0) return;
                int left = total;
                while (left > 0) {
                    int n = Math.min(64, left);
                    Items.give(p, spawner(et, n));
                    left -= n;
                }
                Msg.send(p, "<green>+ <white>" + total + "x " + pretty(et) + " Spawner<green> teslim edildi.");
            } else if (type.equals("tspawner")) {
                String[] parts = body.split("\\|");
                EntityType et = parseEntity(parts[0]);
                int minutes = Integer.parseInt(parts[1]);
                if (et == null || minutes <= 0) return;
                Items.give(p, plugin.timedSpawners().item(et, minutes));
                Msg.send(p, "<green>+ <white>" + pretty(et) + " Spawner <gray>(" + TimedSpawnerManager.fmt(minutes)
                        + ")<green> teslim edildi.");
            } else if (type.equals("cmd")) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), body.replace("%player%", p.getName()));
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("Teslimat hatasi (" + p.getName() + "): " + entry + " -> " + ex.getMessage());
        }
    }

    private static String pretty(Material m) {
        StringBuilder sb = new StringBuilder();
        for (String w : m.name().toLowerCase(Locale.ROOT).split("_")) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    public static int clampTotal(long total) {
        return (int) Math.max(1, Math.min(MAX_TOTAL, total));
    }

    // ----------------------------- olaylar -----------------------------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> flush(p), 60L);
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        // Envanter takasi bittikten sonra ver
        Bukkit.getScheduler().runTaskLater(plugin, () -> flush(p), 40L);
    }

    // ----------------------------- kayit -----------------------------

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection s = y.getConfigurationSection("queue");
        if (s == null) return;
        for (String key : s.getKeys(false)) {
            try {
                queue.put(UUID.fromString(key), new ArrayList<>(s.getStringList(key)));
            } catch (IllegalArgumentException ignored) { }
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, List<String>> en : queue.entrySet()) {
            if (!en.getValue().isEmpty()) y.set("queue." + en.getKey(), en.getValue());
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("deliveries.yml kaydedilemedi: " + ex.getMessage());
        }
    }
}
