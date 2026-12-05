package com.stowny.listeners;

import com.stowny.STowny;
import com.stowny.model.ChunkPos;
import com.stowny.model.Town;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;

import java.util.List;

public class ProtectionListener implements Listener {

    private final STowny plugin;

    public ProtectionListener(STowny plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        Town town = ownerTown(event.getBlock().getLocation());
        Player p = event.getPlayer();
        if (town != null && !bypass(p) && !town.canBreak(p.getUniqueId())) {
            if (plugin.wars().isEnemyAttack(p, town) && plugin.shops().shopAt(event.getBlock()) == null) {
                plugin.wars().record(town, event.getBlock().getState());
                return; // savas: dusman arazisinde kirabilir (bitince geri gelir)
            }
            event.setCancelled(true);
            p.sendMessage(plugin.lang().get("protection-denied", "%town%", town.name));
        }
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent event) {
        Town town = ownerTown(event.getBlock().getLocation());
        Player p = event.getPlayer();
        if (town != null && !bypass(p) && !town.canPlace(p.getUniqueId())) {
            if (plugin.wars().isEnemyAttack(p, town)) {
                plugin.wars().record(town, event.getBlockReplacedState());
                return;
            }
            event.setCancelled(true);
            p.sendMessage(plugin.lang().get("protection-denied", "%town%", town.name));
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) {
            return;
        }
        if (!(event.getClickedBlock().getState() instanceof Container)) {
            return;
        }
        if (plugin.shops().shopAt(event.getClickedBlock()) != null) {
            return; // magaza sandigini ShopManager yonetir
        }
        Town town = ownerTown(event.getClickedBlock().getLocation());
        if (town != null && !bypass(event.getPlayer()) && !town.canBreak(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(plugin.lang().get("protection-denied", "%town%", town.name));
        }
    }

    @EventHandler
    public void onPvp(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim) || !(event.getDamager() instanceof Player attacker)) {
            return;
        }
        Town town = ownerTown(victim.getLocation());
        if (town != null && !town.pvpEnabled && !plugin.wars().areEnemies(attacker, victim)) {
            event.setCancelled(true);
        }
    }

    /** Claimli alanda patlama bloklari kirmaz; sadece aktif savastaki kasabada kirar (kayit altina alinir). */
    @EventHandler
    public void onEntityExplode(EntityExplodeEvent event) {
        filter(event.blockList());
    }

    @EventHandler
    public void onBlockExplode(BlockExplodeEvent event) {
        filter(event.blockList());
    }

    private void filter(List<Block> blocks) {
        blocks.removeIf(b -> {
            Town t = ownerTown(b.getLocation());
            if (t == null) return false;
            if (plugin.wars().activeWarOf(t.name) != null) {
                plugin.wars().record(t, b.getState());
                return false;
            }
            return true;
        });
    }

    private boolean bypass(Player player) {
        return !plugin.getConfig().getBoolean("protection.enabled", true)
                || player.isOp()
                || player.hasPermission("stowny.admin");
    }

    private Town ownerTown(Location location) {
        ChunkPos pos = new ChunkPos(location.getWorld().getName(), location.getBlockX() >> 4, location.getBlockZ() >> 4);
        String ownerTownName = plugin.data().getClaimOwner(pos);
        return ownerTownName == null ? null : plugin.data().getTown(ownerTownName);
    }
}
