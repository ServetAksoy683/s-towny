package com.stowny.model;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Material;

import java.util.Locale;

public enum Profession {
    MADENCI("Madenci", "<#5dade2>", Material.DIAMOND_PICKAXE, BossBar.Color.BLUE),
    ODUNCU("Oduncu", "<#e67e22>", Material.DIAMOND_AXE, BossBar.Color.RED),
    CIFTCI("Çiftçi", "<#58d68d>", Material.DIAMOND_HOE, BossBar.Color.GREEN);

    public static final int MAX_LEVEL = 10;

    public final String display;
    public final String color;
    public final Material icon;
    public final BossBar.Color barColor;

    Profession(String display, String color, Material icon, BossBar.Color barColor) {
        this.display = display;
        this.color = color;
        this.icon = icon;
        this.barColor = barColor;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String colored() {
        return color + "<bold>" + display;
    }

    public static Profession byKey(String k) {
        for (Profession p : values()) if (p.key().equalsIgnoreCase(k)) return p;
        return null;
    }
}
