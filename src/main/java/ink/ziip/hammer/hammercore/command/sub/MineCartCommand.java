package ink.ziip.hammer.hammercore.command.sub;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.command.BaseSubCommand;
import ink.ziip.hammer.hammercore.feature.minecart.MineCartGates;
import ink.ziip.hammer.hammercore.feature.minecart.MineCartService;
import ink.ziip.hammer.hammercore.manager.ConfigManager;
import ink.ziip.hammer.hammercore.manager.MessageManager;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code /hammercore minecart [claim|recover|use|status|gate|admin]}.
 *
 * <p>A player may hold exactly one issued cart. Claiming is refused until the
 * cart is handed back with {@code recover} or destroyed, and the hand-back only
 * accepts the cart sitting in the main hand so the check stays trivial.</p>
 *
 * <p>{@code use} is the gate action: claim when the player has none, hand the
 * cart back otherwise. It is exposed as a command so the gate flow can be tested
 * without building a gate block first.</p>
 */
public class MineCartCommand extends BaseSubCommand {

    private static final String PERMISSION_ADMIN = "hammercore.minecart.admin";
    private static final List<String> ACTIONS = List.of("claim", "recover", "use", "status", "gate", "admin");
    private static final List<String> GATE_ACTIONS = List.of("add", "remove", "list", "clear");
    private static final int GATE_PAGE_SIZE = 10;

    public MineCartCommand() {
        super("minecart");
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        MessageManager messages = messages();
        String action = args.length == 0 ? "claim" : args[0].toLowerCase(Locale.ROOT);

        if (action.equals("admin")) {
            admin(sender, args, messages);
            return true;
        }
        if (!(sender instanceof Player player)) {
            messages.send(sender, "minecart.only-player", Map.of());
            return true;
        }

        switch (action) {
            case "claim" -> MineCartService.claim(player);
            case "recover" -> MineCartService.recover(player);
            case "use" -> MineCartService.use(player);
            case "status" -> MineCartService.status(player);
            case "gate" -> gate(player, args, messages);
            default -> messages.send(player, "command.invalid-subcommand", Map.of());
        }
        return true;
    }

