package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.model.PlayerData;
import com.stowny.model.Profession;
import com.stowny.util.Msg;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Madenci / Oduncu / Ciftci: blok kirdikca XP + Towny parasi, boss bar ile ilerleme. Azami seviye 10. */
public class ProfessionManager implements Listener {

    /** {xp, para} taban degerler (1. seviye). */
    private final Map<Profession, Map<Material, double[]>> table = new EnumMap<>(Profession.class);
    private final Map<String, Boolean> placed = new LinkedHashMap<>(16, 0.75f, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> e) { return size() > 120000; }
    };
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private final Map<UUID, Integer> tokens = new HashMap<>();
    private final Map<UUID, Long> lastHint = new HashMap<>();
    private final STowny plugin;

    public ProfessionManager(STowny plugin) {
        this.plugin = plugin;
        for (Profession p : Profession.values()) table.put(p, new LinkedHashMap<>());
        defaults();
        overrides();
    }

    private void put(Profession p, Material m, double xp, double money) {
        table.get(p).put(m, new double[]{xp, money});
    }

    private void defaults() {
        for (Material m : Material.values()) {
            String n = m.name();
            if (n.startsWith("LEGACY_") || !m.isBlock()) continue;
            // ---- MADENCI ----
            switch (n) {
                case "STONE", "COBBLESTONE", "DEEPSLATE", "COBBLED_DEEPSLATE", "ANDESITE", "DIORITE", "GRANITE", "TUFF",
                        "NETHERRACK", "BASALT", "BLACKSTONE", "SANDSTONE", "END_STONE", "CALCITE" -> put(Profession.MADENCI, m, 1, 0.02);
                case "COAL_ORE", "DEEPSLATE_COAL_ORE" -> put(Profession.MADENCI, m, 4, 0.25);
                case "COPPER_ORE", "DEEPSLATE_COPPER_ORE" -> put(Profession.MADENCI, m, 4, 0.25);
                case "IRON_ORE", "DEEPSLATE_IRON_ORE" -> put(Profession.MADENCI, m, 6, 0.50);
                case "NETHER_QUARTZ_ORE", "NETHER_GOLD_ORE" -> put(Profession.MADENCI, m, 5, 0.30);
                case "REDSTONE_ORE", "DEEPSLATE_REDSTONE_ORE" -> put(Profession.MADENCI, m, 6, 0.40);
                case "LAPIS_ORE", "DEEPSLATE_LAPIS_ORE" -> put(Profession.MADENCI, m, 7, 0.50);
                case "GOLD_ORE", "DEEPSLATE_GOLD_ORE" -> put(Profession.MADENCI, m, 8, 0.75);
                case "DIAMOND_ORE", "DEEPSLATE_DIAMOND_ORE" -> put(Profession.MADENCI, m, 15, 1.50);
                case "EMERALD_ORE", "DEEPSLATE_EMERALD_ORE" -> put(Profession.MADENCI, m, 18, 2.00);
                case "ANCIENT_DEBRIS" -> put(Profession.MADENCI, m, 40, 5.00);
                default -> { }
            }
            // ---- ODUNCU ----
            if ((n.endsWith("_LOG") || n.endsWith("_STEM") || n.equals("MANGROVE_ROOTS")) && !n.startsWith("STRIPPED_")) {
                put(Profession.ODUNCU, m, 3, 0.15);
            } else if (n.startsWith("STRIPPED_") && (n.endsWith("_LOG"))) {
                put(Profession.ODUNCU, m, 3, 0.15);
            }
            // ---- CIFTCI ----
            switch (n) {
                case "DIRT", "GRASS_BLOCK", "FARMLAND", "COARSE_DIRT", "PODZOL", "MYCELIUM", "ROOTED_DIRT", "DIRT_PATH" -> put(Profession.CIFTCI, m, 1, 0.01);
                case "SHORT_GRASS", "TALL_GRASS", "FERN", "LARGE_FERN", "DANDELION", "POPPY", "SUGAR_CANE", "CACTUS", "BAMBOO", "KELP_PLANT" -> put(Profession.CIFTCI, m, 1, 0.03);
                case "WHEAT", "CARROTS", "POTATOES", "BEETROOTS", "NETHER_WART", "COCOA", "SWEET_BERRY_BUSH", "TORCHFLOWER_CROP", "PITCHER_CROP" -> put(Profession.CIFTCI, m, 3, 0.10);
                case "PUMPKIN", "MELON" -> put(Profession.CIFTCI, m, 3, 0.12);
                default -> { }
            }
        }
        // GRASS (eski adi) varsa yoksay; Material.values() zaten surume gore gelir.
    }

    private void overrides() {
        for (Profession p : Profession.values()) {
            var sec = plugin.getConfig().getConfigurationSection("professions." + p.key() + ".blocks");
            if (sec == null) continue;
            for (String k : sec.getKeys(false)) {
                Material m = Material.matchMaterial(k);
                String[] v = sec.getString(k, "").split(",");
                if (m == null || v.length != 2) continue;
                try { put(p, m, Double.parseDouble(v[0].trim()), Double.parseDouble(v[1].trim())); } catch (NumberFormatException ignored) { }
            }
        }
    }

    public double[] base(Profession p, Material m) { return table.get(p).get(m); }

    /** Menu icin: paraya gore kucukten buyuge sirali bloklar. */
    public List<Map.Entry<Material, double[]>> sorted(Profession p) {
        List<Map.Entry<Material, double[]>> list = new ArrayList<>(table.get(p).entrySet());
        list.sort((a, b) -> {
            int c = Double.compare(a.getValue()[1], b.getValue()[1]);
            return c != 0 ? c : a.getKey().name().compareTo(b.getKey().name());
        });
        return list;
    }

    public long xpFor(int level) {
        return (long) (100 * Math.pow(level, 1.8));
    }

    public double moneyMult(int level) { return 1 + (level - 1) * plugin.getConfig().getDouble("professions.money-per-level", 0.10); }

    public double xpMult(int level) { return 1 + (level - 1) * plugin.getConfig().getDouble("professions.xp-per-level", 0.08); }

    public double dailyCap(int level) {
        return plugin.getConfig().getDouble("professions.daily-money-cap", 250) * (1 + (level - 1) * 0.2);
    }

    private String key(Block b) {
        return b.getWorld().getName() + ":" + b.getX() + ":" + b.getY() + ":" + b.getZ();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (plugin.worlds().isAllowed(e.getBlock().getWorld())) placed.put(key(e.getBlock()), Boolean.TRUE);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        Block b = e.getBlock();
        if (!plugin.worlds().isAllowed(b.getWorld())) return;
        if (p.getGameMode() != GameMode.SURVIVAL && p.getGameMode() != GameMode.ADVENTURE) return;

        Profession prof = null;
        double[] base = null;
        for (Profession pr : Profession.values()) {
            double[] v = table.get(pr).get(b.getType());
            if (v != null) { prof = pr; base = v; break; }
        }
        if (prof == null) return;

        boolean crop = b.getBlockData() instanceof Ageable;
        if (crop && prof == Profession.CIFTCI) {
            Ageable a = (Ageable) b.getBlockData();
            if (a.getAge() < a.getMaximumAge()) return; // olgunlasmamis urun odul vermez
        }
        String k = key(b);
        if (!(crop && prof == Profession.CIFTCI) && placed.remove(k) != null) return; // oyuncu koydu: odul yok

        QuestManager.Type qt = switch (prof) {
            case MADENCI -> QuestManager.Type.MINE;
            case ODUNCU -> QuestManager.Type.CHOP;
            case CIFTCI -> QuestManager.Type.FARM;
        };
        plugin.quests().progress(p.getUniqueId(), qt, 1);

        PlayerData d = plugin.players().get(p.getUniqueId());
        plugin.quests().ensureToday(d);
        if (d.active != prof) {
            long now = System.currentTimeMillis();
            if (now - lastHint.getOrDefault(p.getUniqueId(), 0L) > 120_000L) {
                lastHint.put(p.getUniqueId(), now);
                Msg.send(p, d.active == null
                        ? "<yellow>Meslek kazancı için önce bir meslek seç: <white>/st meslekler"
                        : "<yellow>Bu blok <white>" + prof.display + "<yellow> mesleğine ait. Aktif mesleğin: " + d.active.colored());
            }
            return;
        }
        int[] st = d.prof(prof);
        double money = base[1] * moneyMult(st[0]);
        long xp = Math.max(1, Math.round(base[0] * xpMult(st[0])));
        double earned = d.earnedToday.getOrDefault(prof, 0.0);
        double cap = dailyCap(st[0]);
        if (earned + money > cap) money = Math.max(0, cap - earned);
        if (money > 0) {
            plugin.economy().deposit(p, money);
            d.earnedToday.put(prof, earned + money);
        }
        addProfXp(p, prof, xp, money);
    }

    public void addProfXp(Player p, Profession prof, long xp, double money) {
        PlayerData d = plugin.players().get(p.getUniqueId());
        int[] st = d.prof(prof);
        if (st[0] < Profession.MAX_LEVEL) {
            st[1] += (int) xp;
            while (st[0] < Profession.MAX_LEVEL && st[1] >= xpFor(st[0])) {
                st[1] -= (int) xpFor(st[0]);
                st[0]++;
                p.showTitle(Title.title(Msg.mm(prof.colored() + " <white>Seviye " + st[0]), Msg.mm("<yellow>Mesleğin yükseldi!")));
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
                plugin.levels().addXp(p.getUniqueId(), 40L * st[0]);
                double lm = plugin.getConfig().getDouble("professions.levelup-money", 25) * st[0];
                if (lm > 0) {
                    plugin.economy().deposit(p, lm);
                    Msg.send(p, "<green>Meslek seviye ödülü: <white>+" + Msg.num(lm) + " <gray>• <aqua>+" + (40L * st[0]) + " Towny XP");
                }
                int vx = (int) (plugin.getConfig().getInt("professions.levelup-vanilla-xp", 30) * st[0]);
                if (vx > 0) p.giveExp(vx);
            }
            if (st[0] >= Profession.MAX_LEVEL) st[1] = 0;
        }
        plugin.levels().addXp(p.getUniqueId(), Math.max(1, Math.round(xp * plugin.getConfig().getDouble("professions.general-xp-factor", 0.3))));
        plugin.players().markDirty();
        showBar(p, prof, money);
    }

    private void showBar(Player p, Profession prof, double money) {
        int[] st = plugin.players().get(p.getUniqueId()).prof(prof);
        boolean max = st[0] >= Profession.MAX_LEVEL;
        float progress = max ? 1f : (float) Math.max(0, Math.min(1, st[1] / (double) xpFor(st[0])));
        String text = prof.colored() + " <gray>[<white>Seviye " + st[0] + "<gray>]"
                + (money > 0 ? " <green>+" + Msg.num(money) : "")
                + (max ? " <gold>MAKS" : "");
        if (com.stowny.util.Bedrock.is(p)) {
            com.stowny.util.Bedrock.action(p, text + " " + Msg.bar(progress, 12) + (max ? "" : " <aqua>" + Math.round(progress * 100) + "%"), 4000);
        }
        BossBar bar = bars.get(p.getUniqueId());
        if (bar == null) {
            bar = BossBar.bossBar(Msg.mm(text), progress, prof.barColor, BossBar.Overlay.NOTCHED_10);
            bars.put(p.getUniqueId(), bar);
            p.showBossBar(bar);
        } else {
            bar.name(Msg.mm(text));
            bar.progress(progress);
            bar.color(prof.barColor);
        }
        final UUID id = p.getUniqueId();
        final int token = tokens.merge(id, 1, Integer::sum);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (tokens.getOrDefault(id, -1) == token) hide(id);
        }, plugin.getConfig().getLong("professions.bossbar-seconds", 6) * 20L);
    }

    public void hide(UUID id) {
        BossBar bar = bars.remove(id);
        tokens.remove(id);
        Player p = Bukkit.getPlayer(id);
        if (bar != null && p != null) p.hideBossBar(bar);
    }
}
