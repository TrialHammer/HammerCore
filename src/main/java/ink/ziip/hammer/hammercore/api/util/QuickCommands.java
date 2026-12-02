package ink.ziip.hammer.hammercore.api.util;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.manager.ConfigManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.regex.Pattern;

/** Resolves optional command providers before taking ownership of a player action. */
public final class QuickCommands {
    private static final Pattern WARP_ID = Pattern.compile("[\\p{L}\\p{N}_.-]{1,64}");
    private static final Pattern LEGACY_WARP = Pattern.compile("\\[[0-9]{3}-(.+)]");

    private QuickCommands() {}

    public static boolean openMenu(Player player) {
        Command ownMenu = HammerCore.getInstance().getCommand("menu");
        if (player.hasPermission(ConfigManager.QUICK_MENU_PERMISSION)
                && run(player, ConfigManager.QUICK_MENU_COMMAND, ownMenu)) return true;
        return run(player, ConfigManager.QUICK_FALLBACK_MENU_COMMAND, ownMenu);
    }

    public static boolean toggleBending(Player player) {
        return run(player, ConfigManager.QUICK_BEND_TOGGLE_COMMAND, null);
    }

    static boolean run(Player player, String command, Command excluded) {
        String line = available(player, command, excluded);
        return line != null && player.performCommand(line);
    }

    public static String souvenirWarp(String lore, String template, String player) {
        if (lore == null || template == null) return null;
        var legacy = LEGACY_WARP.matcher(lore);
        String id = legacy.matches() ? legacy.group(1) : lore;
        if (!WARP_ID.matcher(id).matches()) return null;
        return available(Bukkit.getConsoleSender(), template.replace("%warp%", id).replace("%player%", player), null);
    }

    static String available(CommandSender sender, String command, Command excluded) {
        if (command == null) return null;
        String line = command.strip();
        if (line.startsWith("/")) line = line.substring(1);
        if (line.isBlank() || line.codePoints().anyMatch(Character::isISOControl)) return null;
        String label = line.split(" +", 2)[0].toLowerCase(Locale.ROOT);
        Command target = Bukkit.getCommandMap().getCommand(label);
        if (target == null || target == excluded || !target.testPermissionSilent(sender)) return null;
        if (target instanceof PluginIdentifiableCommand owned && !owned.getPlugin().isEnabled()) return null;
        return line;
    }
}
