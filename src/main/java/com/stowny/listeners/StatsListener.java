package com.stowny.listeners;

import com.stowny.STowny;
import com.stowny.managers.QuestManager;
import com.stowny.model.PlayerData;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;

/** Towny'ye ozel olum/oldurme sayaclari ve oyuncu oldurme/yaratik gorevleri. */
public class StatsListener implements Listener {

    private final STowny plugin;

    public StatsListener(STowny plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        plugin.players().get(e.getPlayer().getUniqueId()).name = e.getPlayer().getName();
        plugin.players().markDirty();
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        if (!plugin.worlds().isAllowed(victim.getWorld())) return;
        plugin.players().get(victim.getUniqueId()).deaths++;
        Player killer = victim.getKiller();
        if (killer != null && !killer.getUniqueId().equals(victim.getUniqueId())) {
            PlayerData kd = plugin.players().get(killer.getUniqueId());
            kd.kills++;
            plugin.levels().addXp(killer.getUniqueId(), plugin.getConfig().getLong("levels.kill-xp", 40));
            plugin.quests().progress(killer.getUniqueId(), QuestManager.Type.KILL_PLAYERS, 1);
        }
        plugin.players().markDirty();
    }

    @EventHandler
    public void onMobDeath(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        if (dead instanceof Player) return;
        Player killer = dead.getKiller();
        if (killer == null || !plugin.worlds().isAllowed(killer.getWorld())) return;
        plugin.quests().progress(killer.getUniqueId(), QuestManager.Type.KILL_MOBS, 1);
    }
}
