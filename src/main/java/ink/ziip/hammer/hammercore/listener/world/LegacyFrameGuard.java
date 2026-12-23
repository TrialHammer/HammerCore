package ink.ziip.hammer.hammercore.listener.world;

import ink.ziip.hammer.hammercore.api.listener.BaseListener;
import ink.ziip.hammer.hammercore.api.util.OptionalPlugins;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.ItemFrame;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;

/** Preserves known frame locks when CodFrame is not handling them. Never creates a new lock. */
public final class LegacyFrameGuard extends BaseListener {
    private static final NamespacedKey LEGACY_OWNER_UUID = new NamespacedKey("hammercore", "owneruuid");
    private static final NamespacedKey LEGACY_OWNER_NAME = new NamespacedKey("hammercore", "ownerusername");
    private static final NamespacedKey CODFRAME_OWNER = new NamespacedKey("codframe", "owner");

    static boolean protectedWithoutCodFrame(ItemFrame frame) {
        if (OptionalPlugins.enabled("CodFrame")) return false;
        var data = frame.getPersistentDataContainer();
        return data.has(LEGACY_OWNER_UUID) || data.has(LEGACY_OWNER_NAME) || data.has(CODFRAME_OWNER);
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent event) {
        if (event.getRightClicked() instanceof ItemFrame frame && protectedWithoutCodFrame(frame)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(HangingBreakEvent event) {
        if (event.getEntity() instanceof ItemFrame frame && protectedWithoutCodFrame(frame)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof ItemFrame frame && protectedWithoutCodFrame(frame)) {
            event.setCancelled(true);
        }
    }
}
