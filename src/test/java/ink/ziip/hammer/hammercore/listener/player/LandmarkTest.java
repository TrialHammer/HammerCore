package ink.ziip.hammer.hammercore.listener.player;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.object.user.HammerUser;
import ink.ziip.hammer.hammercore.api.util.Scheduler;
import ink.ziip.hammer.hammercore.command.MainCommand;
import ink.ziip.hammer.hammercore.command.sub.AdminCommand;
import ink.ziip.hammer.hammercore.manager.ConfigManager;
import ink.ziip.hammer.hammercore.manager.MessageManager;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LandmarkTest {
    private Player player() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        return player;
    }

    @Test
    void maintenanceIsPersonalAndRequiresCurrentAdminPermission() {
        Player admin = player(), other = player();
        try (var core = mockStatic(HammerCore.class)) {
            HammerCore plugin = mock(HammerCore.class);
            core.when(HammerCore::getInstance).thenReturn(plugin);
            when(plugin.getMessageManager()).thenReturn(mock(MessageManager.class));
            when(admin.hasPermission("hammercore.admin")).thenReturn(true);
            when(admin.hasPermission("hammercore.admin.landmark")).thenReturn(true);
            MainCommand main = new MainCommand();
            main.addSubCommand(new AdminCommand());
            Runnable toggle = () -> main.onCommand(admin, mock(Command.class), "hammercore", new String[]{"admin","landmark"});
            toggle.run();
            assertTrue(HammerUser.getUser(admin).isMaintainingLandmarks());
            assertFalse(HammerUser.getUser(other).isMaintainingLandmarks());
            toggle.run();
            assertFalse(HammerUser.getUser(admin).isMaintainingLandmarks());
            toggle.run();
            when(admin.hasPermission("hammercore.admin")).thenReturn(false);
            assertFalse(HammerUser.getUser(admin).isMaintainingLandmarks());
            HammerUser.removeHammerUser(admin);
            when(admin.hasPermission("hammercore.admin")).thenReturn(true);
            assertFalse(HammerUser.getUser(admin).isMaintainingLandmarks());
        } finally {
            HammerUser.removeHammerUser(admin);
            HammerUser.removeHammerUser(other);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false,true})
    void frameDispatchesOneWarpExceptDuringMaintenance(boolean sneaking) {
        Player player = player();
        boolean enabled = ConfigManager.SOUVENIR_ENABLED;
        String pattern = ConfigManager.SOUVENIR_TELEPORT_PATTERN, template = ConfigManager.SOUVENIR_WARP_COMMAND;
        try (var server = mockStatic(Bukkit.class); var scheduler = mockStatic(Scheduler.class)) {
            ConfigManager.SOUVENIR_ENABLED = true;
            ConfigManager.SOUVENIR_TELEPORT_PATTERN = "\\[[0-9]{3}-.*]";
            ConfigManager.SOUVENIR_WARP_COMMAND = "huskhomes:warp %warp% %player%";
            when(player.isSneaking()).thenReturn(sneaking);
            when(player.getName()).thenReturn("Tester");
            when(player.hasPermission(anyString())).thenReturn(true);
            var frame = mock(ItemFrame.class);
            var item = mock(ItemStack.class);
            var meta = mock(ItemMeta.class);
            when(frame.getItem()).thenReturn(item);
            when(item.hasItemMeta()).thenReturn(true);
            when(item.getItemMeta()).thenReturn(meta);
            when(meta.hasLore()).thenReturn(true);
            when(meta.getLore()).thenReturn(List.of("[037-落日六号]"));
            var event = mock(PlayerInteractEntityEvent.class);
            when(event.getRightClicked()).thenReturn(frame);
            when(event.getPlayer()).thenReturn(player);
            var console = mock(ConsoleCommandSender.class);
            var commands = mock(CommandMap.class);
            var warp = mock(Command.class);
            server.when(Bukkit::getConsoleSender).thenReturn(console);
            server.when(Bukkit::getCommandMap).thenReturn(commands);
            when(commands.getCommand("huskhomes:warp")).thenReturn(warp);
            when(warp.testPermissionSilent(console)).thenReturn(true);
            scheduler.when(() -> Scheduler.runGlobal(any(), any())).thenAnswer(call -> {
                call.getArgument(1, Runnable.class).run();
                return null;
            });
            var listener = new QuickActionListener();
            HammerUser.getUser(player).toggleLandmarkMaintenance();
            listener.onPlayerInteractItemFrameToTeleport(event);
            verify(event, never()).setCancelled(true);
            scheduler.verifyNoInteractions();
            HammerUser.getUser(player).toggleLandmarkMaintenance();
            listener.onPlayerInteractItemFrameToTeleport(event);
            verify(event).setCancelled(true);
            server.verify(() -> Bukkit.dispatchCommand(console, "huskhomes:warp 落日六号 Tester"));
        } finally {
            ConfigManager.SOUVENIR_ENABLED = enabled;
            ConfigManager.SOUVENIR_TELEPORT_PATTERN = pattern;
            ConfigManager.SOUVENIR_WARP_COMMAND = template;
            HammerUser.removeHammerUser(player);
        }
    }
}
