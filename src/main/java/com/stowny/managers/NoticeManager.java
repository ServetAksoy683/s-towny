package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Bildirim kutusu: oyuncu cevrimiciyse mesaj aninda gider, degilse siraya alinir ve girince gosterilir.
 * Kayit: notices.yml (yeniden baslatmaya dayanikli).
 */
public class NoticeManager implements Listener {

    private static final int MAX_PER_PLAYER = 50;

    private final STowny plugin;
    private final File file;
    private final Map<UUID, List<String>> queue = new HashMap<>();

    public NoticeManager(STowny plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "notices.yml");
        load();
    }

    /** @param mini MiniMessage metni */
    public void send(UUID id, String mini) {
        if (id == null) return;
        Player p = Bukkit.getPlayer(id);
        if (p != null && p.isOnline()) {
            Msg.send(p, mini);
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
            return;
        }
        List<String> l = queue.computeIfAbsent(id, k -> new ArrayList<>());
        l.add(mini);
        while (l.size() > MAX_PER_PLAYER) l.remove(0);
        save();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> flush(p), 40L);
    }

    private void flush(Player p) {
        if (!p.isOnline()) return;
        List<String> l = queue.remove(p.getUniqueId());
        if (l == null || l.isEmpty()) return;
        save();
        Msg.send(p, "<gold>📬 Sen yokken <white>" + l.size() + "<gold> bildirim geldi:");
        for (String m : l) Msg.send(p, m);
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1f);
    }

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
            plugin.getLogger().warning("notices.yml kaydedilemedi: " + ex.getMessage());
        }
    }
}
