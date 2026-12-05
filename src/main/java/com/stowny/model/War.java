package com.stowny.model;

import org.bukkit.block.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;

public class War {
    public final String id;
    public final String attacker;
    public final String defender;
    public final long declaredAt;
    public final long startAt;
    public boolean active;
    /** Savas sirasinda degisen bloklarin orijinal halleri (tam durum). */
    public final Map<String, BlockState> states = new LinkedHashMap<>();
    /** Yeniden baslatmaya dayanikli yedek: world;x;y;z -> blockdata */
    public final Map<String, String> data = new LinkedHashMap<>();

    public War(String id, String attacker, String defender, long declaredAt, long startAt) {
        this.id = id;
        this.attacker = attacker;
        this.defender = defender;
        this.declaredAt = declaredAt;
        this.startAt = startAt;
    }

    public boolean involves(String townName) {
        return attacker.equalsIgnoreCase(townName) || defender.equalsIgnoreCase(townName);
    }

    public String enemyOf(String townName) {
        return attacker.equalsIgnoreCase(townName) ? defender : attacker;
    }
}
