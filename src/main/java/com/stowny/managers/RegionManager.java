package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.util.Msg;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Bolge secimi: oyuncu bir bolge secer, Towny dunyasina gecer ve o bolgenin 3 RTP noktasindan birine
 * (kucuk bir rastgele sapmayla, guvenli zemine) isinlanir.
 */
public class RegionManager {

    public enum Region {
        AVRUPA("avrupa", "Avrupa", "<#6fb7ff>", Material.GRASS_BLOCK,
                "Ormanlar, tarlalar ve eski krallıklar", new int[][]{{1760, -5538}, {-586, -4532}, {925, -5875}}),
        ASYA("asya", "Asya", "<#ff8fb8>", Material.CHERRY_LEAVES,
                "Kiraz ormanları, bambu ve dağlar", new int[][]{{4256, -4360}, {12299, -2983}, {15435, -4009}}),
        AFRIKA("afrika", "Afrika", "<#ffc857>", Material.SAND,
                "Kavurucu çöller ve geniş savanlar", new int[][]{{1486, -520}, {-492, -2634}, {4217, 1535}}),
        KUZEY_AMERIKA("kuzey_amerika", "Kuzey Amerika", "<#7bd88f>", Material.SPRUCE_LOG,
                "Çam ormanları ve soğuk vadiler", new int[][]{{-10610, -5563}, {-14719, -7534}, {-11276, -2185}}),
        GUNEY_AMERIKA("guney_amerika", "Güney Amerika", "<#3ddc84>", Material.JUNGLE_LOG,
                "Sık yağmur ormanları ve nehirler", new int[][]{{-8039, 604}, {-7351, 3880}, {-8420, -644}}),
        ANTARTIKA("antartika", "Antartika", "<#9fe8ff>", Material.BLUE_ICE,
                "Buzullar ve sonsuz kar", new int[][]{{-6345, 9184}, {-4568, -8350}, {10948, 8335}});

        public final String key, label, color, desc;
        public final Material icon;
        final int[][] defaults;

        Region(String key, String label, String color, Material icon, String desc, int[][] defaults) {
            this.key = key;
            this.label = label;
            this.color = color;
            this.icon = icon;
            this.desc = desc;
            this.defaults = defaults;
        }

        public String colored() { return color + "<bold>" + label; }
    }

    private static final int MAX_TRIES = 10;

    private final STowny plugin;
    private final Set<UUID> busy = new HashSet<>();

    public RegionManager(STowny plugin) {
        this.plugin = plugin;
    }

    /** config.yml -> regions.spots.<anahtar> ("x,z" listesi); yoksa varsayilan koordinatlar. */
    public List<int[]> spots(Region r) {
        List<int[]> out = new ArrayList<>();
        for (String s : plugin.getConfig().getStringList("regions.spots." + r.key)) {
            String[] p = s.replace(" ", "").split(",");
            if (p.length != 2) continue;
            try {
                out.add(new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1])});
            } catch (NumberFormatException ignored) { }
        }
        if (out.isEmpty()) out.addAll(List.of(r.defaults));
        return out;
    }

    public void send(Player p, Region r) {
        String blocked = plugin.combat().teleportBlock(p);
        if (blocked != null) {
            Msg.send(p, blocked);
            return;
        }
        if (!busy.add(p.getUniqueId())) return;
        String worldName = plugin.getConfig().getString("regions.world", "Towny");
        World target = Bukkit.getWorld(worldName);
        if (target == null) {
            busy.remove(p.getUniqueId());
            Msg.send(p, "<red>'" + Msg.esc(worldName) + "' dünyası bulunamadı. Yöneticiye haber ver.");
            return;
        }
        Msg.send(p, "<gray>" + r.colored() + "<gray> bölgesine ışınlanıyorsun...");
        if (p.getWorld().equals(target)) {
            land(p, target, r);
            return;
        }
        String cmd = plugin.getConfig().getString("regions.world-command", "mv tp %player% %world% --unsafe")
                .replace("%player%", p.getName()).replace("%world%", worldName);
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
        waitForWorld(p, target, r, 0);
    }

    private void waitForWorld(Player p, World target, Region r, int tries) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) { busy.remove(p.getUniqueId()); return; }
            if (p.getWorld().equals(target)) {
                land(p, target, r);
            } else if (tries >= 24) {
                busy.remove(p.getUniqueId());
                Msg.send(p, "<red>Towny dünyasına geçilemedi. Yöneticiye haber ver.");
            } else {
                waitForWorld(p, target, r, tries + 1);
            }
        }, 5L);
    }

    private void land(Player p, World w, Region r) {
        List<int[]> spots = spots(r);
        int[] base = spots.get(ThreadLocalRandom.current().nextInt(spots.size()));
        tryLand(p, w, r, base, 0);
    }

    private void tryLand(Player p, World w, Region r, int[] base, int attempt) {
        int spread = Math.max(0, plugin.getConfig().getInt("regions.spread", 60));
        boolean last = attempt >= MAX_TRIES;
        int x = base[0], z = base[1];
        if (!last && spread > 0) {
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            x += rnd.nextInt(-spread, spread + 1);
            z += rnd.nextInt(-spread, spread + 1);
        }
        final int fx = x, fz = z;
        w.getChunkAtAsync(fx >> 4, fz >> 4).thenAccept(chunk -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) { busy.remove(p.getUniqueId()); return; }
            int y = w.getHighestBlockYAt(fx, fz, HeightMap.MOTION_BLOCKING_NO_LEAVES);
            Block ground = w.getBlockAt(fx, y, fz);
            if (!last && !safe(w, y, ground)) {
                tryLand(p, w, r, base, attempt + 1);
                return;
            }
            Location loc = new Location(w, fx + 0.5, y + 1, fz + 0.5, p.getLocation().getYaw(), 0f);
            p.teleportAsync(loc).thenAccept(ok -> Bukkit.getScheduler().runTask(plugin, () -> {
                busy.remove(p.getUniqueId());
                if (!p.isOnline()) return;
                if (!ok) { Msg.send(p, "<red>Işınlanma başarısız oldu, tekrar dene."); return; }
                p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1f);
                p.showTitle(Title.title(Msg.mm(r.colored()), Msg.mm("<gray>Maceran başlıyor!")));
            }));
        }));
    }

    private boolean safe(World w, int y, Block ground) {
        if (y <= w.getMinHeight()) return false;
        Material m = ground.getType();
        if (ground.isLiquid()) return false;
        return switch (m) {
            case MAGMA_BLOCK, CACTUS, FIRE, SOUL_FIRE, CAMPFIRE, SOUL_CAMPFIRE, SWEET_BERRY_BUSH, POWDER_SNOW,
                 WITHER_ROSE, POINTED_DRIPSTONE, COBWEB -> false;
            default -> true;
        };
    }
}
