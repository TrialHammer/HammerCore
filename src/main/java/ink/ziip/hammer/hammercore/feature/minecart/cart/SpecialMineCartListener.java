package ink.ziip.hammer.hammercore.feature.minecart.cart;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.listener.BaseListener;
import ink.ziip.hammer.hammercore.api.util.Scheduler;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartStation;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartTransitManager;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartTransitTracker;
import ink.ziip.hammer.hammercore.manager.ConfigManager;
import ink.ziip.hammer.hammercore.manager.MessageManager;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Tag;
import org.bukkit.entity.Allay;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Protects the server-issued minecart across its whole lifecycle:
 *
 * <ul>
 *   <li>Blocks container storage, crafting, anvil use, hoppers, frames and
 *       dispensers so an issued cart can never be laundered into a free vanilla
 *       minecart or smuggled away before running {@code recover}.</li>
 *   <li>Prevents non-owners and mobs from hijacking or breaking live placed
 *       carts on metro tracks.</li>
 *   <li>Automatically reclaims idle unattended carts, carts left behind on
 *       logout/death/teleport, carts cleared by external plugins or void, and
 *       orphaned carts when previously unloaded chunks load back in.</li>
 * </ul>
 */
public class SpecialMineCartListener extends BaseListener {

    private static final String PERMISSION_ADMIN = "hammercore.minecart.admin";
    /** How long a right-click on a rail is remembered as "this cart is being placed". */
    private static final long PLACEMENT_TTL_MILLIS = 3000L;
    private static final long NOTICE_COOLDOWN_MILLIS = 2000L;
    private static final double TELEPORT_RECOVER_DISTANCE_SQ = 128.0D * 128.0D;

    private final Map<UUID, PendingPlacement> placements = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> lastNotice = new ConcurrentHashMap<>();

    private record PendingPlacement(String cartId, long expiresAt) {
        boolean expired() {
            return System.currentTimeMillis() > expiresAt;
        }
    }

    /**
     * Schedules an idle check on an unattended placed special minecart so empty
     * carts never block main metro lines indefinitely.
     */
    public static void scheduleIdleRecovery(Minecart cart) {
        int seconds = ConfigManager.MINECART_SPECIAL_IDLE_RECOVER_SECONDS;
        if (seconds <= 0 || !SpecialMineCart.isIssued(cart)) {
            return;
        }
        HammerCore core = HammerCore.getInstance();
        if (core == null) {
            return;
        }
        String cartId = SpecialMineCart.cartIdOf(cart);
        UUID ownerId = SpecialMineCart.ownerOf(cart);
        if (cartId == null || ownerId == null) {
            return;
        }
        Scheduler.runEntityLater(core, cart, () -> {
            if (!cart.isValid() || SpecialMineCart.isDestroyed(cart) || !cart.getPassengers().isEmpty()) {
                return;
            }
            if (!cartId.equals(SpecialMineCart.cartIdOf(cart))) {
                return;
            }
            SpecialMineCart.markDestroyed(cart);
            cart.remove();

            Player online = Bukkit.getPlayer(ownerId);
            if (online == null) {
                return;
            }
            Scheduler.runEntity(core, online, () -> {
                if (!online.isOnline()) {
                    return;
                }
                MineCartClaim current = MineCartClaims.claimOf(online);
                if (current == null || !current.owns(cartId) || !current.placed()) {
                    return;
                }
                if (MineCartService.hasStorageRoom(online)) {
                    SpecialMineCart.giveOrDrop(online, cartId, ownerId);
                    MineCartClaims.markItem(online, current);
                    messages().send(online, "minecart.idle-recovered-item", Map.of());
                } else {
                    settleNonGateTrip(online);
                    MineCartClaims.release(online);
                    messages().send(online, "minecart.idle-recovered-released", Map.of());
                }
            });
        }, seconds * 20L);
    }

