package com.stowny.util;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

public final class Items {

    private Items() {}

    public static ItemStack make(Material mat, String name, String... lore) {
        return make(mat, 1, name, List.of(lore));
    }

    public static ItemStack make(Material mat, int amount, String name, List<String> lore) {
        ItemStack it = new ItemStack(mat, Math.max(1, Math.min(64, amount)));
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.displayName(Msg.item(name));
            List<Component> l = new ArrayList<>();
            for (String s : lore) l.add(Msg.item(s));
            meta.lore(l);
            meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ATTRIBUTES, org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS,
                    org.bukkit.inventory.ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            it.setItemMeta(meta);
        }
        return it;
    }

    public static ItemStack make(Material mat, String name, List<String> lore) {
        return make(mat, 1, name, lore);
    }

    public static ItemStack make(Material mat, int amount, String name, String... lore) {
        return make(mat, amount, name, List.of(lore));
    }

    public static ItemStack glow(ItemStack it) {
        ItemMeta m = it.getItemMeta();
        if (m != null) {
            m.setEnchantmentGlintOverride(true);
            it.setItemMeta(m);
        }
        return it;
    }

    public static String encode(ItemStack item) {
        return Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    public static ItemStack decode(String b64) {
        return ItemStack.deserializeBytes(Base64.getDecoder().decode(b64));
    }

    public static boolean empty(ItemStack i) {
        return i == null || i.getType().isAir() || i.getAmount() <= 0;
    }

    /** Esyayi envantere ekler, sigmayani oyuncunun ayagina birakir. */
    public static void give(Player p, ItemStack item) {
        Map<Integer, ItemStack> left = p.getInventory().addItem(item);
        for (ItemStack rest : left.values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), rest);
        }
    }
}
