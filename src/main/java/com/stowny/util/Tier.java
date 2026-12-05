package com.stowny.util;

import com.stowny.STowny;
import com.stowny.model.Town;

/** Arazi buyudukce otomatik gelisen kademeler: Kasaba -> Krallik -> Kraliyet -> Ulke (maks). */
public enum Tier {
    KASABA("town", "Kasaba", 0, 10, 1.0),
    KRALLIK("kingdom", "Krallık", 20, 20, 1.2),
    KRALIYET("royal", "Kraliyet", 50, 40, 1.5),
    ULKE("country", "Ülke", 100, 80, 2.0);

    public final String key;
    public final String label;
    private final int claims, maxResidents;
    private final double upkeep;

    Tier(String key, String label, int claims, int maxResidents, double upkeep) {
        this.key = key;
        this.label = label;
        this.claims = claims;
        this.maxResidents = maxResidents;
        this.upkeep = upkeep;
    }

    private String path() { return "tiers." + key + "."; }

    public int requiredClaims(STowny plugin) {
        return plugin.getConfig().getInt(path() + "claims", claims);
    }

    public int maxResidents(STowny plugin) {
        return plugin.getConfig().getInt(path() + "max-residents", maxResidents);
    }

    public double upkeepMultiplier(STowny plugin) {
        return plugin.getConfig().getDouble(path() + "upkeep-multiplier", upkeep);
    }

    public static Tier of(STowny plugin, int claims) {
        Tier best = KASABA;
        for (Tier t : values()) if (claims >= t.requiredClaims(plugin)) best = t;
        return best;
    }

    public static Tier of(STowny plugin, Town t) { return of(plugin, t.claims.size()); }

    public Tier next() {
        return ordinal() + 1 < values().length ? values()[ordinal() + 1] : null;
    }
}
