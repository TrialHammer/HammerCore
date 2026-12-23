package ink.ziip.hammer.hammercore.feature.minecart.gate;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartStation;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Registered gate blocks, persisted to {@code plugins/HammerCore/minecart-gates.yml}.
 *
 * <p>Base entries keep the backward-compatible {@code world|x|y|z|MATERIAL} list
 * under {@code gates}, while optional Nexo block ids and bound metro station
 * metadata live under {@code metadata.<world|x|y|z>}.</p>
 */
public final class MineCartGates {

    private static final String FILE_NAME = "minecart-gates.yml";
    private static final String ROOT = "gates";
    private static final String METADATA_ROOT = "metadata";
    /** Entries are stored as {@code world|x|y|z|MATERIAL}. */
    private static final String SEPARATOR = "\\|";
    private static final Map<String, Gate> gates = new ConcurrentHashMap<>();
    private static Path file;

    private MineCartGates() {
    }

    /** One registered gate with optional Nexo custom block id and metro station binding. */
    public record Gate(
            String world,
            int x,
            int y,
            int z,
            String material,
            @Nullable String nexoId,
            @Nullable String stationKey,
            @Nullable String stationName,
            @Nullable String lineLabel
    ) {
        public Gate(String world, int x, int y, int z, String material) {
            this(world, x, y, z, material, null, null, null, null);
        }

        public String positionKey() {
            return key(world, x, y, z);
        }

        public boolean hasStation() {
            return stationName != null && !stationName.isBlank();
        }

        public String stationDisplay() {
            if (!hasStation()) {
                return "";
            }
            if (lineLabel != null && !lineLabel.isBlank()) {
                return stationName + " · " + lineLabel;
            }
            return stationName;
        }

        public Gate withStation(@Nullable MineCartStation station) {
            if (station == null) {
                return new Gate(world, x, y, z, material, nexoId, null, null, null);
            }
            return new Gate(world, x, y, z, material, nexoId,
                    station.stationKey(), station.stationName(), station.lineLabel());
        }

        public Gate withStationFields(@Nullable String newKey, @Nullable String newName, @Nullable String newLine) {
            if (newName == null || newName.isBlank()) {
                return new Gate(world, x, y, z, material, nexoId, null, null, null);
            }
            return new Gate(world, x, y, z, material, nexoId,
                    blankToNull(newKey), newName.trim(), blankToNull(newLine));
        }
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
        ConfigurationSection metaRoot = yaml.getConfigurationSection(METADATA_ROOT);
        for (String entry : yaml.getStringList(ROOT)) {
            String[] parts = entry.split(SEPARATOR, 5);
            if (parts.length != 5 || parts[4].isBlank()) {
                continue;
            }
            try {
                int x = Integer.parseInt(parts[1]);
                int y = Integer.parseInt(parts[2]);
                int z = Integer.parseInt(parts[3]);
                String posKey = key(parts[0], x, y, z);
                String nexoId = null;
                String stationKey = null;
                String stationName = null;
                String lineLabel = null;
                if (metaRoot != null) {
                    ConfigurationSection meta = metaRoot.getConfigurationSection(posKey);
                    if (meta != null) {
                        nexoId = blankToNull(meta.getString("nexo-id"));
                        stationKey = blankToNull(meta.getString("station-key"));
                        stationName = blankToNull(meta.getString("station-name"));
                        lineLabel = blankToNull(meta.getString("line-label"));
                    }
                }
                gates.put(posKey, new Gate(parts[0], x, y, z, parts[4], nexoId, stationKey, stationName, lineLabel));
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
    public static boolean isGate(String world, int x, int y, int z, String material) {
        return gateAt(world, x, y, z, material) != null;
    }

    @Nullable
    public static Gate gateAt(String world, int x, int y, int z, String material) {
        Gate gate = gates.get(key(world, x, y, z));
        return gate != null && gate.material().equals(material) ? gate : null;
    }

    @Nullable
    public static Gate get(String world, int x, int y, int z) {
        return gates.get(key(world, x, y, z));
    }

    public static void add(String world, int x, int y, int z, String material) {
        addOrUpdate(world, x, y, z, material, null, null);
    }

    /**
     * Registers or updates a gate block. When updating an existing gate at the
     * same position and {@code station} is null, any previously bound station
     * is preserved so re-saving does not wipe manual bindings.
     */
    public static Gate addOrUpdate(
            String world,
            int x,
            int y,
            int z,
            String material,
            @Nullable String nexoId,
            @Nullable MineCartStation station
    ) {
        String posKey = key(world, x, y, z);
        Gate previous = gates.get(posKey);
        String resolvedNexo = nexoId != null ? blankToNull(nexoId)
                : (previous != null && previous.material().equals(material) ? previous.nexoId() : null);
        Gate updated;
        if (station != null) {
            updated = new Gate(world, x, y, z, material, resolvedNexo,
                    station.stationKey(), station.stationName(), station.lineLabel());
        } else if (previous != null && previous.hasStation()) {
            updated = new Gate(world, x, y, z, material, resolvedNexo,
                    previous.stationKey(), previous.stationName(), previous.lineLabel());
        } else {
            updated = new Gate(world, x, y, z, material, resolvedNexo, null, null, null);
        }
        gates.put(posKey, updated);
        save();
        return updated;
    }

    public static boolean bindStation(String world, int x, int y, int z, @Nullable MineCartStation station) {
        String posKey = key(world, x, y, z);
        Gate existing = gates.get(posKey);
        if (existing == null) {
            return false;
        }
        gates.put(posKey, existing.withStation(station));
        save();
        return true;
    }

    public static boolean unbindStation(String world, int x, int y, int z) {
        return bindStation(world, x, y, z, null);
    }

    public static boolean remove(String world, int x, int y, int z) {
        boolean removed = gates.remove(key(world, x, y, z)) != null;
        if (removed) {
            save();
        }
        return removed;
    }

    /** Counts how many registered gates are bound to a given station name. */
    public static int countForStationName(String stationName) {
        if (stationName == null || stationName.isBlank()) {
            return 0;
        }
        int count = 0;
        for (Gate gate : gates.values()) {
            if (stationName.equalsIgnoreCase(gate.stationName())) {
                count++;
            }
        }
        return count;
    }

    /** Gates in a stable order so list indices stay valid between commands. */
    public static List<Gate> sorted() {
        List<Gate> list = new ArrayList<>(gates.values());
        list.sort(Comparator.comparing(Gate::world)
                .thenComparingInt(Gate::x)
                .thenComparingInt(Gate::y)
                .thenComparingInt(Gate::z));
        return list;
    }

    /** Removes every gate and returns how many were registered. */
    public static int clear() {
        int removed = gates.size();
        gates.clear();
        save();
        return removed;
    }

    public static int size() {
        return gates.size();
    }

    private static void save() {
        if (file == null) {
            return;
        }
        List<Gate> ordered = sorted();
        List<String> entries = new ArrayList<>(ordered.size());
        YamlConfiguration yaml = new YamlConfiguration();
        ConfigurationSection metaRoot = null;
        for (Gate gate : ordered) {
            String posKey = gate.positionKey();
            entries.add(posKey + "|" + gate.material());
            if (gate.nexoId() != null || gate.hasStation()) {
                if (metaRoot == null) {
                    metaRoot = yaml.createSection(METADATA_ROOT);
                }
                ConfigurationSection meta = metaRoot.createSection(posKey);
                if (gate.nexoId() != null) {
                    meta.set("nexo-id", gate.nexoId());
                }
                if (gate.stationKey() != null) {
                    meta.set("station-key", gate.stationKey());
                }
                if (gate.stationName() != null) {
                    meta.set("station-name", gate.stationName());
                }
                if (gate.lineLabel() != null) {
                    meta.set("line-label", gate.lineLabel());
                }
            }
        }
        yaml.set(ROOT, entries);
        try {
            Files.createDirectories(file.getParent());
            yaml.save(file.toFile());
        } catch (IOException exception) {
            // The in-memory registry still works; only the next restart is affected.
            warn("Could not write " + FILE_NAME, exception);
        }
    }

    @Nullable
    private static String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static void warn(String message, Exception exception) {
        HammerCore core = HammerCore.getInstance();
        if (core != null) {
            core.getLogger().log(Level.WARNING, message, exception);
        }
    }
}
