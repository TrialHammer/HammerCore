package ink.ziip.hammer.hammercore.command.sub;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.command.BaseSubCommand;
import ink.ziip.hammer.hammercore.api.util.Scheduler;
import ink.ziip.hammer.hammercore.feature.minecart.MineCartClaim;
import ink.ziip.hammer.hammercore.feature.minecart.MineCartClaims;
import ink.ziip.hammer.hammercore.feature.minecart.SpecialMineCart;
import ink.ziip.hammer.hammercore.manager.ConfigManager;
import ink.ziip.hammer.hammercore.manager.MessageManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code /hammercore minecart [claim|recover|status|admin reset <player>]}.
 *
 * <p>A player may hold exactly one issued cart. Claiming is refused until the
 * cart is handed back with {@code recover} or destroyed, and the hand-back only
 * accepts the cart sitting in the main hand so the check stays trivial.</p>
 */
public class MineCartCommand extends BaseSubCommand {

    private static final String PERMISSION_ADMIN = "hammercore.minecart.admin";
    private static final List<String> ACTIONS = List.of("claim", "recover", "status", "admin");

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
            case "claim" -> claim(player, messages);
            case "recover" -> recover(player, messages);
            case "status" -> status(player, messages);
            default -> messages.send(player, "command.invalid-subcommand", Map.of());
        }
        return true;
    }

    private void claim(Player player, MessageManager messages) {
        if (!ConfigManager.MINECART_ENABLED || !ConfigManager.MINECART_SPECIAL_ENABLED) {
            messages.send(player, "minecart.disabled", Map.of());
            return;
        }
        MineCartClaim existing = MineCartClaims.claimOf(player);
        if (existing != null) {
            messages.send(player, existing.placed() ? "minecart.already-placed" : "minecart.already-claimed", Map.of());
            return;
        }
        if (player.getInventory().firstEmpty() == -1) {
            messages.send(player, "minecart.inventory-full", Map.of());
            return;
        }
        MineCartClaim claim = MineCartClaims.issue(player);
        SpecialMineCart.giveOrDrop(player, claim.cartId(), player.getUniqueId());
        messages.send(player, "minecart.claimed", Map.of());
    }

    private void recover(Player player, MessageManager messages) {
        MineCartClaim claim = MineCartClaims.claimOf(player);
        if (claim == null) {
            messages.send(player, "minecart.nothing-to-recover", Map.of());
            return;
        }

        if (claim.placed()) {
            removePlaced(claim);
            MineCartClaims.release(player);
            messages.send(player, "minecart.recovered-placed", Map.of());
            return;
        }

        ItemStack hand = player.getInventory().getItemInMainHand();
        if (claim.owns(SpecialMineCart.cartIdOf(hand))) {
            if (hand.getAmount() > 1) {
                hand.setAmount(hand.getAmount() - 1);
            } else {
                player.getInventory().setItemInMainHand(null);
            }
            MineCartClaims.release(player);
            messages.send(player, "minecart.recovered", Map.of());
            return;
        }

        if (holdsCart(player, claim.cartId())) {
            messages.send(player, "minecart.move-to-main-hand", Map.of());
            return;
        }

        // The cart item is gone (lost, burned, stored away): free the claim so the
        // player is never locked out. Nothing is produced here, so this is not a
        // way to obtain a second cart.
        MineCartClaims.release(player);
        messages.send(player, "minecart.recovered-lost", Map.of());
    }

    private void status(Player player, MessageManager messages) {
        MineCartClaim claim = MineCartClaims.claimOf(player);
        if (claim == null) {
            messages.send(player, "minecart.status-none", Map.of());
            return;
        }
        messages.send(player, claim.placed() ? "minecart.status-placed" : "minecart.status-item", Map.of());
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
        MineCartClaims.release(target);
        messages.send(sender, "minecart.admin-reset", Map.of("player", target.getName()));
    }

    /** Removes the placed cart, but only when it still carries the claim's marker. */
    private void removePlaced(MineCartClaim claim) {
        Entity entity = claim.entityId() == null ? null : Bukkit.getEntity(claim.entityId());
        if (entity instanceof Minecart cart && claim.owns(SpecialMineCart.cartIdOf(cart))) {
            // The cart may live in another region, so remove it on its own
            // scheduler instead of the command thread.
            Scheduler.runEntity(HammerCore.getInstance(), cart, cart::remove);
        }
    }

    private boolean holdsCart(Player player, String cartId) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && cartId.equals(SpecialMineCart.cartIdOf(item))) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 1) {
            List<String> actions = new ArrayList<>();
            for (String action : ACTIONS) {
                if (action.equals("admin") && !sender.hasPermission(PERMISSION_ADMIN)) {
                    continue;
                }
                if (action.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    actions.add(action);
                }
            }
            return actions;
        }
        if (!sender.hasPermission(PERMISSION_ADMIN) || !args[0].equalsIgnoreCase("admin")) {
            return List.of();
        }
        if (args.length == 2) {
            return "reset".startsWith(args[1].toLowerCase(Locale.ROOT)) ? List.of("reset") : List.of();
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

    private MessageManager messages() {
        return HammerCore.getInstance().getMessageManager();
    }
}
