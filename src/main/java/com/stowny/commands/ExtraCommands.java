package com.stowny.commands;

import com.stowny.STowny;
import com.stowny.managers.LevelManager;
import com.stowny.managers.MarketManager;
import com.stowny.managers.ShopManager;
import com.stowny.model.PlayerData;
import com.stowny.model.Town;
import com.stowny.model.War;
import com.stowny.util.Items;
import com.stowny.util.Msg;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Yeni ozelliklerin komutlari: war, seviye, gunluk, gorev, meslekler, sell, market, shop, odul, pay, bakiye, eco. */
public class ExtraCommands implements CommandExecutor, TabCompleter {

    public static final List<String> SUBS = List.of("war", "seviye", "gunluk", "gorev", "meslekler", "sell", "market",
            "shop", "odul", "pay", "bakiye", "eco", "kasa", "wartest", "bolge", "teslim", "give", "teslimkomut", "spawner", "tspawner", "guest", "misafir", "shared", "rebirth", "admin");

    private final STowny plugin;

    public ExtraCommands(STowny plugin) {
        this.plugin = plugin;
    }

    /** /sell -> W Coin (Essentials benzeri). */
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Sadece oyuncular.");
            return true;
        }
        if (plugin.worlds().isAllowed(p.getWorld()) && plugin.getConfig().getBoolean("world-restriction.enabled", false)) {
            Msg.send(p, "<red>Towny dünyasında <white>/st sell <red>kullan (Towny bakiyesi).");
            return true;
        }
        if (!plugin.economy().wcoinAvailable()) {
            Msg.send(p, "<red>W Coin ekonomisi (Vault) bulunamadı.");
            return true;
        }
        sell(p, args, false);
        return true;
    }

    /** SCommand'dan cagrilir. @return komut bizimse true */
    public boolean handle(CommandSender sender, String sub, String[] a) {
        switch (sub) {
            case "war" -> war(sender, a);
            case "seviye", "level" -> player(sender, p -> plugin.menus().openLevels(p, Math.max(0, (plugin.players().get(p.getUniqueId()).level - 1) / 45)));
            case "gunluk" -> player(sender, this::daily);
            case "gorev", "gorevler" -> player(sender, p -> plugin.menus().openQuests(p));
            case "meslekler", "meslek" -> player(sender, p -> plugin.menus().openProfessions(p));
            case "sell" -> player(sender, p -> sell(p, a, true));
            case "market" -> market(sender, a);
            case "shop" -> shop(sender, a);
            case "odul" -> odul(sender, a);
            case "pay" -> pay(sender, a);
            case "bakiye" -> player(sender, p -> Msg.send(p, "<gold>Bakiye: <white>" + plugin.economy().format(plugin.economy().balance(p.getUniqueId()))
                    + (plugin.economy().wcoinAvailable() ? " <gray>| <aqua>W Coin: <white>" + Msg.num(plugin.economy().wcoin(p)) : "")));
            case "eco" -> eco(sender, a);
            case "kasa" -> kasa(sender, a);
            case "wartest" -> wartest(sender, a);
            case "bolge", "bolgesec", "region" -> region(sender, a);
            case "teslim", "deliver" -> deliver(sender, a, false);
            case "give" -> {
                if (a.length >= 1 && (a[0].equalsIgnoreCase("money") || a[0].equalsIgnoreCase("para"))) giveMoney(sender, a);
                else deliver(sender, a, false);
            }
            case "guest", "misafir" -> plugin.guests().command(sender, a);
            case "teslimkomut" -> deliver(sender, a, true);
            case "spawner" -> deliver(sender, a, false, true);
            case "tspawner", "surespawner" -> timedSpawner(sender, a);
            case "shared", "ortak" -> sharedItem(sender, a);
            case "admin", "panel" -> player(sender, p -> plugin.admin().open(p));
            case "rebirth", "yenidendogus" -> player(sender, p -> plugin.professions().rebirth(p, a));
            default -> { return false; }
        }
        return true;
    }

    /** /st bolge [oyuncu] -> bolge secim menusu. Oyuncu adi sadece konsoldan / yetkiliden (NPC komutu: stowny bolge {player}). */
    private void region(CommandSender s, String[] a) {
        if (a.length >= 1) {
            if (s instanceof Player && !s.hasPermission("stowny.admin")) { Msg.send(s, "<red>Yetkin yok."); return; }
            Player target = Bukkit.getPlayerExact(a[0]);
            if (target == null) { Msg.send(s, "<red>Oyuncu çevrimiçi değil: <white>" + Msg.esc(a[0])); return; }
            plugin.menus().openRegions(target);
            return;
        }
        player(s, p -> plugin.menus().openRegions(p));
    }

    /**
     * Magaza teslimati (Towny dunyasina girince teslim):
     *   /stowny teslim <oyuncu> <MATERIAL> [adet] [carpan]
     *   /stowny teslimkomut <oyuncu> <komut...>   (%player% = oyuncu adi)
     */
    /** /stowny shared <oyuncu> <MATERYAL> [adet] : her dunyada oyuncuyla kalan esya verir (BattlePass odulleri icin). */
    private void sharedItem(CommandSender s, String[] a) {
        if (!s.hasPermission("stowny.admin")) { Msg.send(s, "<red>Yetkin yok."); return; }
        if (a.length < 2) { Msg.send(s, "<yellow>Kullanım: /stowny shared <oyuncu> <materyal> [adet]"); return; }
        Player t = Bukkit.getPlayerExact(a[0]);
        if (t == null) { Msg.send(s, "<red>Oyuncu çevrimiçi değil."); return; }
        Material m = Material.matchMaterial(a[1]);
        if (m == null || !m.isItem() || m.isAir()) { Msg.send(s, "<red>Geçersiz materyal: " + Msg.esc(a[1])); return; }
        int amt = 1;
        if (a.length >= 3) { try { amt = Integer.parseInt(a[2]); } catch (NumberFormatException e) { Msg.send(s, "<red>Geçersiz adet."); return; } }
        amt = Math.max(1, Math.min(amt, 100000));
        while (amt > 0) {
            int n = Math.min(amt, m.getMaxStackSize());
            ItemStack it = new ItemStack(m, n);
            var meta = it.getItemMeta();
            if (meta != null) {
                meta.getPersistentDataContainer().set(com.stowny.managers.InventoryManager.SHARED_ID,
                        org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
                it.setItemMeta(meta);
            }
            for (ItemStack left : t.getInventory().addItem(it).values())
                t.getWorld().dropItem(t.getLocation(), left);
            amt -= n;
        }
    }

    private void deliver(CommandSender s, String[] a, boolean command) {
        deliver(s, a, command, false);
    }

    private void deliver(CommandSender s, String[] a, boolean command, boolean spawnerMode) {
        if (s instanceof Player && !s.hasPermission("stowny.admin")) { Msg.send(s, "<red>Yetkin yok."); return; }
        if (a.length < 2) {
            Msg.send(s, command
                    ? "<yellow>Kullanım: <white>/stowny teslimkomut <oyuncu> <komut...>"
                    : "<yellow>Kullanım: <white>/stowny give <oyuncu> <MATERIAL> [adet] [çarpan]");
            return;
        }
        org.bukkit.OfflinePlayer target = Bukkit.getPlayerExact(a[0]);
        if (target == null) {
            target = Bukkit.getOfflinePlayer(a[0]);
            if (!target.hasPlayedBefore()) { Msg.send(s, "<red>Oyuncu bulunamadı: <white>" + Msg.esc(a[0])); return; }
        }
        String entry;
        if (command) {
            entry = com.stowny.managers.DeliveryManager.commandEntry(String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length)));
        } else {
            boolean spawner = spawnerMode || a[1].toLowerCase(Locale.ROOT).endsWith("_spawner");
            Material m = null;
            org.bukkit.entity.EntityType et = null;
            if (spawner) {
                et = com.stowny.managers.DeliveryManager.parseEntity(a[1]);
                if (et == null) { Msg.send(s, "<red>Geçersiz yaratık: <white>" + Msg.esc(a[1])); return; }
            } else {
                m = Material.matchMaterial(a[1]);
                if (m == null || !m.isItem()) { Msg.send(s, "<red>Geçersiz eşya: <white>" + Msg.esc(a[1])); return; }
            }
            long amount = 1, mult = 1;
            try {
                if (a.length >= 3) amount = Long.parseLong(a[2]);
                if (a.length >= 4) mult = Long.parseLong(a[3]);
            } catch (NumberFormatException e) { Msg.send(s, "<red>Adet/çarpan sayı olmalı."); return; }
            if (amount <= 0 || mult <= 0) { Msg.send(s, "<red>Adet/çarpan 0'dan büyük olmalı."); return; }
            int total = com.stowny.managers.DeliveryManager.clampTotal(amount * mult);
            entry = spawner
                    ? com.stowny.managers.DeliveryManager.spawnerEntry(et, total)
                    : com.stowny.managers.DeliveryManager.itemEntry(m, total);
        }
        boolean now = plugin.deliveries().submit(target, entry);
        Msg.send(s, now ? "<green>Teslim edildi." : "<yellow>Oyuncu Towny dünyasında değil, girince teslim edilecek.");
    }

    /** /stowny tspawner <oyuncu> <yaratik> <adet> [dakika_carpani]  -> sure = adet * carpan (varsayilan 5 dk). */
    private void timedSpawner(CommandSender s, String[] a) {
        if (s instanceof Player && !s.hasPermission("stowny.admin")) { Msg.send(s, "<red>Yetkin yok."); return; }
        if (a.length < 3) {
            Msg.send(s, "<yellow>Kullanım: <white>/stowny tspawner <oyuncu> <yaratık> <adet> [dk_çarpanı]");
            return;
        }
        org.bukkit.OfflinePlayer target = Bukkit.getPlayerExact(a[0]);
        if (target == null) {
            target = Bukkit.getOfflinePlayer(a[0]);
            if (!target.hasPlayedBefore()) { Msg.send(s, "<red>Oyuncu bulunamadı: <white>" + Msg.esc(a[0])); return; }
        }
        org.bukkit.entity.EntityType et = com.stowny.managers.DeliveryManager.parseEntity(a[1]);
        if (et == null) { Msg.send(s, "<red>Geçersiz yaratık: <white>" + Msg.esc(a[1])); return; }
        long units, per = plugin.getConfig().getLong("timed-spawner.minutes-per-unit", 5);
        try {
            units = Long.parseLong(a[2]);
            if (a.length >= 4) per = Long.parseLong(a[3]);
        } catch (NumberFormatException e) { Msg.send(s, "<red>Adet/çarpan sayı olmalı."); return; }
        if (units <= 0 || per <= 0) { Msg.send(s, "<red>Adet/çarpan 0'dan büyük olmalı."); return; }
        int minutes = (int) Math.min(plugin.timedSpawners().maxMinutes(), units * per);
        boolean now = plugin.deliveries().submit(target, com.stowny.managers.DeliveryManager.timedEntry(et, minutes));
        Msg.send(s, (now ? "<green>Teslim edildi" : "<yellow>Towny'ye girince teslim edilecek")
                + "<gray> (" + com.stowny.managers.TimedSpawnerManager.fmt(minutes) + ").");
    }

    /** /st give money <miktar> <KasabaAdi> -> kasabanin sahibine (belediye baskani) para bagisi. */
    private void giveMoney(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) {
            Msg.send(s, "<red>Bu komut sadece oyuncular içindir.");
            return;
        }
        if (a.length < 3) {
            Msg.send(p, "<yellow>Kullanım: <white>/st give money <miktar> <KasabaAdı>");
            return;
        }
        double amount;
        try {
            amount = Double.parseDouble(a[1].replace(',', '.'));
        } catch (NumberFormatException e) {
            Msg.send(p, "<red>Miktar bir sayı olmalı.");
            return;
        }
        if (Double.isNaN(amount) || Double.isInfinite(amount) || amount > 1_000_000_000_000.0) {
            Msg.send(p, "<red>Geçersiz miktar.");
            return;
        }
        amount = Math.round(amount * 100.0) / 100.0;
        double min = Math.max(0.01, plugin.getConfig().getDouble("donate.min-amount", 1));
        if (amount < min) {
            Msg.send(p, "<red>En az <white>" + plugin.economy().format(min) + "<red> gönderebilirsin.");
            return;
        }
        Town t = plugin.data().getTown(a[2]);
        if (t == null) {
            Msg.send(p, "<red>Kasaba bulunamadı: <white>" + Msg.esc(a[2]));
            return;
        }
        if (t.mayor.equals(p.getUniqueId())) {
            Msg.send(p, "<red>Kendi kasabana bağış yapamazsın. <gray>Kasaba kasasına para yatırmak için: <white>/st deposit <miktar>");
            return;
        }
        if (!plugin.economy().has(p, amount) || !plugin.economy().withdraw(p, amount)) {
            Msg.send(p, "<red>Yetersiz bakiye. <gray>Bakiyen: <white>" + plugin.economy().format(plugin.economy().balance(p.getUniqueId())));
            return;
        }
        OfflinePlayer mayor = Bukkit.getOfflinePlayer(t.mayor);
        plugin.economy().deposit(mayor, amount);

        String money = plugin.economy().format(amount);
        String mayorName = mayor.getName() != null ? mayor.getName() : "kasaba sahibi";
        Msg.send(p, "<green>✔ <white>" + money + "<green> bağışın <yellow>" + Msg.esc(t.name) + "<green> kasabasının sahibi <white>"
                + Msg.esc(mayorName) + "<green> kişisine gönderildi.");
        plugin.notices().send(t.mayor, "<gold><bold>💰 Bağış <gray>» <yellow>" + Msg.esc(p.getName()) + "<gray> sana <green>" + money
                + "<gray> gönderdi. <dark_gray>(" + Msg.esc(t.name) + ")");
        plugin.getLogger().info("Bagis: " + p.getName() + " -> " + mayorName + " (" + t.name + ") " + amount);
    }

    private interface PlayerAction { void run(Player p); }

    private void player(CommandSender s, PlayerAction act) {
        if (s instanceof Player p) act.run(p);
        else s.sendMessage("Sadece oyuncular kullanabilir.");
    }

    // ------------------------------------------------ SAVAS ------------------------------------------------
    private void war(CommandSender s, String[] a) {
        if (a.length >= 1 && a[0].equalsIgnoreCase("durum")) {
            player(s, p -> {
                Town t = plugin.data().getTownOfPlayer(p.getUniqueId());
                War w = t == null ? null : plugin.wars().warOf(t.name);
                if (w == null) { Msg.send(p, "<gray>Savaş durumu: <white>Yok"); return; }
                Msg.send(p, "<red>⚔ <white>" + Msg.esc(w.attacker) + " <gray>vs <white>" + Msg.esc(w.defender)
                        + (w.active ? " <green>(AKTİF)" : " <yellow>(Hazırlık: " + Msg.time(w.startAt - System.currentTimeMillis()) + ")"));
            });
            return;
        }
        if (a.length >= 2 && a[0].equalsIgnoreCase("bitir")) {
            if (!s.hasPermission("stowny.admin")) { Msg.send(s, "<red>Yetkin yok."); return; }
            Msg.send(s, plugin.wars().cancel(a[1]) ? "<green>Savaş sonlandırıldı." : "<red>Bu kasabanın savaşı yok.");
            return;
        }
        if (a.length < 1) {
            Msg.send(s, "<yellow>Kullanım: <white>/st war <oyuncu> <gray>| <white>/st war durum");
            return;
        }
        player(s, p -> {
            OfflinePlayer target = Bukkit.getOfflinePlayer(a[0]);
            Town tt = plugin.data().getTownOfPlayer(target.getUniqueId());
            if (tt == null) { Msg.send(p, "<red>Bu oyuncu bir kasabada değil."); return; }
            String err = plugin.wars().declare(p, tt);
            if (err != null) Msg.send(p, "<red>" + err);
        });
    }

    // ------------------------------------------------ GUNLUK XP ------------------------------------------------
    public void daily(Player p) {
        PlayerData d = plugin.players().get(p.getUniqueId());
        long now = System.currentTimeMillis();
        long wait = 24L * 3600_000L - (now - d.lastDaily);
        if (wait > 0) {
            Msg.send(p, "<red>Günlük XP için <white>" + Msg.time(wait) + "<red> beklemelisin.");
            return;
        }
        long xp = plugin.getConfig().getLong("levels.daily-xp", 100) + d.level;
        d.lastDaily = now;
        plugin.levels().addXp(p.getUniqueId(), xp);
        plugin.players().markDirty();
        Msg.send(p, "<green>Günlük seviye XP'si alındı: <aqua>+" + xp + " XP");
    }

    // ------------------------------------------------ SELL ------------------------------------------------
    private void sell(Player p, String[] a, boolean towny) {
        if (a.length == 0) {
            String c = towny ? "/st sell" : "/sell";
            Msg.send(p, "<yellow>Kullanım: <white>" + c + " hand [miktar] <gray>| <white>" + c + " inventory");
            return;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "hand", "el" -> {
                int n = 0;
                if (a.length > 1) {
                    try { n = Integer.parseInt(a[1]); } catch (NumberFormatException e) { Msg.send(p, "<red>Geçersiz miktar."); return; }
                    if (n <= 0) { Msg.send(p, "<red>Geçersiz miktar."); return; }
                }
                plugin.sell().sellHand(p, n, towny);
            }
            case "inventory", "inv", "envanter", "all" -> plugin.sell().sellInventory(p, towny);
            default -> Msg.send(p, "<red>Bilinmeyen seçenek.");
        }
    }

    // ------------------------------------------------ MARKET ------------------------------------------------
    private void market(CommandSender s, String[] a) {
        if (a.length >= 1 && s.hasPermission("stowny.admin")) {
            String act = a[0].toLowerCase(Locale.ROOT);
            if (act.equals("add") && a.length >= 4 && s instanceof Player p) {
                ItemStack hand = p.getInventory().getItemInMainHand();
                if (Items.empty(hand)) { Msg.send(p, "<red>İkon olarak elinde bir eşya tut."); return; }
                try {
                    MarketManager.Entry e = new MarketManager.Entry();
                    e.id = a[1].toLowerCase(Locale.ROOT);
                    e.price = Double.parseDouble(a[2]);
                    e.icon = hand.getType();
                    e.name = "<yellow>" + a[1];
                    e.commands.add(String.join(" ", Arrays.copyOfRange(a, 3, a.length)));
                    plugin.market().entries().put(e.id, e);
                    plugin.market().save();
                    Msg.send(p, "<green>Market ürünü eklendi: " + e.id + " <gray>(adı/lore için market.yml'i düzenle)");
                } catch (NumberFormatException ex) { Msg.send(p, "<red>Geçersiz fiyat."); }
                return;
            }
            if (act.equals("remove") && a.length >= 2) {
                Msg.send(s, plugin.market().entries().remove(a[1].toLowerCase(Locale.ROOT)) != null ? "<green>Silindi." : "<red>Bulunamadı.");
                plugin.market().save();
                return;
            }
            if (act.equals("reload")) { plugin.market().load(); Msg.send(s, "<green>Market yenilendi."); return; }
            if (act.equals("add") || act.equals("remove")) {
                Msg.send(s, "<yellow>Kullanım: <white>/st market add <id> <fiyat> <komut...> <gray>| <white>/st market remove <id>");
                return;
            }
        }
        player(s, p -> plugin.menus().openMarket(p, 0));
    }

    // ------------------------------------------------ SANDIK MAGAZASI ------------------------------------------------
    private void shop(CommandSender s, String[] a) {
        player(s, p -> {
            Block target = p.getTargetBlockExact(6);
            ShopManager.Shop looked = target == null ? null : plugin.shops().shopAt(target);
            if (a.length == 0) {
                if (looked != null && plugin.shops().canManage(p, looked)) { plugin.menus().openShopSetup(p, looked, -1); return; }
                Msg.send(p, "<yellow>Mağaza: <white>/st shop create [isim] <gray>(sandığa bak) → ayar menüsü açılır");
                Msg.send(p, "<white>/st shop ad <isim> <gray>| <white>/st shop remove <gray>| <white>/st shop list");
                return;
            }
            switch (a[0].toLowerCase(Locale.ROOT)) {
                case "create" -> {
                    if (target == null) { Msg.send(p, "<red>Bir sandığa bak."); return; }
                    ShopManager.Shop[] out = new ShopManager.Shop[1];
                    String name = a.length > 1 ? String.join(" ", Arrays.copyOfRange(a, 1, a.length)) : null;
                    String err = plugin.shops().create(p, target, name, out);
                    if (err != null) { Msg.send(p, "<red>" + err); return; }
                    Msg.send(p, "<green>Mağaza oluşturuldu! Ürün eklemek için envanterindeki eşyalara tıkla.");
                    plugin.menus().openShopSetup(p, out[0], -1);
                }
                case "ad", "isim", "name" -> {
                    if (looked == null || !plugin.shops().canManage(p, looked) || a.length < 2) { Msg.send(p, "<red>Kendi mağaza sandığına bak: /st shop ad <isim>"); return; }
                    looked.name = String.join(" ", Arrays.copyOfRange(a, 1, a.length));
                    plugin.shops().save();
                    Msg.send(p, "<green>Mağaza adı: <white>" + Msg.esc(looked.name));
                }
                case "remove" -> {
                    if (looked == null || !plugin.shops().canManage(p, looked)) { Msg.send(p, "<red>Kendi mağaza sandığına bakmalısın."); return; }
                    plugin.shops().remove(looked);
                    Msg.send(p, "<yellow>Mağaza kaldırıldı.");
                }
                case "list" -> {
                    int n = 0;
                    for (ShopManager.Shop sh : plugin.shops().all()) {
                        if (!sh.owner.equals(p.getUniqueId())) continue;
                        Msg.send(p, "<gray>- <white>" + Msg.esc(sh.name) + " <gray>(" + sh.products.size() + " ürün, " + sh.sales + " satış) <dark_gray>" + sh.locs.get(0));
                        n++;
                    }
                    if (n == 0) Msg.send(p, "<gray>Mağazan yok.");
                }
                default -> Msg.send(p, "<red>Bilinmeyen seçenek.");
            }
        });
    }

    // ------------------------------------------------ TEST SAVASI (gecici) ------------------------------------------------
    private void wartest(CommandSender s, String[] a) {
        if (!s.hasPermission("stowny.admin")) { Msg.send(s, "<red>Yetkin yok."); return; }
        if (a.length < 1) { Msg.send(s, "<yellow>Kullanım: <white>/st wartest <oyuncu> <gray>(hazırlık beklemeden savaş başlatır)"); return; }
        player(s, p -> {
            Town tt = plugin.data().getTownOfPlayer(Bukkit.getOfflinePlayer(a[0]).getUniqueId());
            if (tt == null) { Msg.send(p, "<red>Bu oyuncu bir kasabada değil."); return; }
            String err = plugin.wars().declareTest(p, tt);
            Msg.send(p, err == null ? "<green>Test savaşı başladı. Bitirmek için /st war bitir <kasaba>" : "<red>" + err);
        });
    }

    // ------------------------------------------------ SEVIYE ODULLERI (admin) ------------------------------------------------
    private void odul(CommandSender s, String[] a) {
        if (!s.hasPermission("stowny.admin")) { Msg.send(s, "<red>Yetkin yok."); return; }
        if (a.length < 1) {
            Msg.send(s, "<yellow>/st odul para <seviye> <miktar> <gray>| <white>esya <seviye> <gray>(eldeki) | <white>komut <seviye> <komut...>");
            Msg.send(s, "<yellow>/st odul aciklama <seviye> <yazı> <gray>| <white>sil <seviye> <gray>| <white>reload");
            return;
        }
        String act = a[0].toLowerCase(Locale.ROOT);
        if (act.equals("reload")) { plugin.levels().load(); Msg.send(s, "<green>levels.yml yenilendi."); return; }
        if (a.length < 2) { Msg.send(s, "<red>Seviye belirt."); return; }
        int lvl;
        try { lvl = Integer.parseInt(a[1]); } catch (NumberFormatException e) { Msg.send(s, "<red>Geçersiz seviye."); return; }
        if (lvl < 1 || lvl > LevelManager.MAX) { Msg.send(s, "<red>Seviye 1-" + LevelManager.MAX + " arası olmalı."); return; }
        var map = plugin.levels().rewards();
        if (act.equals("sil")) {
            map.remove(lvl);
            plugin.levels().save();
            Msg.send(s, "<yellow>Seviye " + lvl + " ödülü silindi.");
            return;
        }
        LevelManager.Reward r = map.computeIfAbsent(lvl, k -> new LevelManager.Reward());
        switch (act) {
            case "para" -> {
                if (a.length < 3) { Msg.send(s, "<red>Miktar gerekli."); return; }
                try { r.money = Double.parseDouble(a[2]); } catch (NumberFormatException e) { Msg.send(s, "<red>Geçersiz miktar."); return; }
            }
            case "esya" -> {
                if (!(s instanceof Player p) || Items.empty(p.getInventory().getItemInMainHand())) { Msg.send(s, "<red>Elinde eşya tutmalısın."); return; }
                r.items.add(Items.encode(p.getInventory().getItemInMainHand()));
            }
            case "komut" -> {
                if (a.length < 3) { Msg.send(s, "<red>Komut gerekli (%player% = oyuncu)."); return; }
                r.commands.add(String.join(" ", Arrays.copyOfRange(a, 2, a.length)));
            }
            case "aciklama" -> r.description = a.length < 3 ? "" : String.join(" ", Arrays.copyOfRange(a, 2, a.length));
            default -> { Msg.send(s, "<red>Bilinmeyen seçenek."); return; }
        }
        plugin.levels().save();
        Msg.send(s, "<green>Seviye " + lvl + " ödülü güncellendi.");
    }

    // ------------------------------------------------ PARA ------------------------------------------------
    private void pay(CommandSender s, String[] a) {
        player(s, p -> {
            if (a.length < 2) { Msg.send(p, "<yellow>Kullanım: <white>/st pay <oyuncu> <miktar>"); return; }
            Player t = Bukkit.getPlayerExact(a[0]);
            if (t == null || t.equals(p)) { Msg.send(p, "<red>Oyuncu bulunamadı."); return; }
            double amt;
            try { amt = Double.parseDouble(a[1]); } catch (NumberFormatException e) { Msg.send(p, "<red>Geçersiz miktar."); return; }
            if (amt <= 0 || !plugin.economy().withdraw(p, amt)) { Msg.send(p, "<red>Yetersiz bakiye veya geçersiz miktar."); return; }
            plugin.economy().deposit(t, amt);
            Msg.send(p, "<green>" + t.getName() + " oyuncusuna " + plugin.economy().format(amt) + " gönderdin.");
            Msg.send(t, "<green>" + p.getName() + " sana " + plugin.economy().format(amt) + " gönderdi.");
        });
    }

    private void eco(CommandSender s, String[] a) {
        if (!s.hasPermission("stowny.admin")) { Msg.send(s, "<red>Yetkin yok."); return; }
        if (a.length < 3) { Msg.send(s, "<yellow>/st eco give|take|set <oyuncu> <miktar>"); return; }
        OfflinePlayer t = Bukkit.getOfflinePlayer(a[1]);
        double amt;
        try { amt = Double.parseDouble(a[2]); } catch (NumberFormatException e) { Msg.send(s, "<red>Geçersiz miktar."); return; }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "give" -> plugin.economy().deposit(t, amt);
            case "take" -> plugin.economy().withdraw(t, amt);
            case "set" -> plugin.economy().set(t, amt);
            default -> { Msg.send(s, "<red>give|take|set"); return; }
        }
        Msg.send(s, "<green>Tamam. Yeni bakiye: " + plugin.economy().format(plugin.economy().balance(t.getUniqueId())));
    }

    /** Eldeki esyayi "kasa esyasi" olarak isaretler (Towny'ye gecebilir). */
    private void kasa(CommandSender s, String[] a) {
        if (!s.hasPermission("stowny.admin")) { Msg.send(s, "<red>Yetkin yok."); return; }
        player(s, p -> {
            ItemStack hand = p.getInventory().getItemInMainHand();
            if (Items.empty(hand)) { Msg.send(p, "<red>Elinde eşya tut."); return; }
            p.getInventory().setItemInMainHand(plugin.inventories().tag(hand.clone()));
            Msg.send(p, "<green>Eşya kasa eşyası olarak işaretlendi (Towny'ye geçebilir).");
        });
    }

    // ------------------------------------------------ TAB ------------------------------------------------
    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!command.getName().equalsIgnoreCase("stowny")) return out;
        if (args.length == 1) {
            List<String> all = new ArrayList<>(List.of("create", "confirm", "accept", "deny", "invite", "leave", "kick", "assistant",
                    "claim", "unclaim", "pvp", "delete", "border", "town", "land", "deposit", "withdraw", "tax", "info", "list",
                    "spawn", "setspawn", "rename", "scoreboard", "reload"));
            all.addAll(SUBS);
            for (String s : all) if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
        } else if (args.length == 2) {
            List<String> opts = switch (args[0].toLowerCase(Locale.ROOT)) {
                case "sell" -> List.of("hand", "inventory");
                case "shop" -> List.of("create", "ad", "remove", "list");
                case "war" -> List.of("durum", "bitir");
                case "odul" -> List.of("para", "esya", "komut", "aciklama", "sil", "reload");
                case "market" -> List.of("add", "remove", "reload");
                case "eco" -> List.of("give", "take", "set");
                case "give" -> List.of("money");
                case "rebirth" -> List.of("madenci", "oduncu", "ciftci", "confirm");
                case "guest", "misafir" -> {
                    List<String> l = new ArrayList<>(List.of("confirm", "reject", "past", "touch", "list", "kick"));
                    for (Town t : plugin.data().allTowns().values()) l.add(t.name);
                    yield l;
                }
                default -> List.of();
            };
            for (String s : opts) if (s.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(s);
            if (args[0].equalsIgnoreCase("war") || args[0].equalsIgnoreCase("pay")) {
                for (Player p : Bukkit.getOnlinePlayers()) if (p.getName().toLowerCase().startsWith(args[1].toLowerCase())) out.add(p.getName());
            }
        } else if (args.length == 3) {
            String a0 = args[0].toLowerCase(Locale.ROOT), a1 = args[1].toLowerCase(Locale.ROOT);
            if ((a0.equals("guest") || a0.equals("misafir")) && (a1.equals("confirm") || a1.equals("reject") || a1.equals("kick"))) {
                for (Player p : Bukkit.getOnlinePlayers()) if (p.getName().toLowerCase().startsWith(args[2].toLowerCase())) out.add(p.getName());
            } else if ((a0.equals("guest") || a0.equals("misafir")) && a1.equals("touch")) {
                if ("clear".startsWith(args[2].toLowerCase())) out.add("clear");
            } else if (a0.equals("guest") || a0.equals("misafir")) {
                for (String d : List.of("1", "3", "7", "14")) if (d.startsWith(args[2])) out.add(d);
            }
        } else if (args.length == 4 && args[0].equalsIgnoreCase("give") && args[1].equalsIgnoreCase("money")) {
            for (Town t : plugin.data().allTowns().values()) if (t.name.toLowerCase().startsWith(args[3].toLowerCase())) out.add(t.name);
        }
        return out;
    }
}
