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

    public int maxRebirth() { return plugin.getConfig().getInt("rebirth.max", 10); }

    /** Rebirth basina para carpani: 1 + R x 0.5 (config). */
    public double rebirthMoney(int r) { return 1 + r * plugin.getConfig().getDouble("rebirth.money-per-rebirth", 0.5); }

    public double rebirthXp(int r) { return 1 + r * plugin.getConfig().getDouble("rebirth.xp-per-rebirth", 0.5); }

    /** Beceri: 1. rebirth=2, 2.=2, 3.=3, 4.=3, 5.=4 ... blok (Madenci/Oduncu). */
    public int multiBlocks(int r) {
        if (r <= 0) return 1;
        return Math.min(plugin.getConfig().getInt("rebirth.skills.max-blocks", 6), 1 + (r + 1) / 2);
    }

    /** Ciftci alan hasadi yaricapi: 1. rebirth=1 (3x3), 3.=2 (5x5), 5.=3 ... */
    public int farmRadius(int r) {
        if (r <= 0) return 0;
        return Math.min(plugin.getConfig().getInt("rebirth.skills.max-farm-radius", 4), (r + 1) / 2);
    }

    public String skillText(Profession pr, int r) {
        if (r <= 0) return "<dark_gray>Beceri: <gray>İlk rebirth'te açılır";
        return switch (pr) {
            case MADENCI -> "<gray>Beceri: <aqua>Kazma ile " + multiBlocks(r) + "'er blok kırma";
            case ODUNCU -> "<gray>Beceri: <aqua>Baltayla " + multiBlocks(r) + "'er kütük kesme";
            case CIFTCI -> "<gray>Beceri: <aqua>" + (2 * farmRadius(r) + 1) + "x" + (2 * farmRadius(r) + 1) + " alan hasadı + otomatik dikim";
        };
    }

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
        int rb = d.rebirth(prof);
        double money = base[1] * moneyMult(st[0]) * rebirthMoney(rb);
        long xp = Math.max(1, Math.round(base[0] * xpMult(st[0]) * rebirthXp(rb)));
        double earned = d.earnedToday.getOrDefault(prof, 0.0);
        double cap = dailyCap(st[0]) * rebirthMoney(rb);
        if (earned + money > cap) money = Math.max(0, cap - earned);
        if (money > 0) {
            plugin.economy().deposit(p, money);
            d.earnedToday.put(prof, earned + money);
        }
        addProfXp(p, prof, xp, money);
        if (rb > 0 && !skillBusy && plugin.getConfig().getBoolean("rebirth.skills.enabled", true)) {
            skillBusy = true;
            try { skills(p, prof, b, rb); }
            catch (Throwable ex) { plugin.getLogger().warning("Rebirth becerisi hatasi: " + ex); }
            finally { skillBusy = false; }
        }
    }

    // ===================== REBIRTH BECERILERI =====================
    private boolean skillBusy = false;
    private static final java.util.Set<Material> CROPS = java.util.EnumSet.of(Material.WHEAT, Material.CARROTS, Material.POTATOES,
            Material.BEETROOTS, Material.NETHER_WART, Material.COCOA, Material.SWEET_BERRY_BUSH, Material.TORCHFLOWER_CROP, Material.PITCHER_CROP);

    private void skills(Player p, Profession prof, Block origin, int rb) {
        org.bukkit.inventory.ItemStack tool = p.getInventory().getItemInMainHand();
        String tn = tool.getType().name();
        switch (prof) {
            case MADENCI -> {
                if (!tn.endsWith("_PICKAXE")) return;
                org.bukkit.block.BlockFace face = dominantFace(p);
                chain(p, prof, origin, face, multiBlocks(rb) - 1, tool);
            }
            case ODUNCU -> {
                if (!tn.endsWith("_AXE")) return;
                chain(p, prof, origin, org.bukkit.block.BlockFace.UP, multiBlocks(rb) - 1, tool);
            }
            case CIFTCI -> {
                int r = farmRadius(rb);
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (dx == 0 && dz == 0) continue;
                        Block c = origin.getRelative(dx, 0, dz);
                        if (!CROPS.contains(c.getType()) || !(c.getBlockData() instanceof Ageable a)) continue;
                        if (a.getAge() < a.getMaximumAge()) continue;
                        org.bukkit.event.block.BlockBreakEvent ev = new org.bukkit.event.block.BlockBreakEvent(c, p);
                        Bukkit.getPluginManager().callEvent(ev);
                        if (ev.isCancelled()) continue;
                        if (ev.isDropItems()) for (org.bukkit.inventory.ItemStack drop : c.getDrops(tool, p)) c.getWorld().dropItemNaturally(c.getLocation(), drop);
                        a.setAge(0);
                        c.setBlockData(a);
                    }
                }
            }
        }
    }

    private void chain(Player p, Profession prof, Block origin, org.bukkit.block.BlockFace face, int extra, org.bukkit.inventory.ItemStack tool) {
        Block cur = origin;
        for (int i = 0; i < extra; i++) {
            cur = cur.getRelative(face);
            // Sadece meslek tablosundaki (taş / maden) bloklar kırılır
            boolean ok = table.get(prof).containsKey(cur.getType());
            if (!ok) return;
            org.bukkit.event.block.BlockBreakEvent ev = new org.bukkit.event.block.BlockBreakEvent(cur, p);
            Bukkit.getPluginManager().callEvent(ev);
            if (ev.isCancelled()) return;
            if (ev.isDropItems()) cur.breakNaturally(tool);
            else cur.setType(Material.AIR);
        }
    }

    private static org.bukkit.block.BlockFace dominantFace(Player p) {
        org.bukkit.util.Vector v = p.getEyeLocation().getDirection();
        double ax = Math.abs(v.getX()), ay = Math.abs(v.getY()), az = Math.abs(v.getZ());
        if (ay >= ax && ay >= az) return v.getY() > 0 ? org.bukkit.block.BlockFace.UP : org.bukkit.block.BlockFace.DOWN;
        if (ax >= az) return v.getX() > 0 ? org.bukkit.block.BlockFace.EAST : org.bukkit.block.BlockFace.WEST;
        return v.getZ() > 0 ? org.bukkit.block.BlockFace.SOUTH : org.bukkit.block.BlockFace.NORTH;
    }

    // ===================== REBIRTH KOMUTU =====================
    private final Map<UUID, Object[]> pendingRebirth = new HashMap<>();

    /** /st rebirth [meslek] | /st rebirth confirm */
    public void rebirth(Player p, String[] a) {
        PlayerData d = plugin.players().get(p.getUniqueId());
        boolean confirm = a.length >= 1 && (a[0].equalsIgnoreCase("confirm") || a[0].equalsIgnoreCase("onayla"));
        Profession pr = d.active;
        if (a.length >= 1 && !confirm) {
            Profession f = Profession.byKey(a[0].toLowerCase(java.util.Locale.ROOT).replace('ç', 'c').replace('ı', 'i'));
            if (f == null) { Msg.send(p, "<red>Bilinmeyen meslek. <gray>(madenci, oduncu, ciftci)"); return; }
            pr = f;
        }
        if (confirm) {
            Object[] pend = pendingRebirth.remove(p.getUniqueId());
            if (pend == null || (long) pend[1] < System.currentTimeMillis()) {
                Msg.send(p, "<red>Bekleyen rebirth onayın yok. <gray>Önce <white>/st rebirth <gray>yaz.");
                return;
            }
            pr = (Profession) pend[0];
        }
        if (pr == null) { Msg.send(p, "<red>Önce bir meslek seç: <white>/st meslekler"); return; }
        int[] st = d.prof(pr);
        int rb = d.rebirth(pr);
        if (rb >= maxRebirth()) { Msg.send(p, pr.colored() + " <gold>zaten maksimum rebirth seviyesinde (" + rb + ")."); return; }
        if (st[0] < Profession.MAX_LEVEL) {
            Msg.send(p, "<red>Rebirth için " + pr.colored() + "<red> mesleğinin <white>" + Profession.MAX_LEVEL
                    + "<red>. seviyeye ulaşması gerek. <gray>(Şu an: " + st[0] + ")");
            return;
        }
        int next = rb + 1;
        if (!confirm) {
            pendingRebirth.put(p.getUniqueId(), new Object[]{pr, System.currentTimeMillis() + 30_000L});
            Msg.send(p, "<gold><bold>━━ REBIRTH ━━");
            Msg.send(p, pr.colored() + " <gray>seviyen <white>1<gray>'e düşecek, rebirth: <white>" + rb + " <gray>→ <yellow>" + next);
            Msg.send(p, "<gray>Para: <green>x" + Msg.num(rebirthMoney(rb)) + " <gray>→ <green>x" + Msg.num(rebirthMoney(next))
                    + " <gray>• XP: <aqua>x" + Msg.num(rebirthXp(rb)) + " <gray>→ <aqua>x" + Msg.num(rebirthXp(next)));
            Msg.send(p, skillText(pr, next));
            Msg.send(p, "<gray>Tek seferlik ödül: <green>+" + Msg.num(plugin.getConfig().getDouble("rebirth.reward-money", 500) * next)
                    + " <gray>• <aqua>+" + (long) (plugin.getConfig().getDouble("rebirth.reward-xp", 500) * next) + " Towny XP");
            Msg.send(p, "<yellow>Onaylamak için 30 sn içinde: <white><click:run_command:'/st rebirth confirm'><u>/st rebirth confirm</u></click>");
            return;
        }
        st[0] = 1;
        st[1] = 0;
        d.rebirth.put(pr, next);
        double rm = plugin.getConfig().getDouble("rebirth.reward-money", 500) * next;
        long rx = (long) (plugin.getConfig().getDouble("rebirth.reward-xp", 500) * next);
        if (rm > 0) plugin.economy().deposit(p, rm);
        if (rx > 0) plugin.levels().addXp(p.getUniqueId(), rx);
        plugin.players().markDirty();
        p.showTitle(Title.title(Msg.mm("<gold><bold>REBIRTH " + next), Msg.mm(pr.colored() + " <yellow>yeniden doğdu!")));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        Msg.send(p, "<green>Rebirth tamamlandı! " + skillText(pr, next));
        if (plugin.getConfig().getBoolean("rebirth.broadcast", true))
            Bukkit.broadcast(Msg.mm("<gold>★ <white>" + Msg.esc(p.getName()) + " <gray>" + pr.colored() + " <gray>mesleğinde <yellow>Rebirth " + next + " <gray>yaptı!"));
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
