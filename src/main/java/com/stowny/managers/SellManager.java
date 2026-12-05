package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.util.Msg;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.io.File;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;

/** sell.yml fiyat listesi. /st sell -> Towny bakiyesi, /sell -> W Coin. */
public class SellManager {

    private final STowny plugin;
    private final File file;
    private final Map<Material, Double> prices = new EnumMap<>(Material.class);

    public SellManager(STowny plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "sell.yml");
        load();
    }

    public void load() {
        prices.clear();
        if (!file.exists()) defaults();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        var sec = y.getConfigurationSection("prices");
        if (sec == null) return;
        for (String k : sec.getKeys(false)) {
            Material m = Material.matchMaterial(k);
            if (m != null) prices.put(m, sec.getDouble(k));
        }
    }

    private void defaults() {
        YamlConfiguration y = new YamlConfiguration();
        y.options().setHeader(java.util.List.of("Satis fiyatlari (adet basina). 0 veya silinirse satilamaz."));
        Object[][] d = {
                {"COBBLESTONE", 0.03}, {"STONE", 0.05}, {"COAL", 0.6}, {"COPPER_INGOT", 0.8}, {"IRON_INGOT", 2.0},
                {"GOLD_INGOT", 3.5}, {"REDSTONE", 0.4}, {"LAPIS_LAZULI", 0.5}, {"DIAMOND", 12.0}, {"EMERALD", 9.0},
                {"NETHERITE_SCRAP", 40.0}, {"QUARTZ", 0.5}, {"WHEAT", 0.4}, {"CARROT", 0.3}, {"POTATO", 0.3},
                {"BEETROOT", 0.3}, {"PUMPKIN", 0.6}, {"MELON_SLICE", 0.1}, {"SUGAR_CANE", 0.2}, {"BREAD", 1.2},
                {"COOKED_BEEF", 1.5}, {"BONE", 0.2}, {"STRING", 0.3}, {"GUNPOWDER", 0.6}, {"ROTTEN_FLESH", 0.05}
        };
        for (Object[] r : d) y.set("prices." + r[0], r[1]);
        for (Material m : Material.values()) {
            if (m.name().endsWith("_LOG") && !m.name().startsWith("LEGACY_") && !m.name().startsWith("STRIPPED_")) y.set("prices." + m.name(), 0.3);
        }
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("sell.yml yazilamadi: " + e.getMessage());
        }
    }

    public double price(Material m) { return prices.getOrDefault(m, 0.0); }

    private boolean sellable(ItemStack it) {
        if (it == null || it.getType().isAir() || price(it.getType()) <= 0) return false;
        // ozel (isimli/lore'lu) esyalar satilmaz
        return !it.hasItemMeta() || (!it.getItemMeta().hasDisplayName() && !it.getItemMeta().hasLore());
    }

    /** @param towny true: Towny bakiyesi, false: W Coin */
    public void sellHand(Player p, int amount, boolean towny) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!sellable(hand)) {
            Msg.send(p, "<red>Bu eşya satılamaz.");
            return;
        }
        int n = amount <= 0 ? hand.getAmount() : Math.min(amount, hand.getAmount());
        double total = price(hand.getType()) * n;
        hand.setAmount(hand.getAmount() - n);
        p.getInventory().setItemInMainHand(hand.getAmount() <= 0 ? null : hand);
        pay(p, total, n, towny);
    }

    public void sellInventory(Player p, boolean towny) {
        PlayerInventory inv = p.getInventory();
        double total = 0;
        int count = 0;
        ItemStack[] c = inv.getStorageContents();
        for (int i = 0; i < c.length; i++) {
            if (!sellable(c[i])) continue;
            total += price(c[i].getType()) * c[i].getAmount();
            count += c[i].getAmount();
            inv.setItem(i, null);
        }
        if (count == 0) {
            Msg.send(p, "<red>Satılabilir eşya bulunamadı.");
            return;
        }
        pay(p, total, count, towny);
    }

    private void pay(Player p, double total, int count, boolean towny) {
        if (towny) {
            plugin.economy().deposit(p, total);
            Msg.send(p, "<green>" + count + " eşya satıldı: <white>+" + plugin.economy().format(total));
            plugin.quests().progress(p.getUniqueId(), QuestManager.Type.SELL_ITEMS, count);
        } else {
            double t = total * plugin.getConfig().getDouble("sell.wcoin-multiplier", 1.0);
            plugin.economy().wcoinDeposit(p, t);
            Msg.send(p, "<green>" + count + " eşya satıldı: <white>+" + plugin.economy().formatWcoin(t));
        }
    }
}
