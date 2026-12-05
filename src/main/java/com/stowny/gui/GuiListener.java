package com.stowny.gui;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

public class GuiListener implements Listener {

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof GuiHolder g)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != null && e.getClickedInventory().equals(e.getView().getTopInventory())
                && e.getWhoClicked() instanceof Player p) {
            g.onClick(p, e.getSlot(), e.getClick());
        } else if (e.getClickedInventory() != null && e.getWhoClicked() instanceof Player p
                && e.getCurrentItem() != null && !e.getCurrentItem().getType().isAir()) {
            g.onBottomClick(p, e.getCurrentItem(), e.getClick());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof GuiHolder) e.setCancelled(true);
    }
}
