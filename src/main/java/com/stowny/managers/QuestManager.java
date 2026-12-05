package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.model.PlayerData;
import com.stowny.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/** Gunluk gorevler: her gun 1 kolay, 1 orta, 1 zor gorev. Gece yarisi sifirlanir. */
public class QuestManager {

    public enum Type { MINE, CHOP, FARM, KILL_MOBS, KILL_PLAYERS, SELL_ITEMS, TRADE }
    public enum Diff {
        EASY("Kolay", "<green>"), MEDIUM("Orta", "<yellow>"), HARD("Zor", "<red>");
        public final String label, color;
        Diff(String l, String c) { label = l; color = c; }
    }

    public record Template(String id, Diff diff, Type type, int target, double money, long xp, String title) { }

    private final STowny plugin;
    private final List<Template> templates = new ArrayList<>();

    public QuestManager(STowny plugin) {
        this.plugin = plugin;
        add("e_mine", Diff.EASY, Type.MINE, 64, 25, 40, "64 maden/taş kaz");
        add("e_chop", Diff.EASY, Type.CHOP, 32, 20, 30, "32 odun kes");
        add("e_farm", Diff.EASY, Type.FARM, 48, 20, 30, "48 ürün/toprak işle");
        add("e_mob", Diff.EASY, Type.KILL_MOBS, 10, 25, 35, "10 yaratık öldür");
        add("m_mine", Diff.MEDIUM, Type.MINE, 256, 90, 150, "256 maden/taş kaz");
        add("m_chop", Diff.MEDIUM, Type.CHOP, 128, 80, 130, "128 odun kes");
        add("m_farm", Diff.MEDIUM, Type.FARM, 192, 70, 120, "192 ürün/toprak işle");
        add("m_mob", Diff.MEDIUM, Type.KILL_MOBS, 40, 100, 160, "40 yaratık öldür");
        add("m_sell", Diff.MEDIUM, Type.SELL_ITEMS, 128, 90, 140, "128 eşya sat (/st sell)");
        add("h_mine", Diff.HARD, Type.MINE, 800, 300, 500, "800 maden/taş kaz");
        add("h_chop", Diff.HARD, Type.CHOP, 400, 260, 450, "400 odun kes");
        add("h_farm", Diff.HARD, Type.FARM, 600, 220, 400, "600 ürün/toprak işle");
        add("h_pvp", Diff.HARD, Type.KILL_PLAYERS, 3, 350, 600, "3 oyuncu öldür");
        add("h_trade", Diff.HARD, Type.TRADE, 5, 250, 400, "Oyuncularla 5 ticaret yap");
    }

    private void add(String id, Diff d, Type t, int target, double money, long xp, String title) {
        templates.add(new Template(id, d, t, target, money, xp, title));
    }

    public Template template(String id) {
        for (Template t : templates) if (t.id().equals(id)) return t;
        return null;
    }

    private long today() {
        String zone = plugin.getConfig().getString("timezone", "Europe/Istanbul");
        ZoneId z;
        try { z = ZoneId.of(zone); } catch (Exception e) { z = ZoneId.systemDefault(); }
        return LocalDate.now(z).toEpochDay();
    }

    public long nextResetMillis() {
        String zone = plugin.getConfig().getString("timezone", "Europe/Istanbul");
        ZoneId z;
        try { z = ZoneId.of(zone); } catch (Exception e) { z = ZoneId.systemDefault(); }
        long next = LocalDate.now(z).plusDays(1).atStartOfDay(z).toInstant().toEpochMilli();
        return next - System.currentTimeMillis();
    }

    /** Gun degistiyse gorevleri yeniler, gunluk meslek kazancini sifirlar. */
    public void ensureToday(PlayerData d) {
        long day = today();
        if (d.questDay == day && d.quests.size() == 3) return;
        d.questDay = day;
        d.earnedToday.clear();
        d.quests.clear();
        Random rnd = new Random(d.uuid.hashCode() * 31L + day);
        for (Diff diff : Diff.values()) {
            List<Template> pool = new ArrayList<>();
            for (Template t : templates) if (t.diff() == diff) pool.add(t);
            d.quests.add(new PlayerData.QuestProgress(pool.get(rnd.nextInt(pool.size())).id(), 0, false));
        }
        plugin.players().markDirty();
    }

    public void progress(UUID id, Type type, int amount) {
        PlayerData d = plugin.players().get(id);
        ensureToday(d);
        for (PlayerData.QuestProgress q : d.quests) {
            if (q.done) continue;
            Template t = template(q.id);
            if (t == null || t.type() != type) continue;
            q.progress += amount;
            if (q.progress >= t.target()) {
                q.progress = t.target();
                q.done = true;
                plugin.economy().deposit(Bukkit.getOfflinePlayer(id), t.money());
                plugin.levels().addXp(id, t.xp());
                Player p = Bukkit.getPlayer(id);
                if (p != null) {
                    p.sendMessage(Msg.mm("<green><bold>✔ Görev tamamlandı: <white>" + t.title()
                            + " <gray>(+" + plugin.economy().format(t.money()) + ", +" + t.xp() + " XP)"));
                    p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
                }
            }
            plugin.players().markDirty();
        }
    }
}
