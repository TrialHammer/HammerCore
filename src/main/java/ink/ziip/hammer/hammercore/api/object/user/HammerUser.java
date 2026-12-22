package ink.ziip.hammer.hammercore.api.object.user;

import ink.ziip.hammer.hammercore.api.util.OptionalPlugins;
import ink.ziip.hammer.hammercore.api.util.Utils;
import lombok.Data;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import org.jetbrains.annotations.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Data
public class HammerUser {

    private static final Map<UUID, HammerUser> users = new ConcurrentHashMap<>();

    @Nullable
    private final Player player;
    private final OfflinePlayer offlinePlayer;
    private final UUID playerUUID;
    private final CommandSender commandSender;

    private Long actionBarSendingTime = System.currentTimeMillis();
    private Long messageSendingTime = System.currentTimeMillis();

    private boolean landmarkMaintenance;

    public boolean isMaintainingLandmarks() {
        return landmarkMaintenance && player != null && player.hasPermission("hammercore.admin")
                && player.hasPermission("hammercore.admin.landmark");
    }

    public boolean toggleLandmarkMaintenance() {
        landmarkMaintenance = !landmarkMaintenance;
        return landmarkMaintenance;
    }

    private int magicStickUsingTimes = 0;
    private Long magicStickPendingTime = 0L;

    @Getter
    @Setter
    private boolean removeMineCartOnLeaving = true;

    @Getter
    @Setter
    private Long dropItemsTime = 0L;

    public boolean canUseMagicStick() {
        return System.currentTimeMillis() - magicStickPendingTime > ink.ziip.hammer.hammercore.manager.ConfigManager.magicStickCooldownMillis();
    }

    public void useMagicStick() {
        magicStickUsingTimes++;

        if (magicStickUsingTimes == ink.ziip.hammer.hammercore.manager.ConfigManager.magicStickUses()) {
            magicStickPendingTime = System.currentTimeMillis();
            magicStickUsingTimes = 0;
        }
    }

    private HammerUser(@NonNull Player player) {
        this.player = player;
        this.offlinePlayer = player;
        this.playerUUID = player.getUniqueId();
        this.commandSender = player;
    }

    private HammerUser(@NonNull OfflinePlayer offlinePlayer) {
        this.player = offlinePlayer.isOnline() ? offlinePlayer.getPlayer() : null;
        this.offlinePlayer = offlinePlayer;
        this.playerUUID = offlinePlayer.getUniqueId();
        this.commandSender = offlinePlayer.isOnline() ? offlinePlayer.getPlayer() : null;
    }

    private HammerUser(@NonNull UUID uuid) {
        this.playerUUID = uuid;
        this.offlinePlayer = Bukkit.getOfflinePlayer(uuid);
        this.player = offlinePlayer.isOnline() ? offlinePlayer.getPlayer() : null;
        this.commandSender = offlinePlayer.isOnline() ? offlinePlayer.getPlayer() : null;
    }

    private HammerUser(@NonNull CommandSender commandSender) {
        this.commandSender = commandSender;
        this.player = null;
        this.playerUUID = null;
        this.offlinePlayer = null;
    }

    public static HammerUser getUser(@NonNull Player player) {
        return users.compute(player.getUniqueId(), (uuid, known) ->
                known != null && known.player == player ? known : new HammerUser(player));
    }

    public static HammerUser getUser(@NonNull OfflinePlayer offlinePlayer) {
        if (offlinePlayer instanceof Player online) return getUser(online);
        return users.computeIfAbsent(offlinePlayer.getUniqueId(), uuid -> new HammerUser(offlinePlayer));
    }

    public static HammerUser getUser(@NonNull UUID uuid) {
        return users.computeIfAbsent(uuid, HammerUser::new);
    }

    public static HammerUser getUser(@NonNull CommandSender commandSender) {
        if (commandSender instanceof Player)
            return getUser((Player) commandSender);

        return new HammerUser(commandSender);
    }

    public static void removeHammerUser(@NonNull Player player) {
        users.remove(player.getUniqueId());
    }

    public static void removeHammerUser(@NonNull OfflinePlayer offlinePlayer) {
        users.remove(offlinePlayer.getUniqueId());
    }

    public static void removeHammerUser(@NonNull UUID uuid) {
        users.remove(uuid);
    }

    public static void cleanHammerUsers() {
        users.clear();
    }

    public boolean isBedrockPlayer() {
        return OptionalPlugins.bedrock(playerUUID, false);
    }

    public boolean hasPermission(String name) {
        if (player == null)
            return commandSender != null && commandSender.hasPermission(name);

        return player.hasPermission(name);
    }

    public void sendActionBar(String content, boolean filtered) {
        if (player != null) OptionalPlugins.actionBar(player, setPlaceholders(content), filtered);
    }

    public void sendMessage(String content) {
        if (player == null) {
            if (commandSender != null) commandSender.sendMessage(setPlaceholders(content));
            return;
        }

        player.sendMessage(setPlaceholders(content));
    }

    public String setPlaceholders(String content) {
        // Using offlinePlayer to avoid issues
        return Utils.translateColorCodes(OptionalPlugins.placeholders(offlinePlayer, content));
    }

    public Player getTargetPlayer() {
        if (player == null)
            return null;

        return getTarget(player, player.getWorld().getPlayers());
    }

    public Entity getTargetEntity() {
        if (player == null)
            return null;

        double range = ink.ziip.hammer.hammercore.manager.ConfigManager.TARGET_RANGE;
        return getTarget(player, player.getNearbyEntities(range, range, range));
    }

    // Source: https://bukkit.org/threads/get-entity-player-is-looking.300661/#post-2727103
    private <T extends Entity> T getTarget(final Entity entity, final Iterable<T> entities) {
        if (entity == null)
            return null;

        T target = null;
        final Location entityLocation = entity.getLocation();
        final Vector entityVector = entityLocation.toVector();
        final double threshold = ink.ziip.hammer.hammercore.manager.ConfigManager.TARGET_THRESHOLD;

        for (final T other : entities) {
            Vector otherEntityVector = other.getLocation().toVector();

            final Vector n = otherEntityVector.subtract(entityVector);

            boolean targeted = entityLocation.getDirection().normalize().crossProduct(n).lengthSquared() < threshold && n.normalize().dot(entityLocation.getDirection().normalize()) >= 0;
            if (targeted) {

                boolean closed = target == null || target.getLocation().distanceSquared(entityLocation) > other.getLocation().distanceSquared(entityLocation);
                if (closed)
                    target = other;
            }
        }

        return target;
    }
}
