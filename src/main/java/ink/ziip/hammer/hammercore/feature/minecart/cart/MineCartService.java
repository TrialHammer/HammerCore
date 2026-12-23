package ink.ziip.hammer.hammercore.feature.minecart.cart;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.util.Scheduler;
import ink.ziip.hammer.hammercore.feature.minecart.gate.MineCartGates;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartDynmapBridge;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartStation;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartStatsStore;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartTransitManager;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartTransitTracker;
import ink.ziip.hammer.hammercore.manager.ConfigManager;
import ink.ziip.hammer.hammercore.manager.MessageManager;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Claim and recover actions shared by the command and the gate blocks, wired to
 * station bindings and metro OD trip tracking.
 */
public final class MineCartService {

    /** A single click fires once per hand; without a guard recover then re-claims. */
    private static final long USE_COOLDOWN_MILLIS = 500L;
    private static final Map<UUID, Long> lastUse = new ConcurrentHashMap<>();

    private MineCartService() {
    }

    /** Issues a cart when the player holds no claim. */
    public static void claim(Player player) {
        claimAtGate(player, null);
    }

    public static void claimAtGate(Player player, @Nullable MineCartGates.Gate gate) {
        MessageManager messages = messages();
        if (!enabled()) {
            messages.send(player, "minecart.disabled", Map.of());
            return;
        }
        MineCartClaim existing = MineCartClaims.claimOf(player);
        if (existing != null) {
            messages.send(player, existing.placed() ? "minecart.already-placed" : "minecart.already-claimed", Map.of());
            return;
        }
        SpecialMineCart.purgeStaleItems(player, null);
        if (!hasStorageRoom(player)) {
            messages.send(player, "minecart.inventory-full", Map.of());
            return;
        }
        MineCartClaim claim = MineCartClaims.issue(player);
        SpecialMineCart.giveOrDrop(player, claim.cartId(), player.getUniqueId());

        Location loc = player.getLocation();
        MineCartStation station = gate != null
                ? MineCartTransitManager.resolveStationForGate(gate)
                : MineCartTransitManager.findNearbyPlatformStation(loc);
        MineCartTransitTracker tracker = MineCartTransitManager.tracker();
        if (tracker != null && loc.getWorld() != null) {
            tracker.onClaim(
                    player.getUniqueId(),
                    gate != null ? gate.positionKey() : null,
                    station,
                    loc.getWorld().getName(),
                    loc.getX(),
                    loc.getY(),
                    loc.getZ(),
                    System.currentTimeMillis()
            );
        }

        if (gate != null && ConfigManager.MINECART_GATE_SOUNDS_ENABLED) {
            player.playSound(loc, Sound.BLOCK_NOTE_BLOCK_BELL, 0.7F, 1.35F);
        }
        if (station != null) {
            messages.send(player, "minecart.claimed-station", Map.of("station", formatStation(station)));
        } else {
            messages.send(player, "minecart.claimed", Map.of());
        }
    }

    /**
     * Command hand-back: takes the cart from main hand (or anywhere in inventory
     * when main-hand is not required), or removes it from the world if placed.
     */
    public static void recover(Player player) {
        recoverInternal(player, null, false);
    }

    /** Gate action without specific gate metadata (used by {@code /hammercore minecart use}). */
    public static void use(Player player) {
        useAtGate(player, null);
    }

    /**
     * Gate action: claim when the player has none, otherwise hand the cart back.
     * Enforces a shared 500ms cooldown across vanilla and Nexo interaction events.
     */
    public static void useAtGate(Player player, @Nullable MineCartGates.Gate gate) {
        long now = System.currentTimeMillis();
        Long previous = lastUse.put(player.getUniqueId(), now);
        if (previous != null && now - previous < USE_COOLDOWN_MILLIS) {
            return;
        }
        prune(now);
        if (MineCartClaims.claimOf(player) == null) {
            claimAtGate(player, gate);
            return;
        }
        recoverInternal(player, gate, !ConfigManager.MINECART_GATE_REQUIRE_MAIN_HAND);
    }

    /** Keeps the cooldown map bounded without a quit listener. */
    private static void prune(long now) {
        if (lastUse.size() < 512) {
            return;
        }
        lastUse.entrySet().removeIf(entry -> now - entry.getValue() > 60_000L);
    }

    public static void status(Player player) {
        MessageManager messages = messages();
        MineCartClaim claim = MineCartClaims.claimOf(player);
        if (claim == null) {
            messages.send(player, "minecart.status-none", Map.of());
            return;
        }
        messages.send(player, claim.placed() ? "minecart.status-placed" : "minecart.status-item", Map.of());
    }

    /** Drops the claim and cleans up any live entity or stale item; used by admin reset. */
    public static void release(Player player) {
        MineCartClaim claim = MineCartClaims.claimOf(player);
        if (claim != null && claim.placed()) {
            removePlaced(claim);
        }
        SpecialMineCart.purgeStaleItems(player, null);
        MineCartTransitTracker tracker = MineCartTransitManager.tracker();
        if (tracker != null) {
            tracker.onNonGateRelease(player.getUniqueId(), player.getName(), System.currentTimeMillis());
        }
        MineCartClaims.release(player);
    }

