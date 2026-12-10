package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.model.Town;
import com.stowny.util.Msg;
import com.stowny.util.Tier;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.UUID;

/**
 * Her 2 Minecraft gununde bir (varsayilan): sakin vergisi + arazi bakimi.
 * Bakim kasaba kasasindan, yetmezse baskanin Towny bakiyesinden (cevrimdisi olsa bile) otomatik alinir.
 * 3 Minecraft gunu icinde odenmezse kasaba silinir (haritadan da kalkar).
 */
public class TaxManager {

    private static final long MC_DAY_MS = 20L * 60L * 1000L;

    private final STowny plugin;

    public TaxManager(STowny plugin) {
        this.plugin = plugin;
    }

    public void startTask() {
        long ticks = Math.max(1200L, (long) (plugin.getConfig().getDouble("tax.interval-mc-days", 2) * 24000L));
        Bukkit.getScheduler().runTaskTimer(plugin, this::runCycle, ticks, ticks);
        // Odenmemis bakimi her dakika yeniden dener ve suresi dolani siler
        Bukkit.getScheduler().runTaskTimer(plugin, this::checkUnpaid, 1200L, 1200L);
    }

    private double upkeepOf(Town t) {
        double per = plugin.getConfig().getDouble("tax.upkeep-per-claim", 4.0);
        return t.claims.size() * per * Tier.of(plugin, t).upkeepMultiplier(plugin);
    }

    public boolean isAuto() {
        return plugin.getConfig().getBoolean("tax.auto-by-land", true);
    }

    /** Sakin basina vergi: arazi bakim bedeli (arazi buyuklugu x kademe carpani) sakinlere esit bolunur. */
    public double autoTax(Town t) {
        double share = plugin.getConfig().getDouble("tax.auto-share", 1.0);
        double v = upkeepOf(t) * share / Math.max(1, t.residents.size());
        return Math.round(v * 100.0) / 100.0;
    }

    /** Gecerli sakin vergisi: otomatik modda araziye gore hesaplanir, degilse baskanin ayari. */
    public double taxOf(Town t) {
        return isAuto() ? autoTax(t) : t.dailyTax;
    }

    private boolean tryPay(Town town, double upkeep) {
        if (upkeep <= 0) return true;
        if (town.balance >= upkeep) {
            town.balance -= upkeep;
            return true;
        }
        double need = upkeep - town.balance;
        OfflinePlayer mayor = Bukkit.getOfflinePlayer(town.mayor);
        if (plugin.economy().has(mayor, need) && plugin.economy().withdraw(mayor, need)) {
            town.balance = 0;
            return true;
        }
        return false;
    }

    private void runCycle() {
        for (Town town : new ArrayList<>(plugin.data().allTowns().values())) {
            if (isAuto()) town.dailyTax = autoTax(town);
            if (town.dailyTax > 0) {
                for (UUID residentId : new ArrayList<>(town.residents)) {
                    OfflinePlayer resident = Bukkit.getOfflinePlayer(residentId);
                    if (plugin.economy().has(resident, town.dailyTax) && plugin.economy().withdraw(resident, town.dailyTax)) {
                        town.balance += town.dailyTax;
                        notify(residentId, "<gray>Vergi olarak <white>" + plugin.economy().format(town.dailyTax) + "<gray> bakiyenden alındı.");
                    }
                }
            }
            if (town.unpaidSince > 0) continue; // zaten borclu, checkUnpaid yonetir
            double upkeep = upkeepOf(town);
            if (tryPay(town, upkeep)) {
                if (upkeep > 0) notify(town.mayor, "<gray>Kasaba bakımı: <white>" + plugin.economy().format(upkeep) + "<gray> ödendi.");
            } else {
                town.unpaidSince = System.currentTimeMillis();
                warn(town);
            }
        }
        plugin.data().save();
    }

    private void checkUnpaid() {
        long grace = (long) (plugin.getConfig().getDouble("tax.grace-mc-days", 3) * MC_DAY_MS);
        boolean changed = false;
        for (Town town : new ArrayList<>(plugin.data().allTowns().values())) {
            if (town.unpaidSince <= 0) continue;
            if (tryPay(town, upkeepOf(town))) {
                town.unpaidSince = 0;
                notify(town.mayor, "<green>Kasaba bakımı ödendi, tehlike geçti.");
                changed = true;
            } else if (System.currentTimeMillis() - town.unpaidSince >= grace) {
                disband(town);
                changed = true;
            }
        }
        if (changed) plugin.data().save();
    }

    private void warn(Town town) {
        long grace = (long) (plugin.getConfig().getDouble("tax.grace-mc-days", 3) * MC_DAY_MS);
        for (UUID id : town.residents) {
            notify(id, "<red><bold>⚠ " + Msg.esc(town.name) + " bakım ücretini ödeyemedi! <gray>" + Msg.time(grace)
                    + " içinde başkan bakiye yatırmazsa kasaba silinecek.");
        }
    }

    private void disband(Town town) {
        plugin.wars().cancel(town.name);
        for (UUID id : town.residents) notify(id, "<dark_red><bold>Kasabanız bakım ücreti ödenmediği için yok oldu.");
        Bukkit.broadcast(Msg.mm("<red>✘ <yellow>" + Msg.esc(town.name) + " <gray>bakım ücretini ödeyemediği için yok oldu."));
        plugin.map().removeTown(town.name);
        plugin.data().removeTown(town);
        plugin.guests().purgeTown(town.name);
    }

    private void notify(UUID uuid, String mini) {
        Player p = Bukkit.getPlayer(uuid);
        if (p != null && p.isOnline()) p.sendMessage(Msg.mm(mini));
    }
}
