package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.model.PlayerData;
import com.stowny.model.Profession;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class PlayerDataManager {

    private final STowny plugin;
    private final File file;
    private final Map<UUID, PlayerData> map = new HashMap<>();
    private boolean dirty;

    public PlayerDataManager(STowny plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "players.yml");
        load();
    }

    public PlayerData get(UUID id) {
        PlayerData d = map.get(id);
        if (d == null) {
            d = new PlayerData(id);
            d.balance = plugin.getConfig().getDouble("economy.starting-balance", 1000);
            map.put(id, d);
            dirty = true;
        }
        return d;
    }

    public Map<UUID, PlayerData> all() { return map; }

    public void markDirty() { dirty = true; }

    public void startTask() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> { if (dirty) save(); }, 6000L, 6000L);
    }

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = y.getConfigurationSection("players");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(key);
            if (s == null) continue;
            UUID id;
            try { id = UUID.fromString(key); } catch (IllegalArgumentException e) { continue; }
            PlayerData d = new PlayerData(id);
            d.name = s.getString("name", "");
            d.balance = s.getDouble("balance");
            d.level = Math.max(1, s.getInt("level", 1));
            d.xp = s.getLong("xp");
            d.kills = s.getInt("kills");
            d.deaths = s.getInt("deaths");
            d.lastDaily = s.getLong("last-daily");
            d.claimedRewards.addAll(s.getIntegerList("claimed-rewards"));
            d.questDay = s.getLong("quest-day", -1);
            d.active = Profession.byKey(s.getString("active-prof", ""));
            for (Profession p : Profession.values()) {
                d.prof(p)[0] = Math.max(1, s.getInt("prof." + p.key() + ".level", 1));
                d.prof(p)[1] = s.getInt("prof." + p.key() + ".xp", 0);
                d.earnedToday.put(p, s.getDouble("earned." + p.key(), 0));
                d.rebirth.put(p, Math.max(0, s.getInt("rebirth." + p.key(), 0)));
            }
            for (String q : s.getStringList("quests")) {
                String[] a = q.split(":");
                if (a.length == 3) d.quests.add(new PlayerData.QuestProgress(a[0], Integer.parseInt(a[1]), Boolean.parseBoolean(a[2])));
            }
            map.put(id, d);
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (PlayerData d : map.values()) {
            String p = "players." + d.uuid;
            y.set(p + ".name", d.name);
            y.set(p + ".balance", d.balance);
            y.set(p + ".level", d.level);
            y.set(p + ".xp", d.xp);
            y.set(p + ".kills", d.kills);
            y.set(p + ".deaths", d.deaths);
            y.set(p + ".last-daily", d.lastDaily);
            y.set(p + ".claimed-rewards", new ArrayList<>(d.claimedRewards));
            y.set(p + ".quest-day", d.questDay);
            y.set(p + ".active-prof", d.active == null ? "" : d.active.key());
            for (Profession pr : Profession.values()) {
                y.set(p + ".prof." + pr.key() + ".level", d.prof(pr)[0]);
                y.set(p + ".prof." + pr.key() + ".xp", d.prof(pr)[1]);
                y.set(p + ".earned." + pr.key(), d.earnedToday.getOrDefault(pr, 0.0));
                y.set(p + ".rebirth." + pr.key(), d.rebirth(pr));
            }
            List<String> q = new ArrayList<>();
            for (PlayerData.QuestProgress qp : d.quests) q.add(qp.id + ":" + qp.progress + ":" + qp.done);
            y.set(p + ".quests", q);
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
            dirty = false;
        } catch (IOException e) {
            plugin.getLogger().warning("players.yml kaydedilemedi: " + e.getMessage());
        }
    }
}