    private static void recoverInternal(Player player, @Nullable MineCartGates.Gate gate, boolean takeFromAnywhere) {
        MessageManager messages = messages();
        MineCartClaim claim = MineCartClaims.claimOf(player);
        if (claim == null) {
            messages.send(player, "minecart.nothing-to-recover", Map.of());
            return;
        }

        long now = System.currentTimeMillis();
        if (claim.placed()) {
            removePlaced(claim);
            MineCartClaims.release(player);
            SpecialMineCart.purgeStaleItems(player, null);
            playRecoverSound(player, gate);
            sendRecoverFeedback(player, gate, true, now);
            return;
        }

        ItemStack hand = player.getInventory().getItemInMainHand();
        boolean consumed = false;
        if (claim.owns(SpecialMineCart.cartIdOf(hand))) {
            if (hand.getAmount() > 1) {
                hand.setAmount(hand.getAmount() - 1);
            } else {
                player.getInventory().setItemInMainHand(null);
            }
            consumed = true;
        } else if (takeFromAnywhere && SpecialMineCart.take(player, claim.cartId())) {
            consumed = true;
        }

        if (consumed) {
            SpecialMineCart.purgeStaleItems(player, null);
            MineCartClaims.release(player);
            playRecoverSound(player, gate);
            sendRecoverFeedback(player, gate, false, now);
            return;
        }

        if (SpecialMineCart.holds(player, claim.cartId())) {
            messages.send(player, "minecart.move-to-main-hand", Map.of());
            return;
        }

        // Since storing issued carts in external containers or crafting with them is
        // blocked, an unplaced cart missing from the player's inventory is genuinely
        // gone: release the stale claim so the player is never soft-locked at a gate.
        MineCartTransitTracker tracker = MineCartTransitManager.tracker();
        if (tracker != null) {
            tracker.onNonGateRelease(player.getUniqueId(), player.getName(), now);
        }
        MineCartClaims.release(player);
        messages.send(player, "minecart.recovered-lost", Map.of());
    }

    private static void sendRecoverFeedback(Player player, @Nullable MineCartGates.Gate gate, boolean wasPlaced, long now) {
        MessageManager messages = messages();
        MineCartTransitTracker tracker = MineCartTransitManager.tracker();
        Location loc = player.getLocation();

        if (gate != null) {
            MineCartStation exitStation = MineCartTransitManager.resolveStationForGate(gate);
            Optional<MineCartStatsStore.CompletedTrip> completed = Optional.empty();
            if (tracker != null && loc.getWorld() != null) {
                completed = tracker.onGateRecover(
                        player.getUniqueId(),
                        player.getName(),
                        gate.positionKey(),
                        exitStation,
                        loc.getWorld().getName(),
                        loc.getX(),
                        loc.getY(),
                        loc.getZ(),
                        now
                );
            }
            if (completed.isPresent()) {
                MineCartStatsStore.CompletedTrip trip = completed.get();
                messages.send(player, "minecart.recovered-trip", Map.of(
                        "station", exitStation != null ? formatStation(exitStation) : trip.destName(),
                        "origin", trip.originName(),
                        "dest", trip.destName(),
                        "duration", MineCartDynmapBridge.formatDuration(trip.durationSeconds())
                ));
                return;
            }
            if (exitStation != null) {
                messages.send(player, "minecart.recovered-station", Map.of("station", formatStation(exitStation)));
                return;
            }
        } else if (tracker != null) {
            tracker.onNonGateRelease(player.getUniqueId(), player.getName(), now);
        }

        messages.send(player, wasPlaced ? "minecart.recovered-placed" : "minecart.recovered", Map.of());
    }

    private static void playRecoverSound(Player player, @Nullable MineCartGates.Gate gate) {
        if (gate != null && ConfigManager.MINECART_GATE_SOUNDS_ENABLED) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7F, 1.15F);
        }
    }

    private static String formatStation(MineCartStation station) {
        if (!station.lineLabel().isBlank()) {
            return station.stationName() + " · " + station.lineLabel();
        }
        return station.stationName();
    }

    /** Removes the placed cart, but only when it still carries the claim's marker. */
    public static void removePlaced(MineCartClaim claim) {
        Entity entity = claim.entityId() == null ? null : Bukkit.getEntity(claim.entityId());
        if (entity instanceof Minecart cart && claim.owns(SpecialMineCart.cartIdOf(cart))) {
            // Removing the cart ejects a rider; flag it so the dismount hook does
            // not hand the cart back while recover is releasing the claim.
            SpecialMineCart.markDestroyed(cart);
            // The cart may live in another region, so remove it on its own
            // scheduler instead of the command thread.
            Scheduler.runEntity(HammerCore.getInstance(), cart, cart::remove);
        }
    }

    /** Only the 36 storage slots accept the cart, so armor slots must not count. */
    public static boolean hasStorageRoom(Player player) {
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item == null || item.getType().isAir()) {
                return true;
            }
        }
        return false;
    }

    private static boolean enabled() {
        return Boolean.TRUE.equals(ConfigManager.SETTINGS_ENABLED)
                && ConfigManager.MINECART_ENABLED
                && ConfigManager.MINECART_SPECIAL_ENABLED;
    }

    private static MessageManager messages() {
        return HammerCore.getInstance().getMessageManager();
    }
}
