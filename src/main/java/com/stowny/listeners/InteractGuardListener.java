package com.stowny.listeners;

import com.stowny.STowny;
import com.stowny.managers.GuestManager;
import com.stowny.model.ChunkPos;
import com.stowny.model.Town;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketEntityEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Claimli arazide ETKILESIM korumasi: kapi, sandik, dugme, kopru, koylu, zirh askisi, cerceve, arac, hayvan vb.
 * Sadece kasaba sakinleri / yetkili kisiler kullanabilir. Misafirler kapi, gecit ve yatagi kullanabilir,
 * kasaba sahibinin "dokundugu" nesne ve varliklari da acabilir (/st guest touch).
 * Kapatmak icin: config.yml -> interact-guard.enabled: false
 */
public class InteractGuardListener implements Listener {

    private final STowny plugin;
    private final Map<UUID, Long> lastMsg = new HashMap<>();

    public InteractGuardListener(STowny plugin) {
        this.plugin = plugin;
    }

    // ----------------------------- yardimcilar -----------------------------

    private boolean enabled() {
        return plugin.getConfig().getBoolean("interact-guard.enabled", true);
    }

    private boolean bypass(Player p) {
        return !plugin.getConfig().getBoolean("protection.enabled", true) || p.isOp() || p.hasPermission("stowny.admin");
    }

    private Town ownerTown(Location l) {
        if (l == null || l.getWorld() == null) return null;
        String owner = plugin.data().getClaimOwner(new ChunkPos(l.getWorld().getName(), l.getBlockX() >> 4, l.getBlockZ() >> 4));
        return owner == null ? null : plugin.data().getTown(owner);
    }

    /** Kasaba sakini / yetkili: kapi, kopru, kullanisli nesne ve varliklari kullanabilir. */
    private boolean isMember(Town t, UUID id) {
        return t.isResident(id) || t.canBreak(id) || t.canPlace(id);
    }

    /** Arazi degistiren esyalari (kova, kazma-balta, cakmak vb.) kullanabilir mi? */
    private boolean canModify(Town t, UUID id) {
        return t.canBreak(id) || t.canPlace(id);
    }

    private void deny(Player p, Town t) {
        long now = System.currentTimeMillis();
        Long last = lastMsg.get(p.getUniqueId());
        if (last != null && now - last < 1500L) return;
        lastMsg.put(p.getUniqueId(), now);
        p.sendMessage(plugin.lang().get("protection-denied", "%town%", t.name));
    }

    private static boolean doorLike(Material m) {
        String n = m.name();
        return n.endsWith("_DOOR") || n.endsWith("_TRAPDOOR") || n.endsWith("_FENCE_GATE") || n.endsWith("_BED");
    }

    /** Material#isInteractable() eksiksiz degil; bilinen etkilesimli bloklar ad ile de taninir. */
    private static final java.util.Set<String> KNOWN_INTERACTABLE = java.util.Set.of(
            "CHEST", "TRAPPED_CHEST", "ENDER_CHEST", "BARREL", "FURNACE", "BLAST_FURNACE", "SMOKER", "HOPPER", "DISPENSER",
            "DROPPER", "BREWING_STAND", "CRAFTER", "CRAFTING_TABLE", "ANVIL", "CHIPPED_ANVIL", "DAMAGED_ANVIL",
            "ENCHANTING_TABLE", "GRINDSTONE", "LOOM", "CARTOGRAPHY_TABLE", "SMITHING_TABLE", "STONECUTTER", "BEACON",
            "LEVER", "REPEATER", "COMPARATOR", "DAYLIGHT_DETECTOR", "COMPOSTER", "CAULDRON", "WATER_CAULDRON",
            "LAVA_CAULDRON", "POWDER_SNOW_CAULDRON", "CAMPFIRE", "SOUL_CAMPFIRE", "RESPAWN_ANCHOR", "FLOWER_POT",
            "COMMAND_BLOCK", "CHAIN_COMMAND_BLOCK", "REPEATING_COMMAND_BLOCK", "STRUCTURE_BLOCK", "JIGSAW",
            "SPAWNER", "TRIAL_SPAWNER", "VAULT", "DECORATED_POT", "CHISELED_BOOKSHELF", "BEEHIVE", "BEE_NEST", "TNT",
            "DRAGON_EGG", "END_PORTAL_FRAME", "SWEET_BERRY_BUSH", "CAKE", "NOTE_BLOCK", "JUKEBOX", "LECTERN", "BELL");

