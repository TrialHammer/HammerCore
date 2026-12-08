package ink.ziip.hammer.hammercore.feature.minecart;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.listener.BaseListener;
import ink.ziip.hammer.hammercore.api.util.Scheduler;
import ink.ziip.hammer.hammercore.manager.ConfigManager;
import ink.ziip.hammer.hammercore.manager.MessageManager;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Tag;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps the marker on the issued minecart alive across its whole life.
 *
 * <ul>
 *   <li>Placement copies the item marker onto the entity and flips the claim to
 *       "placed".</li>
 *   <li>Player destruction (the vanilla way of picking a minecart up) returns
 *       the marked item to its owner and keeps the claim.</li>
 *   <li>Environmental destruction (cactus, lava, explosion, void) pays out
 *       nothing and releases the claim.</li>
 *   <li>Only the owner may pick a dropped issued cart up.</li>
 * </ul>
 */
public class SpecialMineCartListener extends BaseListener {

    /** How long a right-click on a rail is remembered as "this cart is being placed". */
    private static final long PLACEMENT_TTL_MILLIS = 3000L;
    private static final long NOTICE_COOLDOWN_MILLIS = 2000L;

    private final Map<UUID, PendingPlacement> placements = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastNotice = new ConcurrentHashMap<>();

    private record PendingPlacement(String cartId, long expiresAt) {
        boolean expired() {
            return System.currentTimeMillis() > expiresAt;
        }
    }

    /**
     * Remembers which cart id the player is about to place. The placement event
     * does not always carry the consumed item, and reading the hand alone would
     * let a player stamp a crafted minecart with an id they still hold.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || !event.hasItem()) {
            return;
        }
        if (event.getClickedBlock() == null || !Tag.RAILS.isTagged(event.getClickedBlock().getType())) {
            return;
        }
        String cartId = SpecialMineCart.cartIdOf(event.getItem());
        if (cartId == null) {
            return;
        }
        placements.put(event.getPlayer().getUniqueId(),
                new PendingPlacement(cartId, System.currentTimeMillis() + PLACEMENT_TTL_MILLIS));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof Minecart cart) || cart.getType() != EntityType.MINECART) {
            return;
        }
        Player player = event.getPlayer();
        if (player == null) {
            return;
        }
        MineCartClaim claim = MineCartClaims.claimOf(player);
        if (claim == null || claim.placed()) {
            return;
        }

        String cartId = SpecialMineCart.cartIdOf(handItem(player, event.getHand()));
        if (cartId == null) {
            PendingPlacement placement = placements.remove(player.getUniqueId());
            if (placement == null || placement.expired()) {
                return;
            }
            cartId = placement.cartId();
        } else {
            placements.remove(player.getUniqueId());
        }

        if (!claim.owns(cartId)) {
            return;
        }
        SpecialMineCart.stamp(cart, claim.cartId(), player.getUniqueId());
        MineCartClaims.markPlaced(player, claim, cart);

        if (player.getGameMode() == GameMode.CREATIVE) {
            // Creative does not consume the placed item, so the cart now exists
            // twice. Harmless for an operator, but worth saying out loud.
            notice(player, "minecart.creative-place-warning");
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
        Location location = cart.getLocation().clone();

        // Cancel first: letting the vanilla destroy run would drop an unmarked
        // minecart, which both breaks the marker chain and pays the cart out.
        event.setCancelled(true);
        SpecialMineCart.markDestroyed(cart);
        cart.remove();

        if (!live) {
            // Nothing backs this marker any more, so treat the cart as ordinary.
            if (byPlayer) {
                dropPlain(location);
            }
            return;
        }

        Player online = owner.getPlayer();
        if (byPlayer) {
            // Breaking a minecart is how players pick it up in vanilla. Only a
            // cart that is still placed may be paid out; one already handed back
            // as an item would otherwise be duplicated.
            if (!claim.placed()) {
                return;
            }
            if (online == null) {
                SpecialMineCart.dropAt(location, cartId, ownerId);
                return;
            }
            // The owner may sit in another region: touch their inventory and
            // player data on their own scheduler.
            Scheduler.runEntity(HammerCore.getInstance(), online, () -> {
                if (!online.isOnline()) {
                    // Disconnected between the hit and this task: leave the
                    // claim alone, recover will clear it later.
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
                    // The dismount hook handed the item back before this event
                    // ran; the cart is still destroyed, so take it away again.
                    SpecialMineCart.take(online, cartId);
                }
                MineCartClaims.release(online);
                messages().send(online, "minecart.destroyed", Map.of());
            });
        }
    }

    /**
     * The cart lives as an item while it is not placed, so a dropped cart that
     * burns, explodes or despawns has to release the claim as well. Without this
     * the claim would keep pointing at an item that no longer exists.
     *
     * <p>A hopper swallowing the cart reports the same removal as the owner
     * picking it up, and neither has a dedicated event. Both are handled here and
     * told apart one tick later by looking at the owner's inventory.</p>
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onItemRemoved(EntityRemoveEvent event) {
        if (!(event.getEntity() instanceof Item dropped)) {
            return;
        }
        EntityRemoveEvent.Cause cause = event.getCause();
        if (cause == EntityRemoveEvent.Cause.UNLOAD
                || cause == EntityRemoveEvent.Cause.MERGE
                || cause == EntityRemoveEvent.Cause.PLAYER_QUIT) {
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
            // Offline player data is read-only; recover clears the stale claim.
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
            MineCartClaims.release(owner);
            messages().send(owner, message, Map.of());
        }, 1L);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        UUID owner = SpecialMineCart.ownerOf(event.getItem().getItemStack());
        if (owner == null) {
            return;
        }
        if (event.getEntity() instanceof Player player) {
            if (player.getUniqueId().equals(owner)) {
                return;
            }
            event.setCancelled(true);
            notice(player, "minecart.pickup-denied");
            return;
        }
        event.setCancelled(true);
    }

    /**
     * An issued cart is bound to its owner, so dropping it is blocked unless the
     * server explicitly allows it. Keeping the cart in the inventory is also what
     * keeps it away from hoppers, which have no pickup event to hook.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (ConfigManager.MINECART_SPECIAL_ALLOW_DROP) {
            return;
        }
        if (SpecialMineCart.cartIdOf(event.getItemDrop().getItemStack()) == null) {
            return;
        }
        event.setCancelled(true);
        notice(event.getPlayer(), "minecart.drop-denied");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        placements.remove(playerId);
        lastNotice.remove(playerId);
    }

    /** Sends a message at most once per cooldown so holding a key cannot spam chat. */
    private void notice(Player player, String message) {
        long now = System.currentTimeMillis();
        Long previous = lastNotice.get(player.getUniqueId());
        if (previous != null && now - previous < NOTICE_COOLDOWN_MILLIS) {
            return;
        }
        lastNotice.put(player.getUniqueId(), now);
        messages().send(player, message, Map.of());
    }

    @Nullable
    private ItemStack handItem(Player player, @Nullable EquipmentSlot hand) {
        return hand == null ? null : player.getInventory().getItem(hand);
    }

    private void dropPlain(Location location) {
        if (location.getWorld() != null) {
            location.getWorld().dropItemNaturally(location, new ItemStack(Material.MINECART));
        }
    }

    private MessageManager messages() {
        return HammerCore.getInstance().getMessageManager();
    }
}