    /**
     * Intercepts right-clicks with an issued cart before placement: purges stale
     * or foreign cart items so they can never be placed as unmarked vanilla carts,
     * and blocks inserting issued carts into decorated pots.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPreInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || !event.hasItem()) {
            return;
        }
        ItemStack item = event.getItem();
        String cartId = SpecialMineCart.cartIdOf(item);
        if (cartId == null) {
            return;
        }
        if (event.getClickedBlock() != null && event.getClickedBlock().getType() == Material.DECORATED_POT) {
            event.setCancelled(true);
            notice(event.getPlayer(), "minecart.container-denied");
            return;
        }
        if (event.getClickedBlock() == null || !Tag.RAILS.isTagged(event.getClickedBlock().getType())) {
            return;
        }
        Player player = event.getPlayer();
        MineCartClaim claim = MineCartClaims.claimOf(player);
        if (claim == null || claim.placed() || !claim.owns(cartId)) {
            event.setCancelled(true);
            SpecialMineCart.purgeStaleItems(player, claim != null && !claim.placed() ? claim.cartId() : null);
            notice(player, "minecart.stale-removed");
            return;
        }
        placements.put(player.getUniqueId(),
                new PendingPlacement(cartId, System.currentTimeMillis() + PLACEMENT_TTL_MILLIS));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof Minecart cart) || cart.getType() != EntityType.MINECART) {
            return;
        }
        Player player = event.getPlayer();
        if (player == null) {
            return;
        }
        ItemStack handStack = handItem(player, event.getHand());
        String handCartId = SpecialMineCart.cartIdOf(handStack);
        PendingPlacement pending = placements.remove(player.getUniqueId());
        String cartId = handCartId != null ? handCartId
                : (pending != null && !pending.expired() ? pending.cartId() : null);
        if (cartId == null) {
            // Ordinary player-crafted minecart.
            return;
        }

        MineCartClaim claim = MineCartClaims.claimOf(player);
        if (claim == null || claim.placed() || !claim.owns(cartId)) {
            // Stale or duplicate issued cart item: block placement so it never launders into a vanilla cart.
            event.setCancelled(true);
            SpecialMineCart.purgeStaleItems(player, claim != null && !claim.placed() ? claim.cartId() : null);
            notice(player, "minecart.stale-removed");
            return;
        }

        SpecialMineCart.stamp(cart, claim.cartId(), player.getUniqueId());
        MineCartClaims.markPlaced(player, claim, cart);
        scheduleIdleRecovery(cart);

        if (player.getGameMode() == GameMode.CREATIVE) {
            notice(player, "minecart.creative-place-warning");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVehicleEnter(VehicleEnterEvent event) {
        if (!(event.getVehicle() instanceof Minecart cart)) {
            return;
        }
        String cartId = SpecialMineCart.cartIdOf(cart);
        if (cartId == null) {
            return;
        }
        if (!(event.getEntered() instanceof Player player)) {
            // Mobs, villagers and animals must never climb into a server-issued metro cart.
            event.setCancelled(true);
            return;
        }
        UUID ownerId = SpecialMineCart.ownerOf(cart);
        if (ownerId != null && !ownerId.equals(player.getUniqueId())
                && !(player.hasPermission(PERMISSION_ADMIN) && player.isSneaking())) {
            event.setCancelled(true);
            notice(player, "minecart.board-denied", Map.of("owner", SpecialMineCart.ownerName(ownerId)));
            return;
        }

        MineCartTransitTracker tracker = MineCartTransitManager.tracker();
        Location loc = cart.getLocation();
        if (tracker != null && loc.getWorld() != null && (ownerId == null || ownerId.equals(player.getUniqueId()))) {
            MineCartStation nearby = MineCartTransitManager.findNearbyPlatformStation(loc);
            tracker.onBoard(
                    player.getUniqueId(),
                    nearby,
                    loc.getWorld().getName(),
                    loc.getX(),
                    loc.getY(),
                    loc.getZ(),
                    System.currentTimeMillis()
            );
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVehicleDamage(VehicleDamageEvent event) {
        if (!(event.getVehicle() instanceof Minecart cart)) {
            return;
        }
        String cartId = SpecialMineCart.cartIdOf(cart);
        if (cartId == null || !(event.getAttacker() instanceof Player attacker)) {
            return;
        }
        UUID ownerId = SpecialMineCart.ownerOf(cart);
        if (ownerId == null || attacker.getUniqueId().equals(ownerId) || attacker.hasPermission(PERMISSION_ADMIN)) {
            return;
        }
        OfflinePlayer owner = Bukkit.getOfflinePlayer(ownerId);
        MineCartClaim claim = MineCartClaims.claimOf(owner);
        if (claim != null && claim.owns(cartId)) {
            event.setCancelled(true);
            notice(attacker, "minecart.damage-denied", Map.of("owner", SpecialMineCart.ownerName(ownerId)));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDestroy(VehicleDestroyEvent event) {
        if (!(event.getVehicle() instanceof Minecart cart)) {
            return;
        }
        String cartId = SpecialMineCart.cartIdOf(cart);
        if (cartId == null) {
            return;
        }

        UUID ownerId = SpecialMineCart.ownerOf(cart);
        OfflinePlayer owner = ownerId == null ? null : Bukkit.getOfflinePlayer(ownerId);
        MineCartClaim claim = owner == null ? null : MineCartClaims.claimOf(owner);
        boolean live = claim != null && claim.owns(cartId);
        boolean byPlayer = event.getAttacker() instanceof Player;

        if (live && event.getAttacker() instanceof Player attacker
                && !attacker.getUniqueId().equals(ownerId)
                && !attacker.hasPermission(PERMISSION_ADMIN)) {
            event.setCancelled(true);
            notice(attacker, "minecart.damage-denied", Map.of("owner", SpecialMineCart.ownerName(ownerId)));
            return;
        }

        Location location = cart.getLocation().clone();
        event.setCancelled(true);
        SpecialMineCart.markDestroyed(cart);
        cart.remove();

        if (!live) {
            // An expired server-issued cart must vanish cleanly instead of dropping a free vanilla minecart.
            return;
        }

        Player online = owner.getPlayer();
        if (byPlayer) {
            if (!claim.placed()) {
                return;
            }
            if (online == null) {
                // Admin broke an offline player's cart: drop nothing so no uncollected item lingers.
                return;
            }
            Scheduler.runEntity(HammerCore.getInstance(), online, () -> {
                if (!online.isOnline()) {
                    return;
                }
                if (SpecialMineCart.giveOrDrop(online, cartId, ownerId)) {
                    messages().send(online, "minecart.inventory-full-dropped", Map.of());
                }
                MineCartClaims.markItem(online, claim);
            });
            return;
        }

        // Environmental damage: the cart is gone and nothing is paid out.
        if (online != null) {
            Scheduler.runEntity(HammerCore.getInstance(), online, () -> {
                MineCartClaim current = MineCartClaims.claimOf(online);
                if (current == null || !current.owns(cartId)) {
                    return;
                }
                if (!current.placed()) {
                    SpecialMineCart.take(online, cartId);
                }
                settleNonGateTrip(online);
                MineCartClaims.release(online);
                messages().send(online, "minecart.destroyed", Map.of());
            });
        }
    }

    /**
     * Tracks removal of both dropped issued cart items AND placed issued minecart
     * entities (e.g. ClearLag {@code /lagg clear}, void {@code OUT_OF_WORLD}, or {@code /kill}).
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntityRemoved(EntityRemoveEvent event) {
        EntityRemoveEvent.Cause cause = event.getCause();
        if (cause == EntityRemoveEvent.Cause.UNLOAD
                || cause == EntityRemoveEvent.Cause.MERGE
                || cause == EntityRemoveEvent.Cause.PLAYER_QUIT) {
            return;
        }

        if (event.getEntity() instanceof Minecart cart) {
            if (SpecialMineCart.isDestroyed(cart)) {
                return;
            }
            String cartId = SpecialMineCart.cartIdOf(cart);
            if (cartId == null) {
                return;
            }
            UUID ownerId = SpecialMineCart.ownerOf(cart);
            Player owner = ownerId == null ? null : Bukkit.getPlayer(ownerId);
            if (owner == null) {
                return;
            }
            Scheduler.runEntityLater(HammerCore.getInstance(), owner, () -> {
                if (!owner.isOnline()) {
                    return;
                }
                MineCartClaim claim = MineCartClaims.claimOf(owner);
                if (claim == null || !claim.placed() || !claim.owns(cartId)) {
                    return;
                }
                settleNonGateTrip(owner);
                MineCartClaims.release(owner);
                messages().send(owner, "minecart.destroyed", Map.of());
            }, 1L);
            return;
        }

        if (!(event.getEntity() instanceof Item dropped)) {
            return;
        }
        ItemStack stack = dropped.getItemStack();
        String cartId = SpecialMineCart.cartIdOf(stack);
        if (cartId == null) {
            return;
        }
        UUID ownerId = SpecialMineCart.ownerOf(stack);
        Player owner = ownerId == null ? null : Bukkit.getPlayer(ownerId);
        if (owner == null) {
            return;
        }

        String message = cause == EntityRemoveEvent.Cause.PICKUP
                ? "minecart.lost-container" : "minecart.destroyed";
        Scheduler.runEntityLater(HammerCore.getInstance(), owner, () -> {
            if (!owner.isOnline() || SpecialMineCart.holds(owner, cartId)) {
                return;
            }
            MineCartClaim claim = MineCartClaims.claimOf(owner);
            if (claim == null || claim.placed() || !claim.owns(cartId)) {
                return;
            }
            settleNonGateTrip(owner);
            MineCartClaims.release(owner);
            messages().send(owner, message, Map.of());
        }, 1L);
    }

    /** Purges orphaned server-issued minecarts left in chunks that were previously unloaded. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) {
            if (!(entity instanceof Minecart cart)) {
                continue;
            }
            String cartId = SpecialMineCart.cartIdOf(cart);
            if (cartId == null) {
                continue;
            }
            UUID ownerId = SpecialMineCart.ownerOf(cart);
            MineCartClaim claim = ownerId == null ? null : MineCartClaims.claimOf(Bukkit.getOfflinePlayer(ownerId));
            boolean live = claim != null
                    && claim.placed()
                    && claim.owns(cartId)
                    && cart.getUniqueId().equals(claim.entityId());
            if (!live) {
                SpecialMineCart.markDestroyed(cart);
                cart.remove();
            } else if (cart.getPassengers().isEmpty()) {
                scheduleIdleRecovery(cart);
            }
        }
    }

    /** Blocks crafting chest/hopper/TNT/furnace minecarts out of a server-issued minecart. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        for (ItemStack ingredient : event.getInventory().getMatrix()) {
            if (SpecialMineCart.isIssued(ingredient)) {
                event.getInventory().setResult(new ItemStack(Material.AIR));
                return;
            }
        }
    }

    /** Blocks renaming or modifying a server-issued minecart in an anvil. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        if (SpecialMineCart.isIssued(event.getInventory().getFirstItem())
                || SpecialMineCart.isIssued(event.getInventory().getSecondItem())) {
            event.setResult(null);
        }
    }

    /** Blocks moving a server-issued minecart into external containers or bundles. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        SpecialMineCart.refreshItem(current);
        SpecialMineCart.refreshItem(cursor);

        // Block bundle insertion in either direction even inside the player's own inventory.
        if ((isBundle(current) && SpecialMineCart.isIssued(cursor))
                || (isBundle(cursor) && SpecialMineCart.isIssued(current))) {
            event.setCancelled(true);
            notice(player, "minecart.container-denied");
            return;
        }

        Inventory top = event.getView().getTopInventory();
        if (top.getType() == InventoryType.CRAFTING) {
            // Player's own 2x2 inventory screen: allow moving slots, except into the 2x2 crafting grid.
            if (event.getClickedInventory() == top && event.getSlotType() == InventoryType.SlotType.CRAFTING) {
                if (SpecialMineCart.isIssued(cursor)
                        || (event.getClick() == ClickType.NUMBER_KEY && isHotbarIssued(player, event.getHotbarButton()))
                        || (event.getClick() == ClickType.SWAP_OFFHAND && SpecialMineCart.isIssued(player.getInventory().getItemInOffHand()))) {
                    event.setCancelled(true);
                }
            }
            return;
        }

        boolean movingIntoTop = false;
        if (event.getClickedInventory() == top) {
            if (SpecialMineCart.isIssued(cursor)) {
                movingIntoTop = true;
            } else if (event.getClick() == ClickType.NUMBER_KEY && isHotbarIssued(player, event.getHotbarButton())) {
                movingIntoTop = true;
            } else if (event.getClick() == ClickType.SWAP_OFFHAND
                    && SpecialMineCart.isIssued(player.getInventory().getItemInOffHand())) {
                movingIntoTop = true;
            }
        } else if (event.isShiftClick() && SpecialMineCart.isIssued(current)) {
            movingIntoTop = true;
        }

        if (movingIntoTop) {
            event.setCancelled(true);
            notice(player, "minecart.container-denied");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!SpecialMineCart.isIssued(event.getOldCursor())) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        if (top.getType() == InventoryType.CRAFTING) {
            // Slots 1..4 are the 2x2 player crafting matrix.
            for (int rawSlot : event.getRawSlots()) {
                if (rawSlot >= 1 && rawSlot <= 4) {
                    event.setCancelled(true);
                    return;
                }
            }
            return;
        }
        int topSize = top.getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize) {
                event.setCancelled(true);
                notice(player, "minecart.container-denied");
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHopperPickup(InventoryPickupItemEvent event) {
        if (SpecialMineCart.isIssued(event.getItem().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryMove(InventoryMoveItemEvent event) {
        if (SpecialMineCart.isIssued(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        if (SpecialMineCart.isIssued(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        Entity target = event.getRightClicked();
        if (!(target instanceof ItemFrame) && !(target instanceof Allay) && !(target instanceof ArmorStand)) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack held = player.getInventory().getItem(event.getHand());
        if (SpecialMineCart.isIssued(held)) {
            event.setCancelled(true);
            notice(player, "minecart.container-denied");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onArmorStandManipulate(PlayerArmorStandManipulateEvent event) {
        if (SpecialMineCart.isIssued(event.getPlayerItem())) {
            event.setCancelled(true);
            notice(event.getPlayer(), "minecart.container-denied");
        }
    }

    /**
     * Runs before AngelChest captures death drops: strips issued minecarts from
     * non-keepInventory deaths and frees the claim so the player can claim again
     * immediately after respawning.
     */
    @EventHandler(priority = EventPriority.LOW)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        MineCartClaim claim = MineCartClaims.claimOf(player);
        if (event.getKeepInventory()) {
            if (claim != null && claim.placed()) {
                MineCartService.removePlaced(claim);
                settleNonGateTrip(player);
                MineCartClaims.release(player);
            }
            return;
        }
        boolean removedDrop = event.getDrops().removeIf(SpecialMineCart::isIssued);
        if (claim != null) {
            if (claim.placed()) {
                MineCartService.removePlaced(claim);
            }
            settleNonGateTrip(player);
            MineCartClaims.release(player);
        } else if (removedDrop) {
            settleNonGateTrip(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        String cartId = SpecialMineCart.cartIdOf(event.getItem().getItemStack());
        if (cartId == null) {
            return;
        }
        UUID owner = SpecialMineCart.ownerOf(event.getItem().getItemStack());
        if (event.getEntity() instanceof Player player) {
            if (owner != null && player.getUniqueId().equals(owner)) {
                MineCartClaim claim = MineCartClaims.claimOf(player);
                if (claim == null || claim.placed() || !claim.owns(cartId)) {
                    // Stale dropped cart item: delete it instead of letting it back into circulation.
                    event.setCancelled(true);
                    event.getItem().remove();
                    return;
                }
                ItemStack picked = event.getItem().getItemStack();
                if (SpecialMineCart.refreshItem(picked)) {
                    event.getItem().setItemStack(picked);
                }
                return;
            }
            event.setCancelled(true);
            notice(player, "minecart.pickup-denied");
            return;
        }
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (ConfigManager.MINECART_SPECIAL_ALLOW_DROP) {
            return;
        }
        if (!SpecialMineCart.isIssued(event.getItemDrop().getItemStack())) {
            return;
        }
        event.setCancelled(true);
        notice(event.getPlayer(), "minecart.drop-denied");
    }

    /** Reclaims placed world carts when the owner teleports far away or changes worlds. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Location to = event.getTo();
        if (to == null || to.getWorld() == null) {
            return;
        }
        Player player = event.getPlayer();
        MineCartClaim claim = MineCartClaims.claimOf(player);
        if (claim == null || !claim.placed() || claim.entityId() == null) {
            return;
        }
        Location from = event.getFrom();
        boolean crossWorld = from.getWorld() == null || !Objects.equals(from.getWorld(), to.getWorld());
        if (!crossWorld && from.distanceSquared(to) <= TELEPORT_RECOVER_DISTANCE_SQ) {
            return;
        }
        Entity entity = Bukkit.getEntity(claim.entityId());
        if (entity instanceof Minecart cart) {
            if (Objects.equals(cart.getWorld(), to.getWorld())
                    && cart.getLocation().distanceSquared(to) <= TELEPORT_RECOVER_DISTANCE_SQ) {
                return;
            }
            MineCartService.removePlaced(claim);
        }
        settleNonGateTrip(player);
        MineCartClaims.release(player);
        messages().send(player, "minecart.teleport-recovered", Map.of());
    }

    /** Refreshes any issued minecart in the player's inventory on login after a messages.yml change. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Scheduler.runEntity(HammerCore.getInstance(), player, () -> {
            if (player.isOnline()) {
                SpecialMineCart.refreshInventory(player);
            }
        });
    }

    /** Cleans up any placed world cart when its owner disconnects so rails stay clear. */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        placements.remove(playerId);
        lastNotice.remove(playerId);

        MineCartClaim claim = MineCartClaims.claimOf(player);
        if (claim != null && claim.placed()) {
            MineCartService.removePlaced(claim);
            settleNonGateTrip(player);
            MineCartClaims.release(player);
        }
    }

