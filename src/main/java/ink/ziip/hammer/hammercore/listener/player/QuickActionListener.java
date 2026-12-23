package ink.ziip.hammer.hammercore.listener.player;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.listener.BaseListener;
import ink.ziip.hammer.hammercore.api.object.user.HammerUser;
import ink.ziip.hammer.hammercore.api.util.QuickCommands;
import ink.ziip.hammer.hammercore.api.util.Scheduler;
import ink.ziip.hammer.hammercore.manager.ConfigManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.BoundingBox;

import java.util.Map;

import static ink.ziip.hammer.hammercore.manager.ConfigManager.UTIL_DISABLE_ELYTRA;

public class QuickActionListener extends BaseListener {

    @EventHandler(ignoreCancelled = true)
    public void onPlayerSwapItemToOpenMenu(PlayerSwapHandItemsEvent event) {
        if (!ConfigManager.QUICK_SWAP_HAND_MENU) return;
        Player player = event.getPlayer();
        if (!player.isSneaking()) return;
        if (QuickCommands.openMenu(player)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerDropItemToToggleBend(PlayerDropItemEvent event) {
        if (!ConfigManager.QUICK_DROP_TOGGLE_BENDING) return;
        Player player = event.getPlayer();
        if (!player.isSneaking()) return;
        if (QuickCommands.toggleBending(player)) event.setCancelled(true);
    }

    @EventHandler
    public void onPlayerInteractWithMenu(PlayerInteractEvent event) {
        if (!ConfigManager.QUICK_CLOCK_MENU || event.getAction() != Action.RIGHT_CLICK_AIR) return;
        if (event.getItem() == null || event.getItem().getType() != ConfigManager.QUICK_CLOCK_MATERIAL) return;
        QuickCommands.openMenu(event.getPlayer());
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (ConfigManager.UTIL_DISABLE_JOIN_MESSAGE) event.setJoinMessage(null);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        if (ConfigManager.UTIL_DISABLE_QUIT_MESSAGE) event.setQuitMessage(null);
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (!ConfigManager.UTIL_AUTO_RESPAWN_ENABLED) return;
        Player player = event.getEntity();
        Scheduler.runEntityLater(HammerCore.getInstance(), player, () -> {
            player.spigot().respawn();
            if (ConfigManager.UTIL_AUTO_RESPAWN_LOCATION.getWorld() != null) {
                player.teleportAsync(ConfigManager.UTIL_AUTO_RESPAWN_LOCATION);
            }
        }, ConfigManager.UTIL_AUTO_RESPAWN_DELAY_TICKS);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlayerInteractItemFrameToTeleport(PlayerInteractEntityEvent event) {
        if (!ConfigManager.SOUVENIR_ENABLED) return;
        if (!(event.getRightClicked() instanceof ItemFrame itemFrame)) return;
        if (HammerUser.getUser(event.getPlayer()).isMaintainingLandmarks()) return;
        var item = itemFrame.getItem();
        if (!item.hasItemMeta()) return;
        ItemMeta itemMeta = item.getItemMeta();
        if (itemMeta == null || !itemMeta.hasLore()) return;

        for (String lore : itemMeta.getLore()) {
            String text = ChatColor.stripColor(lore);
            if (text == null || !java.util.regex.Pattern.matches(ConfigManager.SOUVENIR_TELEPORT_PATTERN, text)) continue;
            String command = QuickCommands.souvenirWarp(text, ConfigManager.SOUVENIR_WARP_COMMAND, event.getPlayer().getName());
            if (command == null) continue;
            Scheduler.runGlobal(HammerCore.getInstance(), () -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command));
            event.setCancelled(true);
            return;
        }
    }

    @EventHandler
    public void onPlayerBreakBlockToVoid(BlockBreakEvent event) {
        if (!UTIL_DISABLE_ELYTRA) return;
        Player player = event.getPlayer();
        Location location = player.getLocation().add(0, -3, 0);
        if (location.getWorld() == null) return;
        if (player.getLocation().getY() >= event.getBlock().getLocation().getY()
                && location.getWorld().getBlockAt(location).getType() == Material.AIR) {
            HammerCore.getInstance().getMessageManager().send(player, "quick-action.void-warning", Map.of());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerDropItemsInSpawn(PlayerDropItemEvent event) {
        if (!ConfigManager.SPAWN_LITTER_ENABLED) return;
        Player player = event.getPlayer();
        Location location = player.getLocation();
        if (location.getWorld() == null || !location.getWorld().getName().equals(ConfigManager.SPAWN_LITTER_WORLD)) return;

        BoundingBox boundingBox = new BoundingBox(
                ConfigManager.SPAWN_LITTER_MIN_X, ConfigManager.SPAWN_LITTER_MIN_Y, ConfigManager.SPAWN_LITTER_MIN_Z,
                ConfigManager.SPAWN_LITTER_MAX_X, ConfigManager.SPAWN_LITTER_MAX_Y, ConfigManager.SPAWN_LITTER_MAX_Z);
        if (!boundingBox.contains(location.getX(), location.getY(), location.getZ())) return;

        HammerUser hammerUser = HammerUser.getUser(player);
        if (System.currentTimeMillis() - hammerUser.getDropItemsTime() <= ConfigManager.SPAWN_LITTER_COOLDOWN_MILLIS) return;
        hammerUser.setDropItemsTime(System.currentTimeMillis());
        for (Player onlinePlayer : Bukkit.getOnlinePlayers()) {
            HammerCore.getInstance().getMessageManager().send(onlinePlayer,
                    "quick-action.litter-warning",
                    Map.of("player", player.getName(), "seconds", String.valueOf(ConfigManager.SPAWN_LITTER_CLEANUP_SECONDS)));
        }
        Scheduler.runEntityLater(HammerCore.getInstance(), event.getItemDrop(), () -> {
            if (event.getItemDrop().isValid()) event.getItemDrop().remove();
        }, ConfigManager.SPAWN_LITTER_CLEANUP_DELAY_TICKS);
    }
}
