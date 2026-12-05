package com.stowny.listeners;

import com.stowny.STowny;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemDamageEvent;

/**
 * Kirilmaz esyalar: Oraxen/ozel esyalar (inventory-separation.shared-keys) dayaniklilik kaybetmez.
 * Oraxen'in Unbreakable ayari bir esyada islemese bile sunucu tarafinda garanti eder.
 */
public class DurabilityListener implements Listener {

    private final STowny plugin;

    public DurabilityListener(STowny plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(PlayerItemDamageEvent e) {
        var cfg = plugin.getConfig();
        boolean all = cfg.getBoolean("unbreakable.all-items", false);
        boolean shared = cfg.getBoolean("unbreakable.shared-items", true) && plugin.inventories().hasSharedKey(e.getItem());
        if (all || shared) e.setCancelled(true);
    }
}
