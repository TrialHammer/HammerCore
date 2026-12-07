package ink.ziip.hammer.hammercore.feature.minecart;

import ink.ziip.hammer.hammercore.api.listener.BaseListener;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Turns registered gate blocks into claim/recover triggers.
 *
 * <p>Listens at {@code LOWEST} so the block's own behaviour (note block pitch,
 * opening a container, a Nexo custom block action) can be cancelled before
 * anything else acts on it. The handler does not skip cancelled events, which
 * keeps it working when another plugin already consumed the interaction.</p>
 */
public class MineCartGateListener extends BaseListener {

    private static final long COOLDOWN_MILLIS = 500L;

    private final Map<UUID, Long> lastUse = new ConcurrentHashMap<>();

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }
        String key = MineCartGates.key(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        if (!MineCartGates.isGate(key, block.getType().name())) {
            return;
        }

        // A gate should not also open a container or retune a note block.
        event.setCancelled(true);

        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        Long previous = lastUse.put(player.getUniqueId(), now);
        if (previous != null && now - previous < COOLDOWN_MILLIS) {
            return; // main and off hand both fire this click
        }
        MineCartService.use(player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastUse.remove(event.getPlayer().getUniqueId());
    }
}
