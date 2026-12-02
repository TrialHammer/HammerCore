package ink.ziip.hammer.hammercore.api.util;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class QuickCommandsTest {
    @Test
    void missingDisabledOrRecursiveCommandsLeaveThePlayerActionUnclaimed() {
        Player player = mock(Player.class);
        CommandMap commands = mock(CommandMap.class);
        Command owned = mock(Command.class, withSettings().extraInterfaces(PluginIdentifiableCommand.class));
        Plugin provider = mock(Plugin.class);
        when(((PluginIdentifiableCommand) owned).getPlugin()).thenReturn(provider);
        when(commands.getCommand("menu")).thenReturn(owned);
        when(owned.testPermissionSilent(player)).thenReturn(true);
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getCommandMap).thenReturn(commands);
            assertFalse(QuickCommands.run(player, "missing open", null));
            assertFalse(QuickCommands.run(player, "menu open", null));
            assertFalse(QuickCommands.run(player, "menu open", owned));
            verifyNoInteractions(player);
            when(provider.isEnabled()).thenReturn(true);
            when(player.performCommand("menu open")).thenReturn(true);
            assertTrue(QuickCommands.run(player, "/menu open", null));
        }
    }

    @Test
    void souvenirWarpAcceptsOnlyOneIdentifierAndAnAvailableProvider() {
        CommandMap commands = mock(CommandMap.class);
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);
        Command target = mock(Command.class);
        when(target.testPermissionSilent(console)).thenReturn(true);
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getCommandMap).thenReturn(commands);
            bukkit.when(Bukkit::getConsoleSender).thenReturn(console);
            String template = "example:warp %warp% %player%";
            assertNull(QuickCommands.souvenirWarp("[001-村庄]", template, "Player"));
            when(commands.getCommand("example:warp")).thenReturn(target);
            assertEquals("example:warp 村庄 Player", QuickCommands.souvenirWarp("[001-村庄]", template, "Player"));
            assertNull(QuickCommands.souvenirWarp("[001-两个 参数]", template, "Player"));
        }
    }
}
