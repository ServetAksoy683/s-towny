package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.util.Items;
import com.stowny.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Sanal komut magazasi (market.yml): esya verir veya konsol komutu calistirir. */
public class MarketManager {

    public static class Entry {
        public String id;
        public String name;
        public Material icon = Material.PAPER;
        public double price;
        public final List<String> lore = new ArrayList<>();
        public final List<String> commands = new ArrayList<>();
        public final List<String> items = new ArrayList<>();
    }

    private final STowny plugin;
    private final File file;
    private final Map<String, Entry> entries = new LinkedHashMap<>();

    public MarketManager(STowny plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "market.yml");
        load();
    }

    public Map<String, Entry> entries() { return entries; }

    public void load() {
        entries.clear();
        if (!file.exists()) {
            Entry e = new Entry();
            e.id = "ornek";
            e.name = "<yellow>Örnek Ürün";
            e.icon = Material.GOLDEN_APPLE;
            e.price = 100;
            e.lore.add("<gray>Örnek: 1 altın elma verir.");
            e.commands.add("give %player% golden_apple 1");
            entries.put(e.id, e);
            save();
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = y.getConfigurationSection("market");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(id);
            if (s == null) continue;
            Entry e = new Entry();
            e.id = id;
            e.name = s.getString("name", id);
            Material m = Material.matchMaterial(s.getString("icon", "PAPER"));
            e.icon = m == null ? Material.PAPER : m;
            e.price = s.getDouble("price");
            e.lore.addAll(s.getStringList("lore"));
            e.commands.addAll(s.getStringList("commands"));
            e.items.addAll(s.getStringList("items"));
            entries.put(id, e);
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Entry e : entries.values()) {
            String p = "market." + e.id;
            y.set(p + ".name", e.name);
            y.set(p + ".icon", e.icon.name());
            y.set(p + ".price", e.price);
            y.set(p + ".lore", e.lore);
            y.set(p + ".commands", e.commands);
            y.set(p + ".items", e.items);
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("market.yml kaydedilemedi: " + ex.getMessage());
        }
    }

    public void buy(Player p, Entry e) {
        if (!plugin.economy().has(p, e.price)) {
            Msg.send(p, "<red>Yetersiz bakiye. Gerekli: " + plugin.economy().format(e.price));
            return;
        }
        plugin.economy().withdraw(p, e.price);
        for (String b : e.items) {
            try { Items.give(p, Items.decode(b)); } catch (Exception ignored) { }
        }
        for (String c : e.commands) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c.replace("%player%", p.getName()));
        }
        Msg.send(p, "<green>Satın alındı: " + e.name + " <gray>(-" + plugin.economy().format(e.price) + ")");
    }

    public ItemStack icon(Entry e) {
        List<String> lore = new ArrayList<>(e.lore);
        lore.add("");
        lore.add("<gray>Fiyat: <gold>" + plugin.economy().format(e.price));
        lore.add("<yellow>Satın almak için tıkla");
        return Items.make(e.icon, 1, e.name, lore);
    }
}
