package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.model.PlayerData;
import com.stowny.util.Items;
import com.stowny.util.Msg;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;

/** Genel seviye (1-200) + duzenlenebilir seviye odulleri (levels.yml). */
public class LevelManager {

    public static final int MAX = 200;

    public static class Reward {
        public double money;
        public String description = "";
        public final List<String> commands = new ArrayList<>();
        public final List<String> items = new ArrayList<>();
    }

    private final STowny plugin;
    private final File file;
    private final TreeMap<Integer, Reward> rewards = new TreeMap<>();

    public LevelManager(STowny plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "levels.yml");
        load();
    }

    public TreeMap<Integer, Reward> rewards() { return rewards; }

    private final java.util.Set<UUID> fake = new java.util.HashSet<>();

    /** Towny dunyasinda oyuncunun XP cubugunda (kalp/yemek ustu) S-Towny seviyesini gosterir (sadece istemci). */
    public void startTask() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (plugin.worlds().isAllowed(p.getWorld())) {
                    PlayerData d = plugin.players().get(p.getUniqueId());
                    float prog = d.level >= MAX ? 0.999f : (float) Math.min(0.999, d.xp / (double) xpFor(d.level));
                    if (plugin.getConfig().getBoolean("levels.override-xp-bar", false)) {
                        p.sendExperienceChange(prog, d.level);
                        fake.add(p.getUniqueId());
                    } else if (fake.remove(p.getUniqueId())) {
                        p.sendExperienceChange(p.getExp(), p.getLevel());
                    }
                    // XP barinin ustunde (hotbar ustu) "Seviye" yazisi - hem Java hem Bedrock
                    if (plugin.getConfig().getBoolean("levels.actionbar", true) && !com.stowny.util.Bedrock.isBusy(p)) {
                        String fmt = plugin.getConfig().getString("levels.actionbar-format",
                                "<gold><bold>⭐ Seviye <white>%level%</bold> <dark_gray>• <aqua>%xp%<gray>/<aqua>%need% <gray>XP");
                        String need = d.level >= MAX ? "MAX" : String.valueOf(xpFor(d.level));
                        p.sendActionBar(Msg.mm(fmt.replace("%level%", String.valueOf(d.level))
                                .replace("%xp%", String.valueOf(d.xp)).replace("%need%", need)));
                    }
                } else if (fake.remove(p.getUniqueId())) {
                    p.sendExperienceChange(p.getExp(), p.getLevel());
                }
            }
        }, 20L, 20L);
    }

    public long xpFor(int level) {
        double base = plugin.getConfig().getDouble("levels.xp-base", 60);
        double lin = plugin.getConfig().getDouble("levels.xp-linear", 12);
        double quad = plugin.getConfig().getDouble("levels.xp-quad", 0.22);
        return Math.max(10, (long) (base + lin * level + quad * level * level));
    }

    public void addXp(UUID id, long amount) {
        if (amount <= 0) return;
        PlayerData d = plugin.players().get(id);
        if (d.level >= MAX) return;
        d.xp += amount;
        Player online = Bukkit.getPlayer(id);
        while (d.level < MAX && d.xp >= xpFor(d.level)) {
            d.xp -= xpFor(d.level);
            d.level++;
            if (online != null) {
                online.showTitle(Title.title(Msg.mm("<gold><bold>SEVİYE ATLADIN!"), Msg.mm("<yellow>Yeni seviye: <white>" + d.level)));
                online.sendMessage(Msg.mm("<gold>★ <yellow>Seviye <white>" + d.level + "<yellow> oldun!"
                        + (rewards.containsKey(d.level) ? " <gray>(/st seviye ile ödülünü al)" : "")));
                online.playSound(online.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
            }
        }
        if (d.level >= MAX) d.xp = 0;
        plugin.players().markDirty();
    }

    public boolean claim(Player p, int level) {
        PlayerData d = plugin.players().get(p.getUniqueId());
        Reward r = rewards.get(level);
        if (r == null || d.level < level || d.claimedRewards.contains(level)) return false;
        d.claimedRewards.add(level);
        String paid = "";
        if (r.money > 0) {
            String cur = plugin.getConfig().getString("levels.reward-currency", "towny").toLowerCase();
            boolean wc = (cur.equals("wcoin") || cur.equals("both")) && plugin.economy().wcoinAvailable();
            boolean tw = cur.equals("towny") || cur.equals("both") || !wc;
            if (tw) {
                plugin.economy().deposit(p, r.money);
                paid += " <gray>+<gold>" + plugin.economy().format(r.money);
            }
            if (wc) {
                plugin.economy().wcoinDeposit(p, r.money);
                paid += " <gray>+<aqua>" + plugin.economy().formatWcoin(r.money);
            }
        }
        for (String b : r.items) {
            try { Items.give(p, Items.decode(b)); } catch (Exception ignored) { }
        }
        for (String c : r.commands) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c.replace("%player%", p.getName()));
        }
        plugin.players().markDirty();
        p.sendMessage(Msg.mm("<green>✔ Seviye <white>" + level + "<green> ödülü alındı!" + paid));
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
        return true;
    }

    // ------------------------- levels.yml -------------------------
    public void load() {
        rewards.clear();
        if (!file.exists()) generateDefaults();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = y.getConfigurationSection("rewards");
        if (sec == null) return;
        for (String k : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(k);
            if (s == null) continue;
            try {
                Reward r = new Reward();
                r.money = s.getDouble("money");
                r.description = s.getString("description", "");
                r.commands.addAll(s.getStringList("commands"));
                r.items.addAll(s.getStringList("items"));
                rewards.put(Integer.parseInt(k), r);
            } catch (NumberFormatException ignored) { }
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.options().setHeader(List.of(
                "Seviye odulleri. Oyun ici duzenleme: /st odul para|esya|komut|sil <seviye> ...",
                "commands: konsol komutu, %player% oyuncu adi. items: base64 (komutla eklenir)."));
        for (var e : rewards.entrySet()) {
            String p = "rewards." + e.getKey();
            y.set(p + ".money", e.getValue().money);
            y.set(p + ".description", e.getValue().description);
            y.set(p + ".commands", e.getValue().commands);
            y.set(p + ".items", e.getValue().items);
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("levels.yml kaydedilemedi: " + ex.getMessage());
        }
    }

    private void generateDefaults() {
        for (int l = 5; l <= MAX; l += 5) {
            Reward r = new Reward();
            r.money = Math.round(40 + l * 6);
            r.description = "Seviye " + l + " ödülü";
            if (l % 10 == 0) r.items.add(Items.encode(new ItemStack(Material.COOKED_BEEF, 16)));
            switch (l) {
                case 25 -> r.items.add(Items.encode(new ItemStack(Material.IRON_INGOT, 16)));
                case 50 -> r.items.add(Items.encode(new ItemStack(Material.GOLD_INGOT, 16)));
                case 75 -> r.items.add(Items.encode(new ItemStack(Material.EMERALD, 8)));
                case 100 -> r.items.add(Items.encode(new ItemStack(Material.DIAMOND, 8)));
                case 125 -> r.items.add(Items.encode(new ItemStack(Material.EXPERIENCE_BOTTLE, 32)));
                case 150 -> r.items.add(Items.encode(new ItemStack(Material.DIAMOND, 16)));
                case 175 -> r.items.add(Items.encode(new ItemStack(Material.NETHERITE_SCRAP, 4)));
                case 200 -> {
                    r.items.add(Items.encode(new ItemStack(Material.NETHERITE_INGOT, 1)));
                    r.money += 2000;
                }
                default -> { }
            }
            rewards.put(l, r);
        }
        save();
    }
}
