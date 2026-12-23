package ink.ziip.hammer.hammercore.feature.minecart.gate;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.listener.BaseListener;
import ink.ziip.hammer.hammercore.feature.minecart.cart.MineCartService;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartStatsStore;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartTransitManager;

import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;

import java.util.List;
import java.util.Map;

/**
 * Turns registered gate blocks into claim/recover triggers and protects them
 * against unauthorized breaking, pistons, explosions and mob griefing.
 */
public class MineCartGateListener extends BaseListener {

    private static final String PERMISSION_ADMIN = "hammercore.minecart.admin";

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }
        MineCartGates.Gate gate = MineCartGates.gateAt(
                block.getWorld().getName(),
                block.getX(),
                block.getY(),
                block.getZ(),
                block.getType().name());
        if (gate == null) {
            return;
        }

        // A gate should not also open a container or retune a note block.
        event.setCancelled(true);
        MineCartService.useAtGate(event.getPlayer(), gate);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        String world = block.getWorld().getName();
        if (!MineCartGates.isGate(world, block.getX(), block.getY(), block.getZ(), block.getType().name())) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.hasPermission(PERMISSION_ADMIN)) {
            event.setCancelled(true);
            HammerCore.getInstance().getMessageManager().send(player, "minecart.gate-break-denied", Map.of());
            return;
        }
        if (MineCartGates.remove(world, block.getX(), block.getY(), block.getZ())) {
            MineCartStatsStore stats = MineCartTransitManager.stats();
            if (stats != null) {
                stats.markDirty();
            }
            HammerCore.getInstance().getMessageManager().send(player, "minecart.gate-removed", Map.of());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        protectExplosionList(event.blockList());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        protectExplosionList(event.blockList());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (containsGate(event.getBlocks())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (containsGate(event.getBlocks())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        Block block = event.getBlock();
        if (MineCartGates.isGate(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(), block.getType().name())) {
            event.setCancelled(true);
        }
    }

    private static void protectExplosionList(List<Block> blocks) {
        blocks.removeIf(block -> MineCartGates.isGate(
                block.getWorld().getName(),
                block.getX(),
                block.getY(),
                block.getZ(),
                block.getType().name()));
    }

    private static boolean containsGate(List<Block> blocks) {
        for (Block block : blocks) {
            if (MineCartGates.isGate(
                    block.getWorld().getName(),
                    block.getX(),
                    block.getY(),
                    block.getZ(),
                    block.getType().name())) {
                return true;
            }
        }
        return false;
    }
}
