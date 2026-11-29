package ink.ziip.hammer.hammercore.command.sub;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.command.BaseSubCommand;
import ink.ziip.hammer.hammercore.api.object.user.HammerUser;
import ink.ziip.hammer.hammercore.api.util.Scheduler;
import ink.ziip.hammer.hammercore.api.util.Utils;
import ink.ziip.hammer.hammercore.manager.ConfigManager;
import net.coreprotect.CoreProtect;
import net.coreprotect.CoreProtectAPI;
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

    /** Resolved lazily so CoreProtect remains a true optional dependency. */
    private static CoreProtectAPI coreProtectAPI;
    private static boolean coreProtectResolved;

    private static CoreProtectAPI coreProtectApi() {
        if (!coreProtectResolved) {
            coreProtectResolved = true;
            try {
                if (Bukkit.getPluginManager().getPlugin("CoreProtect") != null) {
                    coreProtectAPI = CoreProtect.getInstance().getAPI();
                }
            } catch (Throwable ignored) {
                coreProtectAPI = null;
            }
        }
        return coreProtectAPI;
    }
    private final String[] commandList = {"talk", "give-random-effect", "give-levitation-effect", "remove-main-hand", "sonic-boom"};

    public AdminCommand() { super("admin"); }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length < 1) return true;
        if (args[0].equals("talk") && args.length == 3) {
            Player player = Bukkit.getPlayer(args[1]);
            if (player != null) player.chat(args[2]);
            return true;
        }
        if (args[0].equals("give-random-effect") && args.length == 2) {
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
        if (args[0].equals("remove-main-hand") && args.length == 2) {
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
                            CoreProtectAPI coreProtect = coreProtectApi();
                            if (coreProtect != null) {
                                try {
                                    PlayerDropItemListener.playerDropItem(dropLocation, target.getName(), newItemStack);
                                } catch (Throwable ignored) {
                                    // CoreProtect logging is best-effort.
                                }
                            }
                        }
                        String disarmed = HammerCore.getInstance().getMessageManager().raw("admin.disarmed");
                        if (disarmed != null) player.chat(disarmed);
                    }
                }
            }
            return true;
        }
        if (args[0].equals("sonic-boom") && args.length == 2) {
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
        if (args[0].equals("give-levitation-effect") && args.length == 2) {
            Player player = Bukkit.getPlayer(args[1]);
            if (player != null) {
                Player target = HammerUser.getUser(player).getTargetPlayer();
                if (target != null) {
                    target.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, ConfigManager.LEVITATION_DURATION_TICKS, ConfigManager.LEVITATION_AMPLIFIER));
                    String levitated = HammerCore.getInstance().getMessageManager().raw("admin.levitated");
                    if (levitated != null) player.chat(levitated);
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
            returnList.removeIf(s -> !s.startsWith(args[0]));
            return returnList;
        }
        if (args[0].equals("talk") && args.length == 2) return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        return Collections.singletonList("");
    }
}