    @SuppressWarnings("deprecation")
    private static boolean interactable(Material m) {
        String n = m.name();
        if (KNOWN_INTERACTABLE.contains(n)) return true;
        if (n.endsWith("_BUTTON") || n.endsWith("SHULKER_BOX") || n.endsWith("_SIGN") || n.endsWith("_HANGING_SIGN")
                || n.endsWith("CANDLE") || n.endsWith("CANDLE_CAKE") || n.startsWith("POTTED_")) {
            return true;
        }
        return m.isInteractable();
    }

    /** Elde tutulunca arazi degistiren esyalar (kova olaylari ayri dinlenir). */
    private static boolean modifierItem(Material m) {
        String n = m.name();
        if (n.endsWith("_HOE") || n.endsWith("_AXE") || n.endsWith("_SHOVEL") || n.endsWith("_BOAT") || n.endsWith("_RAFT")
                || n.endsWith("MINECART")) {
            return true;
        }
        return switch (n) {
            case "FLINT_AND_STEEL", "FIRE_CHARGE", "BONE_MEAL", "SHEARS", "BRUSH", "HONEYCOMB", "INK_SAC", "GLOW_INK_SAC",
                 "ARMOR_STAND", "ITEM_FRAME", "GLOW_ITEM_FRAME", "PAINTING", "END_CRYSTAL", "ENDER_EYE", "LEAD" -> true;
            default -> false;
        };
    }

    private boolean allowedEntity(Player p, Town t, Entity en) {
        UUID id = p.getUniqueId();
        if (isMember(t, id)) return true;
        if (en instanceof Enemy) return true;
        if (en instanceof Tameable tm && tm.isTamed() && tm.getOwner() != null && tm.getOwner().getUniqueId().equals(id)) return true;
        return plugin.guests().isGuest(id, t) && plugin.guests().isTouched(t, en);
    }

