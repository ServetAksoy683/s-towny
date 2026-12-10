package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.model.ChunkPos;
import com.stowny.model.Town;
import com.stowny.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Bir kasabanin topraklarina yabanci girerse ya da yakininda olursa o kasabanin cevrimici sakinlerine bildirim gider.
 * Sadece bellekte calisir, kayit dosyasina dokunmaz.
 */
public class AlertManager implements Listener {

    private final STowny plugin;
    /** "oyuncu|kasaba|tur" -> son bildirim zamani */
    private final Map<String, Long> last = new HashMap<>();
    private final Map<UUID, Integer> byPlayerKeys = new HashMap<>();

    public AlertManager(STowny plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location from = e.getFrom(), to = e.getTo();
        if (to == null || to.getWorld() == null) return;
        int cx = to.getBlockX() >> 4, cz = to.getBlockZ() >> 4;
        if (from.getWorld() == to.getWorld() && (from.getBlockX() >> 4) == cx && (from.getBlockZ() >> 4) == cz) return;

        var cfg = plugin.getConfig();
        if (!cfg.getBoolean("alerts.enabled", true)) return;
        Player p = e.getPlayer();
        if (!plugin.worlds().isAllowed(to.getWorld())) return;
        if (p.getGameMode() == GameMode.SPECTATOR || p.isOp() || p.hasPermission("stowny.admin")) return;

        String world = to.getWorld().getName();
        Town own = plugin.data().getTownOfPlayer(p.getUniqueId());

        String hereName = plugin.data().getClaimOwner(new ChunkPos(world, cx, cz));
        Town here = hereName == null ? null : plugin.data().getTown(hereName);
        if (here != null && !friendly(own, here, p)) {
            alert(here, p, true);
        }

        int r = Math.max(0, cfg.getInt("alerts.near-radius-chunks", 2));
        if (r == 0) return;
        Set<Town> near = new LinkedHashSet<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                String n = plugin.data().getClaimOwner(new ChunkPos(world, cx + dx, cz + dz));
                if (n == null) continue;
                Town t = plugin.data().getTown(n);
                if (t == null || (here != null && t.name.equalsIgnoreCase(here.name))) continue;
                if (friendly(own, t, p)) continue;
                near.add(t);
            }
        }
        for (Town t : near) alert(t, p, false);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        String prefix = e.getPlayer().getUniqueId() + "|";
        last.keySet().removeIf(k -> k.startsWith(prefix));
    }

    private boolean friendly(Town own, Town target, Player p) {
        if (target.isResident(p.getUniqueId())) return true;
        if (plugin.guests().isGuest(p.getUniqueId(), target)) return true;
        if (own == null) return false;
        if (own.name.equalsIgnoreCase(target.name)) return true;
        return own.kingdomName != null && own.kingdomName.equalsIgnoreCase(target.kingdomName);
    }

    private void alert(Town town, Player intruder, boolean entered) {
        long cd = plugin.getConfig().getLong("alerts.cooldown-seconds", 60) * 1000L;
        String key = intruder.getUniqueId() + "|" + town.name.toLowerCase() + "|" + (entered ? "e" : "n");
        long now = System.currentTimeMillis();
        Long prev = last.get(key);
        if (prev != null && now - prev < cd) return;

        String msg = entered
                ? "<dark_red><bold>⚠ DÜŞMAN UYARISI <gray>» <yellow>" + Msg.esc(intruder.getName()) + "<red> kasabanın topraklarına girdi! <dark_gray>("
                : "<gold><bold>⚠ DİKKAT <gray>» <yellow>" + Msg.esc(intruder.getName()) + "<gold> kasabanın yakınlarında. <dark_gray>(";
        Location l = intruder.getLocation();
        msg += l.getBlockX() + ", " + l.getBlockZ() + ")";

        boolean sent = false;
        for (UUID id : town.residents) {
            Player res = Bukkit.getPlayer(id);
            if (res == null || !res.isOnline() || res.getUniqueId().equals(intruder.getUniqueId())) continue;
            Msg.send(res, msg);
            res.playSound(res.getLocation(), entered ? Sound.BLOCK_NOTE_BLOCK_BELL : Sound.BLOCK_NOTE_BLOCK_HAT, 1f, entered ? 0.8f : 1.2f);
            sent = true;
        }
        if (sent) last.put(key, now);
    }
}
