package ink.ziip.hammer.hammercore.feature.minecart;

import ink.ziip.hammer.hammercore.api.listener.BaseListener;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;

/**
 * Turns registered gate blocks into claim/recover triggers.
 *
 * <p>Listens at {@code LOWEST} so the block's own behaviour (note block pitch,
 * opening a container, a Nexo custom block action) can be cancelled before
 * anything else acts on it. The handler does not skip cancelled events, which
 * keeps it working when another plugin already consumed the interaction.</p>
 *
 * <p>Everything the gate does lives in {@link MineCartService#use}, so a Nexo
 * block or furniture can be bound to the same call without touching this class
 * and without re-implementing the click cooldown.</p>
 */
public class MineCartGateListener extends BaseListener {

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }
        String world = block.getWorld().getName();
        if (!MineCartGates.isGate(world, block.getX(), block.getY(), block.getZ(), block.getType().name())) {
            return;
        }

        // A gate should not also open a container or retune a note block.
        event.setCancelled(true);
        MineCartService.use(event.getPlayer());
    }
}
