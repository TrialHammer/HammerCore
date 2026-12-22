package ink.ziip.hammer.hammercore.command.sub;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.command.BaseSubCommand;
import ink.ziip.hammer.hammercore.api.object.user.HammerUser;
import ink.ziip.hammer.hammercore.api.util.OptionalPlugins;
import ink.ziip.hammer.hammercore.api.util.Scheduler;
import ink.ziip.hammer.hammercore.api.util.Utils;
import ink.ziip.hammer.hammercore.manager.ConfigManager;
import net.coreprotect.CoreProtect;
import net.coreprotect.listener.player.PlayerDropItemListener;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public class AdminCommand extends BaseSubCommand {

    private final String[] commandList = {"landmark", "talk", "give-random-effect", "give-levitation-effect", "remove-main-hand", "sonic-boom"};

    public AdminCommand() { super("admin"); }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length < 1) return true;
        String action = args[0].toLowerCase(Locale.ROOT);
        if (!Arrays.asList(commandList).contains(action)) return true;
        if (!sender.hasPermission("hammercore.admin." + action)) {
            HammerCore.getInstance().getMessageManager().send(sender, "command.no-permission", Map.of());
            return true;
        }
        if (action.equals("landmark")) {
            var messages = HammerCore.getInstance().getMessageManager();
            if (!(sender instanceof Player player)) {
                messages.send(sender, "admin.landmark-player-only", Map.of());
            } else if (args.length == 1) {
                boolean enabled = HammerUser.getUser(player).toggleLandmarkMaintenance();
                messages.send(player, enabled ? "admin.landmark-on" : "admin.landmark-off", Map.of());
            }
            return true;
        }
        if (action.equals("talk") && args.length >= 3) {
            Player player = Bukkit.getPlayerExact(args[1]);
            String text = String.join(" ", Arrays.copyOfRange(args, 2, args.length)).strip();
            if (text.startsWith("/") || text.isBlank() || text.codePoints().anyMatch(Character::isISOControl)) {
                HammerCore.getInstance().getMessageManager().send(sender, "admin.talk-invalid-message", Map.of());
            } else if (player != null) {
                player.getScheduler().run(HammerCore.getInstance(), task -> player.chat(text), null);
            }
            return true;
        }
        if (action.equals("give-random-effect") && args.length == 2) {
            Player player = Bukkit.getPlayer(args[1]);
            if (player != null) {
                HammerUser hammerUser = HammerUser.getUser(player);
                Player targetPlayer = hammerUser.getTargetPlayer();
                if (targetPlayer != null) {
                    if (hammerUser.canUseMagicStick()) {
                        List<Object> list = Utils.getRandomPotionEffect();
                        targetPlayer.addPotionEffect(new PotionEffect((PotionEffectType) list.get(0), ConfigManager.RANDOM_EFFECT_DURATION_TICKS, ConfigManager.RANDOM_EFFECT_AMPLIFIER));
                        HammerCore.getInstance().getMessageManager().send(targetPlayer,
                                "admin.random-effect-target",
                                Map.of("player", hammerUser.getPlayer().getName(), "effect", (String) list.get(1)));
                        HammerCore.getInstance().getMessageManager().send(hammerUser.getPlayer(),
                                "admin.random-effect-source",
                                Map.of("target", targetPlayer.getName(), "effect", (String) list.get(1)));
                        hammerUser.useMagicStick();
                    } else {
                        HammerCore.getInstance().getMessageManager().send(hammerUser.getPlayer(),
                                "admin.no-magic", Map.of());
                    }
                }
            }
            return true;
        }
        if (action.equals("remove-main-hand") && args.length == 2) {
            Player player = Bukkit.getPlayer(args[1]);
            if (player != null) {
                Player target = HammerUser.getUser(player).getTargetPlayer();
                if (target != null) {
                    ItemStack itemStack = target.getInventory().getItemInMainHand();
                    ItemStack newItemStack = itemStack.clone();
                    if (itemStack.getType() != Material.AIR) {
                        itemStack.setAmount(0);
                        Random random = new Random();
                        if (target.getLocation().getWorld() != null) {
                            Location dropLocation = target.getLocation().add(random.nextInt(1, 3), 1, random.nextInt(1, 3));
                            target.getLocation().getWorld().dropItem(dropLocation, newItemStack);
                            if (OptionalPlugins.enabled("CoreProtect")) {
                                try {
                                    CoreProtectLogging.itemDrop(dropLocation, target.getName(), newItemStack);
                                } catch (RuntimeException | LinkageError ignored) {
                                    // CoreProtect logging is best-effort.
                                }
                            }
                        }
                        String disarmed = HammerCore.getInstance().getMessageManager().raw("admin.disarmed");
                        if (disarmed != null) player.sendMessage(disarmed);
                    }
                }
            }
            return true;
        }
        if (action.equals("sonic-boom") && args.length == 2) {
            Player player = Bukkit.getPlayer(args[1]);
            if (player != null) {
                Snowball snowball = player.launchProjectile(Snowball.class);
                snowball.setMetadata("hammercore", new FixedMetadataValue(HammerCore.getInstance(), "sonic-boom"));
                snowball.setVelocity(player.getLocation().getDirection().normalize().multiply(ConfigManager.SONIC_BOOM_VELOCITY));
                int[] num = {ConfigManager.SONIC_BOOM_STEPS};
                io.papermc.paper.threadedregions.scheduler.ScheduledTask[] holder = new io.papermc.paper.threadedregions.scheduler.ScheduledTask[1];
                holder[0] = Scheduler.runEntityTimer(HammerCore.getInstance(), snowball, () -> {
                    if (!snowball.isValid()) { Scheduler.cancel(holder[0]); return; }
                    Location location = snowball.getLocation();
                    if (location.getWorld() != null) {
                        location.getWorld().spawnParticle(Particle.SONIC_BOOM, location, ConfigManager.SONIC_BOOM_PARTICLE_COUNT);
                        location.getWorld().playSound(location, Sound.ENTITY_WARDEN_SONIC_BOOM, ConfigManager.SONIC_BOOM_SOUND_VOLUME, ConfigManager.SONIC_BOOM_SOUND_PITCH);
                    }
                    if (num[0] == 0) { snowball.remove(); Scheduler.cancel(holder[0]); }
                    num[0]--;
                }, 1L, ConfigManager.SONIC_BOOM_INTERVAL_TICKS);
            }
            return true;
        }
        if (action.equals("give-levitation-effect") && args.length == 2) {
            Player player = Bukkit.getPlayer(args[1]);
            if (player != null) {
                Player target = HammerUser.getUser(player).getTargetPlayer();
                if (target != null) {
                    target.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, ConfigManager.LEVITATION_DURATION_TICKS, ConfigManager.LEVITATION_AMPLIFIER));
                    String levitated = HammerCore.getInstance().getMessageManager().raw("admin.levitated");
                    if (levitated != null) player.sendMessage(levitated);
                }
            }
            return true;
        }
        return true;
    }

    @Nullable
    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 1) {
            List<String> returnList = new ArrayList<>(Arrays.asList(commandList));
            returnList.removeIf(s -> !s.startsWith(args[0]) || !sender.hasPermission("hammercore.admin." + s));
            return returnList;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("talk") && sender.hasPermission("hammercore.admin.talk")) {
            return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        }
        return List.of();
    }

    private static final class CoreProtectLogging {
        static void itemDrop(Location location, String player, ItemStack item) {
            var coreProtect = CoreProtect.getInstance();
            if (coreProtect != null && coreProtect.getAPI().isEnabled()) {
                PlayerDropItemListener.playerDropItem(location, player, item);
            }
        }
    }
}
