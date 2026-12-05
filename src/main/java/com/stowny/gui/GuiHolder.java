package com.stowny.gui;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.Material;
import com.stowny.util.Items;

/** Tum S-Towny menuleri icin taban (Bedrock/Geyser'da da sorunsuz calisan sandik arayuzu). */
public abstract class GuiHolder implements InventoryHolder {

    protected final Inventory inv;

    protected GuiHolder(int rows, Component title) {
        this.inv = Bukkit.createInventory(this, rows * 9, title);
    }

    public abstract void onClick(Player p, int slot, ClickType click);

    /** Oyuncunun KENDI envanterindeki bir esyaya tiklandiginda (varsayilan: yok). */
    public void onBottomClick(Player p, ItemStack item, ClickType click) { }

    public void open(Player p) {
        p.openInventory(inv);
    }

    @Override
    public Inventory getInventory() {
        return inv;
    }

    protected void fill(Material pane) {
        ItemStack f = Items.make(pane, " ");
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, f);
    }
}
