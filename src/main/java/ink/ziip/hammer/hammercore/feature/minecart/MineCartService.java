package ink.ziip.hammer.hammercore.feature.minecart;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.util.Scheduler;
import ink.ziip.hammer.hammercore.manager.ConfigManager;
import ink.ziip.hammer.hammercore.manager.MessageManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Claim and recover actions shared by the command and the gate blocks, so both
 * entry points behave exactly the same.
 */
public final class MineCartService {

    /** A single click fires once per hand; without a guard recover then re-claims. */
    private static final long USE_COOLDOWN_MILLIS = 500L;
    private static final Map<UUID, Long> lastUse = new ConcurrentHashMap<>();

    private MineCartService() {
    }

    /** Issues a cart when the player holds no claim. */
    public static void claim(Player player) {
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
        if (!hasStorageRoom(player)) {
            messages.send(player, "minecart.inventory-full", Map.of());
            return;
        }
        MineCartClaim claim = MineCartClaims.issue(player);
        SpecialMineCart.giveOrDrop(player, claim.cartId(), player.getUniqueId());
        messages.send(player, "minecart.claimed", Map.of());
    }

    /**
     * Command hand-back: the cart is taken from the main hand, or from the world
     * when it is placed. A lost cart frees the claim so nobody stays locked out.
     */
    public static void recover(Player player) {
        recover(player, true);
    }

    /**
     * Gate action: claim when the player has none, otherwise hand the cart back.
     * Unlike the command this never releases a claim just because the cart is
     * missing, since clicking a gate should not throw a cart away.
     *
     * <p>The cooldown lives here rather than in each trigger so any entry point
     * (vanilla block, Nexo block, furniture) is a single call and cannot hand out
     * two carts from one click.</p>
     */
    public static void use(Player player) {
        long now = System.currentTimeMillis();
        Long previous = lastUse.put(player.getUniqueId(), now);
        if (previous != null && now - previous < USE_COOLDOWN_MILLIS) {
            return;
        }
        prune(now);
        if (MineCartClaims.claimOf(player) == null) {
            claim(player);
            return;
        }
        recover(player, false);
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

    /** Drops the claim without touching the cart; used by the admin reset. */
    public static void release(Player player) {
        MineCartClaims.release(player);
    }

    private static void recover(Player player, boolean releaseWhenMissing) {
        MessageManager messages = messages();
        MineCartClaim claim = MineCartClaims.claimOf(player);
        if (claim == null) {
            messages.send(player, "minecart.nothing-to-recover", Map.of());
            return;
        }

        if (claim.placed()) {
            removePlaced(claim);
            MineCartClaims.release(player);
            messages.send(player, "minecart.recovered-placed", Map.of());
            return;
        }

        ItemStack hand = player.getInventory().getItemInMainHand();
        if (claim.owns(SpecialMineCart.cartIdOf(hand))) {
            if (hand.getAmount() > 1) {
                hand.setAmount(hand.getAmount() - 1);
            } else {
                player.getInventory().setItemInMainHand(null);
            }
            MineCartClaims.release(player);
            messages.send(player, "minecart.recovered", Map.of());
            return;
        }

        if (SpecialMineCart.holds(player, claim.cartId()) || !releaseWhenMissing) {
            messages.send(player, "minecart.move-to-main-hand", Map.of());
            return;
        }

        // The cart item is gone (lost, burned, stored away): free the claim so the
        // player is never locked out. Nothing is produced here, so this is not a
        // way to obtain a second cart.
        MineCartClaims.release(player);
        messages.send(player, "minecart.recovered-lost", Map.of());
    }

    /** Removes the placed cart, but only when it still carries the claim's marker. */
    private static void removePlaced(MineCartClaim claim) {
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
    private static boolean hasStorageRoom(Player player) {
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
