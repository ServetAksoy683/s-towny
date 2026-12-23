package com.stowny.model;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Bir oyuncunun Towny'ye ait tum verisi (bakiye, seviye, meslekler, gorevler, istatistikler). */
public class PlayerData {

    public static class QuestProgress {
        public String id;
        public int progress;
        public boolean done;

        public QuestProgress(String id, int progress, boolean done) {
            this.id = id;
            this.progress = progress;
            this.done = done;
        }
    }

    public final UUID uuid;
    public String name = "";
    public double balance;
    public int level = 1;
    public long xp;
    public int kills;
    public int deaths;
    public long lastDaily;
    public final Set<Integer> claimedRewards = new HashSet<>();
    /** [seviye, xp] */
    public final Map<Profession, int[]> prof = new EnumMap<>(Profession.class);
    public final Map<Profession, Double> earnedToday = new EnumMap<>(Profession.class);
    /** Meslek basina rebirth (yeniden dogus) sayisi. */
    public final Map<Profession, Integer> rebirth = new EnumMap<>(Profession.class);
    /** Secili meslek (null = yok). */
    public Profession active;
    public long questDay = -1;
    public final List<QuestProgress> quests = new ArrayList<>();

    public PlayerData(UUID uuid) {
        this.uuid = uuid;
    }

    public int rebirth(Profession p) {
        return rebirth.getOrDefault(p, 0);
    }

    public int[] prof(Profession p) {
        return prof.computeIfAbsent(p, k -> new int[]{1, 0});
    }
}
