package com.stowny.listeners;

import com.stowny.STowny;
import org.bukkit.entity.Enemy;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Towny dunyasinda DOGAL dusman (zombi, iskelet vb.) dogmasini engeller; spawn egg, spawner, komut ve
 * eklenti kaynakli dogmalara izin verir. Boylece dunya zorlugu "peaceful" olmak zorunda kalmaz
 * (peaceful modda dusmanlar yumurtayla bile cikamaz).
 */
public class MobSpawnListener implements Listener {

    private final STowny plugin;

    public MobSpawnListener(STowny plugin) {
        this.plugin = plugin;
    }

    private Set<String> worlds() {
        Set<String> out = new HashSet<>();
        List<String> l = plugin.getConfig().getStringList("mobs.worlds");
        if (l.isEmpty()) l = List.of(plugin.getConfig().getString("regions.world", "Towny"));
        for (String s : l) out.add(s.toLowerCase(Locale.ROOT));
        return out;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (!plugin.getConfig().getBoolean("mobs.block-natural-hostile", true)) return;
        if (!(e.getEntity() instanceof Enemy)) return;
        if (!worlds().contains(e.getLocation().getWorld().getName().toLowerCase(Locale.ROOT))) return;
        List<String> allowed = plugin.getConfig().getStringList("mobs.allowed-reasons");
        if (allowed.isEmpty()) allowed = List.of("SPAWNER_EGG", "SPAWNER", "COMMAND", "CUSTOM", "DISPENSE_EGG", "BUILD_WITHER");
        SpawnReason r = e.getSpawnReason();
        for (String a : allowed) {
            if (a.equalsIgnoreCase(r.name())) return;
        }
        e.setCancelled(true);
    }
}