    private static void settleNonGateTrip(Player player) {
        MineCartTransitTracker tracker = MineCartTransitManager.tracker();
        if (tracker != null) {
            tracker.onNonGateRelease(player.getUniqueId(), player.getName(), System.currentTimeMillis());
        }
    }

    private static boolean isHotbarIssued(Player player, int hotbarButton) {
        if (hotbarButton < 0 || hotbarButton >= 9) {
            return false;
        }
        return SpecialMineCart.isIssued(player.getInventory().getItem(hotbarButton));
    }

    private static boolean isBundle(@Nullable ItemStack item) {
        return item != null && Tag.ITEMS_BUNDLES.isTagged(item.getType());
    }

    private static void notice(Player player, String message) {
        notice(player, message, Map.of());
    }

    /** Sends a message at most once per cooldown so holding a key cannot spam chat. */
    private static void notice(Player player, String message, Map<String, String> placeholders) {
        long now = System.currentTimeMillis();
        Long previous = lastNotice.get(player.getUniqueId());
        if (previous != null && now - previous < NOTICE_COOLDOWN_MILLIS) {
            return;
        }
        lastNotice.put(player.getUniqueId(), now);
        messages().send(player, message, placeholders);
    }

    @Nullable
    private ItemStack handItem(Player player, @Nullable EquipmentSlot hand) {
        return hand == null ? null : player.getInventory().getItem(hand);
    }

    private static MessageManager messages() {
        return HammerCore.getInstance().getMessageManager();
    }
}
