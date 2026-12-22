package ink.ziip.hammer.hammercore.feature.rewards;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EventRewardsTest {
    private final PlayerInventory inventory = mock(PlayerInventory.class);
    private final ItemStack star = mock(ItemStack.class);

    private void storage(ItemStack... slots) {
        when(inventory.getStorageContents()).thenReturn(slots);
        when(inventory.getMaxStackSize()).thenReturn(64);
        when(star.getMaxStackSize()).thenReturn(64);
    }

    private ItemStack partial(int count, ItemStack copy) {
        ItemStack stack = mock(ItemStack.class);
        when(stack.isSimilar(star)).thenReturn(true);
        when(stack.getAmount()).thenReturn(count);
        when(copy.getType()).thenReturn(mock(Material.class));
        when(stack.clone()).thenReturn(copy);
        return stack;
    }

    @Test
    void insufficientSpaceLeavesTheOriginalStackAndInventoryUntouched() {
        ItemStack original = partial(60, mock(ItemStack.class));
        storage(original);
        assertFalse(EventRewards.deposit(inventory, star));
        verify(inventory, never()).setStorageContents(any());
        verify(original, never()).setAmount(anyInt());
    }

    @Test
    void noEmptySlotNeededWhenSimilarStacksHaveRoomForEight() {
        ItemStack first = mock(ItemStack.class);
        ItemStack second = mock(ItemStack.class);
        storage(partial(61, first), partial(58, second));
        assertTrue(EventRewards.deposit(inventory, star));
        verify(first).setAmount(64);
        verify(second).setAmount(63);
        verify(inventory).setStorageContents(new ItemStack[] {first, second});
    }

    @Test
    void usesACopyOfTheRegisteredItemForAnEmptySlot() {
        ItemStack copy = mock(ItemStack.class);
        when(star.clone()).thenReturn(copy);
        storage((ItemStack) null);
        assertTrue(EventRewards.deposit(inventory, star));
        verify(copy).setAmount(8);
        verify(star, never()).setAmount(anyInt());
        verify(inventory).setStorageContents(new ItemStack[] {copy});
    }
}