    /** {@code gate add|remove|list}: registers the block the player is looking at. */
    private void gate(Player player, String[] args, MessageManager messages) {
        if (!player.hasPermission(PERMISSION_ADMIN)) {
            player.sendMessage(MessageManager.NO_PERMISSION);
            return;
        }
        if (!Boolean.TRUE.equals(ConfigManager.SETTINGS_ENABLED)
                || !ConfigManager.MINECART_ENABLED
                || !ConfigManager.MINECART_SPECIAL_ENABLED) {
            // The registry is only loaded while features run; refuse instead of
            // writing an empty file over the existing gates.
            messages.send(player, "minecart.disabled", Map.of());
            return;
        }

        String action = args.length < 2 ? "" : args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "list" -> listGates(player, args, messages);
            case "add" -> addGate(player, messages);
            case "remove" -> removeGate(player, args, messages);
            case "clear" -> clearGates(player, args, messages);
            default -> messages.send(player, "minecart.gate-usage", Map.of());
        }
    }

    private void listGates(Player player, String[] args, MessageManager messages) {
        List<MineCartGates.Gate> gates = MineCartGates.sorted();
        if (gates.isEmpty()) {
            messages.send(player, "minecart.gate-list-empty", Map.of());
            return;
        }
        int pages = (gates.size() + GATE_PAGE_SIZE - 1) / GATE_PAGE_SIZE;
        int page = 1;
        if (args.length >= 3) {
            try {
                page = Integer.parseInt(args[2]);
            } catch (NumberFormatException ignored) {
                // Fall back to the first page.
            }
        }
        page = Math.max(1, Math.min(page, pages));
        messages.send(player, "minecart.gate-list-header", Map.of(
                "total", String.valueOf(gates.size()),
                "page", String.valueOf(page),
                "pages", String.valueOf(pages)));
        int from = (page - 1) * GATE_PAGE_SIZE;
        int to = Math.min(from + GATE_PAGE_SIZE, gates.size());
        for (int index = from; index < to; index++) {
            MineCartGates.Gate gate = gates.get(index);
            messages.send(player, "minecart.gate-list-entry", Map.of(
                    "index", String.valueOf(index + 1),
                    "world", gate.world(),
                    "x", String.valueOf(gate.x()),
                    "y", String.valueOf(gate.y()),
                    "z", String.valueOf(gate.z()),
                    "material", gate.material()));
        }
        if (pages > 1) {
            messages.send(player, "minecart.gate-list-hint", Map.of("pages", String.valueOf(pages)));
        }
    }

    private void addGate(Player player, MessageManager messages) {
        Block block = player.getTargetBlockExact(6);
        if (block == null) {
            messages.send(player, "minecart.gate-no-block", Map.of());
            return;
        }
        MineCartGates.add(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(),
                block.getType().name());
        messages.send(player, "minecart.gate-added", Map.of());
    }

    /** Removes the gate at the given list index, or the block the player is looking at. */
    private void removeGate(Player player, String[] args, MessageManager messages) {
        if (args.length >= 3) {
            List<MineCartGates.Gate> gates = MineCartGates.sorted();
            int index = -1;
            try {
                index = Integer.parseInt(args[2]);
            } catch (NumberFormatException ignored) {
                // Reported below together with out-of-range indices.
            }
            if (index < 1 || index > gates.size()) {
                messages.send(player, "minecart.gate-index-invalid", Map.of());
                return;
            }
            MineCartGates.Gate gate = gates.get(index - 1);
            MineCartGates.remove(gate.world(), gate.x(), gate.y(), gate.z());
            messages.send(player, "minecart.gate-removed-index", Map.of(
                    "index", String.valueOf(index),
                    "world", gate.world(),
                    "x", String.valueOf(gate.x()),
                    "y", String.valueOf(gate.y()),
                    "z", String.valueOf(gate.z())));
            return;
        }

        Block block = player.getTargetBlockExact(6);
        if (block == null) {
            messages.send(player, "minecart.gate-no-block", Map.of());
            return;
        }
        if (MineCartGates.remove(block.getWorld().getName(), block.getX(), block.getY(), block.getZ())) {
            messages.send(player, "minecart.gate-removed", Map.of());
        } else {
            messages.send(player, "minecart.gate-not-found", Map.of());
        }
    }

    private void clearGates(Player player, String[] args, MessageManager messages) {
        if (args.length < 3 || !args[2].equalsIgnoreCase("confirm")) {
            messages.send(player, "minecart.gate-clear-usage", Map.of());
            return;
        }
        messages.send(player, "minecart.gate-cleared",
                Map.of("count", String.valueOf(MineCartGates.clear())));
    }

    private void admin(CommandSender sender, String[] args, MessageManager messages) {
        if (!sender.hasPermission(PERMISSION_ADMIN)) {
            sender.sendMessage(MessageManager.NO_PERMISSION);
            return;
        }
        if (args.length < 3 || !args[1].equalsIgnoreCase("reset")) {
            messages.send(sender, "minecart.admin-usage", Map.of());
            return;
        }
        Player target = Bukkit.getPlayerExact(args[2]);
        if (target == null) {
            messages.send(sender, "minecart.player-not-found", Map.of());
            return;
        }
        MineCartService.release(target);
        messages.send(sender, "minecart.admin-reset", Map.of("player", target.getName()));
    }

    @Nullable
    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        boolean admin = sender.hasPermission(PERMISSION_ADMIN);
        if (args.length == 1) {
            List<String> actions = new ArrayList<>();
            for (String action : ACTIONS) {
                if ((action.equals("admin") || action.equals("gate")) && !admin) {
                    continue;
                }
                if (action.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    actions.add(action);
                }
            }
            return actions;
        }
        if (!admin) {
            return List.of();
        }
        if (args[0].equalsIgnoreCase("gate") && args.length == 2) {
            return filter(GATE_ACTIONS, args[1]);
        }
        if (!args[0].equalsIgnoreCase("admin")) {
            return List.of();
        }
        if (args.length == 2) {
            return filter(List.of("reset"), args[1]);
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("reset")) {
            List<String> names = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT))) {
                    names.add(player.getName());
                }
            }
            return names;
        }
        return List.of();
    }

    private List<String> filter(List<String> candidates, String prefix) {
        List<String> result = new ArrayList<>();
        for (String candidate : candidates) {
            if (candidate.startsWith(prefix.toLowerCase(Locale.ROOT))) {
                result.add(candidate);
            }
        }
        return result;
    }

    private MessageManager messages() {
        return HammerCore.getInstance().getMessageManager();
    }
}
