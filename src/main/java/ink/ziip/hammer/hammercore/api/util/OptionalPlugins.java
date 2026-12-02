package ink.ziip.hammer.hammercore.api.util;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.wrappers.EnumWrappers;
import com.comphenix.protocol.wrappers.WrappedChatComponent;
import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/** External API access lives behind availability checks and optional linkage boundaries. */
public final class OptionalPlugins {
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private OptionalPlugins() {
    }

    public static boolean enabled(String name) {
        return Bukkit.getPluginManager().isPluginEnabled(name);
    }

    public static String placeholders(OfflinePlayer player, String text) {
        if (enabled("PlaceholderAPI")) {
            try {
                return Placeholders.resolve(player, text);
            } catch (RuntimeException | LinkageError exception) {
                report("PlaceholderAPI", exception);
            }
        }
        return text;
    }

    public static boolean bedrock(UUID uuid, boolean connected) {
        if (uuid != null && enabled("floodgate")) {
            try {
                return Bedrock.matches(uuid, connected);
            } catch (RuntimeException | LinkageError exception) {
                report("floodgate", exception);
            }
        }
        return false;
    }

    public static void actionBar(Player player, String text, boolean filtered) {
        if (enabled("ProtocolLib")) {
            try {
                Packets.send(player, text, filtered);
                return;
            } catch (RuntimeException | LinkageError exception) {
                report("ProtocolLib", exception);
            }
        }
        player.sendActionBar(text);
    }

    private static void report(String name, Throwable exception) {
        if (REPORTED.add(name)) {
            Bukkit.getLogger().log(Level.WARNING, "HammerCore is using its fallback for " + name, exception);
        }
    }

    private static final class Placeholders {
        static String resolve(OfflinePlayer player, String text) {
            return PlaceholderAPI.setPlaceholders(player, text);
        }
    }

    private static final class Bedrock {
        static boolean matches(UUID uuid, boolean connected) {
            FloodgateApi api = FloodgateApi.getInstance();
            return api != null && (connected ? api.isFloodgatePlayer(uuid) : api.isFloodgateId(uuid));
        }
    }

    private static final class Packets {
        static void send(Player player, String text, boolean filtered) {
            var manager = ProtocolLibrary.getProtocolManager();
            var packet = manager.createPacket(PacketType.Play.Server.SYSTEM_CHAT);
            var integers = packet.getIntegers();
            if (integers.size() == 1) {
                integers.write(0, (int) EnumWrappers.ChatType.GAME_INFO.getId());
            } else {
                packet.getBooleans().write(0, true);
            }
            packet.getChatComponents().write(0, WrappedChatComponent.fromLegacyText(text));
            if (filtered) packet.setMeta("signed", true);
            manager.sendServerPacket(player, packet);
        }
    }
}
