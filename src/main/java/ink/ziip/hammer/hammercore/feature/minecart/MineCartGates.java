package ink.ziip.hammer.hammercore.feature.minecart;

import ink.ziip.hammer.hammercore.HammerCore;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Registered gate blocks.
 *
 * <p>A gate is identified by its position and the block type standing there, not
 * by any plugin-specific block id. The server can therefore put a Nexo custom
 * block on a registered position for looks, while a local test server can use
 * any vanilla block and exercise the exact same code path.</p>
 */
public final class MineCartGates {

    private static final String FILE_NAME = "minecart-gates.yml";
    private static final String ROOT = "gates";
    /** Entries are stored as {@code world|x|y|z|MATERIAL}. */
    private static final String SEPARATOR = "\\|";
    private static final Map<String, String> gates = new ConcurrentHashMap<>();
    private static Path file;

    private MineCartGates() {
    }

    public static void load(Path dataFolder) {
        gates.clear();
        file = dataFolder.resolve(FILE_NAME);
        if (!Files.isRegularFile(file)) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file.toFile());
        } catch (IOException | InvalidConfigurationException exception) {
            // A broken registry must not block startup; gates can be re-added.
            warn("Could not read " + FILE_NAME + "; no gates registered", exception);
            return;
        }
        for (String entry : yaml.getStringList(ROOT)) {
            String[] parts = entry.split(SEPARATOR, 5);
            if (parts.length != 5 || parts[4].isBlank()) {
                continue;
            }
            try {
                gates.put(key(parts[0], Integer.parseInt(parts[1]), Integer.parseInt(parts[2]),
                        Integer.parseInt(parts[3])), parts[4]);
            } catch (NumberFormatException ignored) {
                // Skip malformed entries instead of failing the whole registry.
            }
        }
    }

    /** Position key shared by the listener, the command and the registry. */
    public static String key(String world, int x, int y, int z) {
        return world + "|" + x + "|" + y + "|" + z;
    }

    /** True when this position is registered and still holds the recorded block. */
    public static boolean isGate(String key, String material) {
        return material.equals(gates.get(key));
    }

    public static void add(String key, String material) {
        gates.put(key, material);
        save();
    }

    public static boolean remove(String key) {
        boolean removed = gates.remove(key) != null;
        if (removed) {
            save();
        }
        return removed;
    }

    public static int size() {
        return gates.size();
    }

    private static void save() {
        if (file == null) {
            return;
        }
        List<String> entries = new ArrayList<>(gates.size());
        gates.forEach((key, material) -> entries.add(key + "|" + material));
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set(ROOT, entries);
        try {
            Files.createDirectories(file.getParent());
            yaml.save(file.toFile());
        } catch (IOException exception) {
            // The in-memory registry still works; only the next restart is affected.
            warn("Could not write " + FILE_NAME, exception);
        }
    }

    private static void warn(String message, Exception exception) {
        HammerCore core = HammerCore.getInstance();
        if (core != null) {
            core.getLogger().log(Level.WARNING, message, exception);
        }
    }
}
