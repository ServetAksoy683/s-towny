package com.stowny.gui;

import com.stowny.STowny;
import com.stowny.managers.RegionManager.Region;
import com.stowny.util.Items;
import com.stowny.util.Msg;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Bolge secim menusu: 3 satirlik, sade ve dokunmatik/Bedrock dostu. */
public class RegionMenu extends GuiHolder {

    private static final int[] SLOTS = {10, 11, 12, 14, 15, 16};

    private final STowny plugin;
    private final Map<Integer, Region> bySlot = new HashMap<>();

    public RegionMenu(STowny plugin) {
        super(3, Msg.mm("<dark_gray>Bölge Seçimi"));
        this.plugin = plugin;

        for (int i = 0; i < 27; i++) {
            int r = i / 9, c = i % 9;
            boolean edge = r == 0 || r == 2 || c == 0 || c == 8;
            inv.setItem(i, Items.make(edge ? Material.BLACK_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE, " "));
        }

        inv.setItem(13, Items.glow(Items.make(Material.COMPASS, "<gold><bold>Bölge Seç",
                "<gray>Bir bölge seç, Towny dünyasında", "<gray>o bölgeye rastgele ışınlan.")));

        Region[] regions = Region.values();
        for (int i = 0; i < regions.length && i < SLOTS.length; i++) {
            Region r = regions[i];
            bySlot.put(SLOTS[i], r);
            inv.setItem(SLOTS[i], Items.make(r.icon, r.colored(), List.of(
                    "<gray>" + r.desc,
                    "",
                    "<dark_gray>Bölge içinde " + plugin.regions().spots(r).size() + " farklı noktadan biri seçilir.",
                    "<green>▶ Tıkla ve ışınlan")));
        }
        inv.setItem(22, Items.make(Material.BARRIER, "<red>Kapat"));
    }

    @Override
    public void onClick(Player p, int slot, ClickType click) {
        if (slot == 22) {
            p.closeInventory();
            return;
        }
        Region r = bySlot.get(slot);
        if (r == null) return;
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        p.closeInventory();
        plugin.regions().send(p, r);
    }
}
