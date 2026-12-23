package ink.ziip.hammer.hammercore.feature.minecart.cart;

import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * One player's claim on the server-issued minecart.
 *
 * <p>The claim is stored in the player's persistent data container, so it
 * survives restarts and is saved atomically with the rest of the player data.
 * {@code cartId} is regenerated every time a cart is issued: a cart carrying an
 * older id never matches the current claim, which makes stale items and carts
 * left in the world harmless instead of a way to obtain a second cart.</p>
 *
 * <p>{@code entityId} is present while the cart is placed in the world and
 * absent while the cart is an item the player carries.</p>
 */
public record MineCartClaim(String cartId, @Nullable UUID entityId) {

    public MineCartClaim {
        if (cartId == null || cartId.isBlank()) {
            throw new IllegalArgumentException("cartId must not be blank");
        }
    }

    /** A claim whose cart is currently an item. */
    public static MineCartClaim item(String cartId) {
        return new MineCartClaim(cartId, null);
    }

    /**
     * Reads the raw values stored in a persistent data container. Returns
     * {@code null} when the player has no claim. A corrupted entity id degrades
     * to "the cart is an item" so the player is never locked out by bad data.
     */
    @Nullable
    public static MineCartClaim parse(@Nullable String cartId, @Nullable String entityId) {
        if (cartId == null || cartId.isBlank()) {
            return null;
        }
        return new MineCartClaim(cartId, uuid(entityId));
    }

    @Nullable
    public static UUID uuid(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    public boolean placed() {
        return entityId != null;
    }

    /** True when the given marker id belongs to this claim. */
    public boolean owns(@Nullable String otherCartId) {
        return otherCartId != null && cartId.equals(otherCartId);
    }

    public MineCartClaim placedAt(UUID entity) {
        return new MineCartClaim(cartId, entity);
    }

    public MineCartClaim asItem() {
        return new MineCartClaim(cartId, null);
    }

    @Nullable
    public String entityIdString() {
        return entityId == null ? null : entityId.toString();
    }
}
