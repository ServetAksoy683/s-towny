package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.model.Town;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * PvP sirasinda (combat tag) ve savas suresince kasabaya/bolgeye isinlanmayi engeller.
 * Sadece bellekte calisir, hicbir kayit/veri dosyasina dokunmaz.
 */
public class CombatManager implements Listener {

    private final STowny plugin;
    private final Map<UUID, Long> tagged = new HashMap<>();

    public CombatManager(STowny plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        Player attacker = null;
        if (e.getDamager() instanceof Player pl) attacker = pl;
        else if (e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Player pl2) attacker = pl2;
        if (attacker == null || attacker.getUniqueId().equals(victim.getUniqueId())) return;

        int secs = plugin.getConfig().getInt("combat.tag-seconds", 15);
        if (secs <= 0) return;
        long until = System.currentTimeMillis() + secs * 1000L;
        tagged.put(victim.getUniqueId(), until);
        tagged.put(attacker.getUniqueId(), until);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        tagged.remove(e.getEntity().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        tagged.remove(e.getPlayer().getUniqueId());
    }

    /** PvP etiketinden kalan saniye (0 = etiket yok). */
    public long combatLeft(Player p) {
        Long until = tagged.get(p.getUniqueId());
        if (until == null) return 0;
        long left = (until - System.currentTimeMillis() + 999) / 1000;
        if (left <= 0) {
            tagged.remove(p.getUniqueId());
            return 0;
        }
        return left;
    }

    /** null = isinlanabilir; degilse oyuncuya gosterilecek mesaj. */
    public String teleportBlock(Player p) {
        if (p.isOp() || p.hasPermission("stowny.admin")) return null;
        long left = combatLeft(p);
        if (left > 0) return "<red>PvP sırasında ışınlanamazsın! <gray>(" + left + " sn)";
        if (plugin.getConfig().getBoolean("combat.block-teleport-in-war", true)) {
            Town t = plugin.data().getTownOfPlayer(p.getUniqueId());
            if (t != null && plugin.wars().activeWarOf(t.name) != null) {
                return "<red>Savaş bitene kadar ışınlanamazsın!";
            }
        }
        return null;
    }
}