    private static Player shooter(Entity damager) {
        if (damager instanceof Player pl) return pl;
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Player pl) return pl;
        return null;
    }

    // ----------------------------- blok etkilesimi -----------------------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (!enabled()) return;
        Block b = e.getClickedBlock();
        if (b == null) return;
        Player p = e.getPlayer();
        Action act = e.getAction();
        Material m = b.getType();
        GuestManager guests = plugin.guests();

        // Kasaba sahibi "dokunma modunda": tikladigi nesne misafirlere acilir / kapatilir
        if (act == Action.RIGHT_CLICK_BLOCK && guests.inTouchMode(p)) {
            boolean door = doorLike(m);
            if (door || interactable(m)) {
                e.setCancelled(true);
                if (e.getHand() == EquipmentSlot.HAND) {
                    guests.touchBlock(p, b, door, plugin.shops().shopAt(b) != null);
                }
                return;
            }
        }

        Town t = ownerTown(b.getLocation());
        if (t == null || bypass(p)) return;
        UUID id = p.getUniqueId();

        if (act == Action.PHYSICAL) {
            physical(e, p, t, m);
            return;
        }
        if (act != Action.RIGHT_CLICK_BLOCK) return;
        if (plugin.shops().shopAt(b) != null) return; // magaza sandigini ShopManager yonetir

        boolean door = doorLike(m);
        if (door || interactable(m)) {
            boolean container = !door && b.getState(false) instanceof Container;
            boolean allowed = container ? t.canBreak(id) : isMember(t, id);
            if (!allowed && guests.isGuest(id, t)) {
                allowed = door || guests.isTouched(t, b);
            }
            if (!allowed) {
                e.setUseInteractedBlock(Event.Result.DENY);
                deny(p, t);
            }
        }

        ItemStack it = e.getItem();
        if (it != null && modifierItem(it.getType()) && !canModify(t, id)) {
            e.setCancelled(true);
            deny(p, t);
        }
    }

    private void physical(PlayerInteractEvent e, Player p, Town t, Material m) {
        String n = m.name();
        boolean plate = n.endsWith("_PRESSURE_PLATE") || n.equals("TRIPWIRE");
        boolean crop = n.equals("FARMLAND") || n.equals("TURTLE_EGG") || n.equals("SNIFFER_EGG");
        if (!plate && !crop) return;
        UUID id = p.getUniqueId();
        if (isMember(t, id)) return;
        if (plate && plugin.guests().isGuest(id, t)) return;
        e.setCancelled(true);
    }

    // ----------------------------- varlik etkilesimi -----------------------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntity(PlayerInteractEntityEvent e) {
        if (!enabled()) return;
        Player p = e.getPlayer();
        Entity en = e.getRightClicked();
        if (en instanceof Player) return;
        GuestManager guests = plugin.guests();
        if (guests.inTouchMode(p)) {
            e.setCancelled(true);
            if (e.getHand() == EquipmentSlot.HAND) guests.touchEntity(p, en);
            return;
        }
        if (e.isCancelled()) return;
        Town t = ownerTown(en.getLocation());
        if (t == null || bypass(p)) return;
        if (!allowedEntity(p, t, en)) {
            e.setCancelled(true);
            deny(p, t);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) {
        if (!enabled()) return;
        Player p = e.getPlayer();
        Entity as = e.getRightClicked();
        if (plugin.guests().inTouchMode(p)) {
            e.setCancelled(true);
            return;
        }
        Town t = ownerTown(as.getLocation());
        if (t == null || bypass(p)) return;
        if (!allowedEntity(p, t, as)) {
            e.setCancelled(true);
            deny(p, t);
        }
    }

    /** Hayvan, koylu, zirh askisi, cerceve vb. varliklara vurma (dusmanlar serbest, savasta serbest). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!enabled()) return;
        Entity victim = e.getEntity();
        if (victim instanceof Player || victim instanceof Enemy) return;
        Player p = shooter(e.getDamager());
        if (p == null) return;
        Town t = ownerTown(victim.getLocation());
        if (t == null || bypass(p)) return;
        if (isMember(t, p.getUniqueId()) || plugin.wars().isEnemyAttack(p, t)) return;
        if (victim instanceof Mob mob && p.equals(mob.getTarget())) return; // kendini savunma
        e.setCancelled(true);
        deny(p, t);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent e) {
        if (!enabled()) return;
        Player p = shooter(e.getRemover());
        if (p == null) return;
        Town t = ownerTown(e.getEntity().getLocation());
        if (t == null || bypass(p)) return;
        if (isMember(t, p.getUniqueId()) || plugin.wars().isEnemyAttack(p, t)) return;
        e.setCancelled(true);
        deny(p, t);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMount(EntityMountEvent e) {
        if (!enabled() || !(e.getEntity() instanceof Player p)) return;
        Entity mount = e.getMount();
        Town t = ownerTown(mount.getLocation());
        if (t == null || bypass(p)) return;
        if (!allowedEntity(p, t, mount)) {
            e.setCancelled(true);
            deny(p, t);
        }
    }

    // ----------------------------- kova -----------------------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent e) {
        bucket(e.getPlayer(), e.getBlock(), e);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        bucket(e.getPlayer(), e.getBlock(), e);
    }

    private void bucket(Player p, Block b, Cancellable e) {
        if (!enabled()) return;
        Town t = ownerTown(b.getLocation());
        if (t == null || bypass(p)) return;
        if (canModify(t, p.getUniqueId())) return;
        e.setCancelled(true);
        deny(p, t);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketEntity(PlayerBucketEntityEvent e) {
        if (!enabled()) return;
        Player p = e.getPlayer();
        Entity en = e.getEntity();
        Town t = ownerTown(en.getLocation());
        if (t == null || bypass(p)) return;
        if (!allowedEntity(p, t, en)) {
            e.setCancelled(true);
            deny(p, t);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lastMsg.remove(e.getPlayer().getUniqueId());
    }
}
