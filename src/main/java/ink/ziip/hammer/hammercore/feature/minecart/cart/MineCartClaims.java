package ink.ziip.hammer.hammercore.feature.minecart.cart;

import ink.ziip.hammer.hammercore.HammerCore;
import io.papermc.paper.persistence.PersistentDataContainerView;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Stores the per-player claim in the player's persistent data container.
 *
 * <p>Player data is written atomically by the server, so there is no separate
 * file to keep in sync, no write ordering to get wrong on shutdown, and
 * {@code /hammercore reload} cannot lose a claim. Reads accept any
 * {@link OfflinePlayer} so a cart destroyed while its owner is offline can still
 * be identified; writes require the owner to be online.</p>
 */
public final class MineCartClaims {

    private MineCartClaims() {
    }

    private static final class Keys {
        private static final NamespacedKey CART = new NamespacedKey(HammerCore.getInstance(), "claim_cart");
        private static final NamespacedKey ENTITY = new NamespacedKey(HammerCore.getInstance(), "claim_entity");
    }

    @Nullable
    public static MineCartClaim claimOf(OfflinePlayer player) {
        PersistentDataContainerView data = player.getPersistentDataContainer();
        return MineCartClaim.parse(
                data.get(Keys.CART, PersistentDataType.STRING),
                data.get(Keys.ENTITY, PersistentDataType.STRING));
    }

    /** Starts a new claim with a fresh cart id and returns it. */
    public static MineCartClaim issue(Player player) {
        MineCartClaim claim = MineCartClaim.item(UUID.randomUUID().toString());
        store(player, claim);
        return claim;
    }

    public static void markPlaced(Player player, MineCartClaim claim, Entity entity) {
        store(player, claim.placedAt(entity.getUniqueId()));
    }

    public static void markItem(Player player, MineCartClaim claim) {
        store(player, claim.asItem());
    }

    public static void release(Player player) {
        PersistentDataContainer data = player.getPersistentDataContainer();
        data.remove(Keys.CART);
        data.remove(Keys.ENTITY);
    }

    private static void store(Player player, MineCartClaim claim) {
        PersistentDataContainer data = player.getPersistentDataContainer();
        data.set(Keys.CART, PersistentDataType.STRING, claim.cartId());
        String entity = claim.entityIdString();
        if (entity == null) {
            data.remove(Keys.ENTITY);
        } else {
            data.set(Keys.ENTITY, PersistentDataType.STRING, entity);
        }
    }
}
