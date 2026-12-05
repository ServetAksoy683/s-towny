package com.stowny.managers;

import com.stowny.STowny;
import com.stowny.model.PlayerData;
import com.stowny.util.Msg;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.UUID;

/**
 * Towny ekonomisi (dahili, oyuncu basina "Bakiye") + Vault uzerinden W Coin (Essentials bakiyesi).
 * economy.mode: internal (varsayilan) | vault  -> Towny islemleri hangisini kullansin.
 */
public class EconomyManager {

    private final STowny plugin;
    private Economy vault;

    public EconomyManager(STowny plugin) {
        this.plugin = plugin;
        if (plugin.getServer().getPluginManager().getPlugin("Vault") != null) {
            RegisteredServiceProvider<Economy> provider = plugin.getServer().getServicesManager().getRegistration(Economy.class);
            if (provider != null) {
                this.vault = provider.getProvider();
                plugin.getLogger().info("W Coin (Vault) baglandi: " + vault.getName());
            }
        }
        if (vault == null) plugin.getLogger().warning("Vault/ekonomi bulunamadi: W Coin ozellikleri pasif.");
    }

    private boolean internal() {
        return !"vault".equalsIgnoreCase(plugin.getConfig().getString("economy.mode", "internal")) || vault == null;
    }

    public boolean isAvailable() { return true; }

    // ---------------- Towny bakiyesi ----------------
    public double balance(UUID id) {
        if (internal()) return plugin.players().get(id).balance;
        return vault.getBalance(plugin.getServer().getOfflinePlayer(id));
    }

    public boolean has(OfflinePlayer p, double amount) {
        return balance(p.getUniqueId()) + 1e-9 >= amount;
    }

    public boolean withdraw(OfflinePlayer p, double amount) {
        if (internal()) {
            PlayerData d = plugin.players().get(p.getUniqueId());
            if (d.balance + 1e-9 < amount) return false;
            d.balance = Math.max(0, d.balance - amount);
            plugin.players().markDirty();
            return true;
        }
        return vault.withdrawPlayer(p, amount).transactionSuccess();
    }

    public void deposit(OfflinePlayer p, double amount) {
        if (internal()) {
            plugin.players().get(p.getUniqueId()).balance += amount;
            plugin.players().markDirty();
        } else {
            vault.depositPlayer(p, amount);
        }
    }

    public void set(OfflinePlayer p, double amount) {
        if (internal()) {
            plugin.players().get(p.getUniqueId()).balance = Math.max(0, amount);
            plugin.players().markDirty();
        }
    }

    public String format(double amount) {
        return Msg.num(amount) + plugin.getConfig().getString("economy.towny-symbol", "$");
    }

    // ---------------- W Coin (Vault / Essentials) ----------------
    public boolean wcoinAvailable() { return vault != null; }

    public double wcoin(OfflinePlayer p) { return vault == null ? 0 : vault.getBalance(p); }

    public void wcoinDeposit(OfflinePlayer p, double amount) {
        if (vault != null) vault.depositPlayer(p, amount);
    }

    public String formatWcoin(double amount) { return Msg.num(amount) + " W Coin"; }
}
