package com.stowny;

import com.stowny.commands.ExtraCommands;
import com.stowny.commands.SCommand;
import com.stowny.gui.GuiListener;
import com.stowny.gui.Menus;
import com.stowny.hooks.PlaceholderApiHook;
import com.stowny.listeners.DurabilityListener;
import com.stowny.listeners.InteractGuardListener;
import com.stowny.listeners.JoinListener;
import com.stowny.listeners.MobSpawnListener;
import com.stowny.listeners.ProtectionListener;
import com.stowny.listeners.StatsListener;
import com.stowny.managers.*;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class STowny extends JavaPlugin {

    private LangManager langManager;
    private SoundManager soundManager;
    private PlayerDataManager playerData;
    private EconomyManager economyManager;
    private DataManager dataManager;
    private InviteManager inviteManager;
    private SquaremapManager mapManager;
    private ScoreboardManager scoreboardManager;
    private TaxManager taxManager;
    private WorldManager worldManager;
    private BossBarManager bossBarManager;
    private BorderViewManager borderViewManager;
    private LevelManager levelManager;
    private QuestManager questManager;
    private ProfessionManager professionManager;
    private WarManager warManager;
    private SellManager sellManager;
    private MarketManager marketManager;
    private ShopManager shopManager;
    private InventoryManager inventoryManager;
    private Menus menus;
    private RegionManager regionManager;
    private CombatManager combatManager;
    private AlertManager alertManager;
    private DeliveryManager deliveryManager;
    private TimedSpawnerManager timedSpawnerManager;
    private NoticeManager noticeManager;
    private GuestManager guestManager;
    private com.stowny.gui.AdminPanel adminPanel;
    private ExtraCommands extraCommands;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.adminPanel = new com.stowny.gui.AdminPanel(this);
        this.adminPanel.loadOverrides();

        this.langManager = new LangManager(this);
        this.soundManager = new SoundManager(this);
        this.playerData = new PlayerDataManager(this);
        this.economyManager = new EconomyManager(this);
        this.dataManager = new DataManager(this);
        this.inviteManager = new InviteManager();
        this.worldManager = new WorldManager(this);
        this.levelManager = new LevelManager(this);
        this.questManager = new QuestManager(this);
        this.professionManager = new ProfessionManager(this);
        this.warManager = new WarManager(this);
        this.sellManager = new SellManager(this);
        this.marketManager = new MarketManager(this);
        this.shopManager = new ShopManager(this);
        this.inventoryManager = new InventoryManager(this);
        this.menus = new Menus(this);
        this.regionManager = new RegionManager(this);
        this.mapManager = new SquaremapManager(this);
        this.scoreboardManager = new ScoreboardManager(this);
        this.taxManager = new TaxManager(this);
        this.bossBarManager = new BossBarManager(this);
        this.borderViewManager = new BorderViewManager(this);
        this.combatManager = new CombatManager(this);
        this.alertManager = new AlertManager(this);
        this.timedSpawnerManager = new TimedSpawnerManager(this);
        this.noticeManager = new NoticeManager(this);
        this.guestManager = new GuestManager(this);
        this.deliveryManager = new DeliveryManager(this);
        this.extraCommands = new ExtraCommands(this);

        var pm = getServer().getPluginManager();
        pm.registerEvents(new ProtectionListener(this), this);
        pm.registerEvents(new JoinListener(this), this);
        pm.registerEvents(new StatsListener(this), this);
        pm.registerEvents(new DurabilityListener(this), this);
        pm.registerEvents(new MobSpawnListener(this), this);
        pm.registerEvents(combatManager, this);
        pm.registerEvents(alertManager, this);
        pm.registerEvents(deliveryManager, this);
        deliveryManager.startTask();
        pm.registerEvents(timedSpawnerManager, this);
        timedSpawnerManager.startTask();
        pm.registerEvents(noticeManager, this);
        pm.registerEvents(guestManager, this);
        guestManager.startTask();
        pm.registerEvents(new InteractGuardListener(this), this);
        pm.registerEvents(new GuiListener(), this);
        pm.registerEvents(professionManager, this);
        pm.registerEvents(warManager, this);
        pm.registerEvents(shopManager, this);
        pm.registerEvents(inventoryManager, this);

        PluginCommand st = getCommand("stowny");
        st.setExecutor(new SCommand(this));
        st.setTabCompleter(extraCommands);
        PluginCommand bolge = getCommand("bolge");
        if (bolge != null) bolge.setExecutor((sender, cmd, label, args) -> { extraCommands.handle(sender, "bolge", args); return true; });
        PluginCommand sell = getCommand("sell");
        if (sell != null) sell.setExecutor(extraCommands);

        for (var town : dataManager.allTowns().values()) {
            mapManager.refreshTown(town);
        }

        scoreboardManager.startTask();
        bossBarManager.startTask();
        borderViewManager.startTask();
        warManager.startTask();
        playerData.startTask();
        levelManager.startTask();
        mapManager.startTask();

        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new PlaceholderApiHook(this).register();
            getLogger().info("PlaceholderAPI bulundu: %stowny_...% placeholder'lari aktif.");
        }
        taxManager.startTask();

        getLogger().info("S-Towny aktif edildi.");
    }

    @Override
    public void onDisable() {
        if (bossBarManager != null) bossBarManager.shutdown();
        if (scoreboardManager != null) scoreboardManager.shutdown();
        if (warManager != null) warManager.shutdown();
        if (mapManager != null) mapManager.shutdown();
        if (shopManager != null) shopManager.save();
        if (timedSpawnerManager != null) timedSpawnerManager.save();
        if (guestManager != null) guestManager.save();
        if (noticeManager != null) noticeManager.save();
        if (playerData != null) playerData.save();
        if (dataManager != null) dataManager.save();
        getLogger().info("S-Towny devre disi birakildi.");
    }

    public TaxManager tax() { return taxManager; }
    public RegionManager regions() { return regionManager; }
    public CombatManager combat() { return combatManager; }
    public DeliveryManager deliveries() { return deliveryManager; }
    public TimedSpawnerManager timedSpawners() { return timedSpawnerManager; }
    public NoticeManager notices() { return noticeManager; }
    public GuestManager guests() { return guestManager; }
    public LangManager lang() { return langManager; }
    public SoundManager sounds() { return soundManager; }
    public PlayerDataManager players() { return playerData; }
    public EconomyManager economy() { return economyManager; }
    public DataManager data() { return dataManager; }
    public InviteManager invites() { return inviteManager; }
    public SquaremapManager map() { return mapManager; }
    public ScoreboardManager scoreboard() { return scoreboardManager; }
    public WorldManager worlds() { return worldManager; }
    public BossBarManager bossbar() { return bossBarManager; }
    public BorderViewManager borders() { return borderViewManager; }
    public LevelManager levels() { return levelManager; }
    public QuestManager quests() { return questManager; }
    public ProfessionManager professions() { return professionManager; }
    public WarManager wars() { return warManager; }
    public SellManager sell() { return sellManager; }
    public MarketManager market() { return marketManager; }
    public ShopManager shops() { return shopManager; }
    public InventoryManager inventories() { return inventoryManager; }
    public Menus menus() { return menus; }
    public com.stowny.gui.AdminPanel admin() { return adminPanel; }
    public ExtraCommands commands() { return extraCommands; }
}
