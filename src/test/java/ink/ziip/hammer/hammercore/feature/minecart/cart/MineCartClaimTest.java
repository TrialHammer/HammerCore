package ink.ziip.hammer.hammercore.feature.minecart.cart;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MineCartClaimTest {

    @Test
    void aFreshClaimHoldsAnItemThatIsNotPlaced() {
        MineCartClaim claim = MineCartClaim.item("cart-1");

        assertFalse(claim.placed());
        assertNull(claim.entityId());
        assertNull(claim.entityIdString());
        assertTrue(claim.owns("cart-1"));
    }

    @Test
    void placingRemembersTheEntityAndReturningToItemForgetsIt() {
        UUID entity = UUID.randomUUID();
        MineCartClaim placed = MineCartClaim.item("cart-1").placedAt(entity);

        assertTrue(placed.placed());
        assertEquals(entity, placed.entityId());
        assertEquals(entity.toString(), placed.entityIdString());

        MineCartClaim item = placed.asItem();
        assertFalse(item.placed());
        assertNull(item.entityId());
        assertEquals("cart-1", item.cartId());
    }

    @Test
    void anOlderCartIdNeverMatchesTheCurrentClaim() {
        MineCartClaim current = MineCartClaim.item("cart-2");

        assertFalse(current.owns("cart-1"));
        assertFalse(current.owns(null));
    }

    @Test
    void parsingIgnoresMissingAndCorruptedValues() {
        assertNull(MineCartClaim.parse(null, null));
        assertNull(MineCartClaim.parse("  ", UUID.randomUUID().toString()));

        MineCartClaim item = MineCartClaim.parse("cart-1", null);
        assertNotNull(item);
        assertFalse(item.placed());

        MineCartClaim broken = MineCartClaim.parse("cart-1", "not-a-uuid");
        assertNotNull(broken);
        assertFalse(broken.placed());
    }

    @Test
    void parsingKeepsAPlacedCart() {
        UUID entity = UUID.randomUUID();
        MineCartClaim claim = MineCartClaim.parse("cart-1", entity.toString());

        assertNotNull(claim);
        assertTrue(claim.placed());
        assertEquals(entity, claim.entityId());
    }

    @Test
    void aBlankCartIdIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new MineCartClaim("", null));
    }
}
