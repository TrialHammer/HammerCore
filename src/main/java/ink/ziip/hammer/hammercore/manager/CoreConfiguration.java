package ink.ziip.hammer.hammercore.manager;

import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Stages both YAML files together before any running manager is changed. */
public record CoreConfiguration(YamlConfiguration settings, YamlConfiguration messages) {
    public static CoreConfiguration load(JavaPlugin plugin) {
        try {
            Path folder = plugin.getDataFolder().toPath();
            var config = Input.read(plugin, folder, "config.yml", "settings.version");
            var messages = Input.read(plugin, folder, "messages.yml", "config-version");
            boolean changed = false;
            boolean migratedMessages = false;
            if (config.upgradeNeeded()) {
                ConfigManager.migrateLegacyConfig(config.yaml);
                changed |= importFeature(plugin, folder, "CauldronInteract", "cauldron-interact",
                        config, List.of("features", "behaviour", "effects"));
                changed |= importFeature(plugin, folder, "ElementTemperature", "element-temperature",
                        config, null);
                migratedMessages = MessageManager.migrateLegacyMessages(config.yaml, messages.yaml, messages.defaults);
                changed |= migratedMessages;
            }
            config.complete();
            messages.complete();
            validate(config.yaml);
            // Save migrated messages first, so the source text survives a later file-write failure.
            messages.save(plugin, migratedMessages);
            config.save(plugin, changed);
            return new CoreConfiguration(config.yaml, messages.yaml);
        } catch (IOException e) {
            throw new IllegalStateException("Could not load or safely upgrade HammerCore configuration: " + e.getMessage(), e);
        }
    }

    private static boolean importFeature(JavaPlugin plugin, Path folder, String oldPlugin, String feature,
                                         Input config, List<String> roots) {
        Path oldFile = folder.resolveSibling(oldPlugin).resolve("config.yml");
        try {
            var disk = ConfigDisk.read(oldFile);
            if (!disk.exists()) return false;
            var legacy = ConfigYaml.parse(disk.original(), oldPlugin + "/config.yml");
            ConfigurationSection defaults = config.defaults.getConfigurationSection(feature);
            if (defaults == null) return false;
            if (config.yaml.contains(feature) && !config.yaml.isConfigurationSection(feature)) return false;
            var current = config.yaml.getConfigurationSection(feature);
            if (current == null) current = config.yaml.createSection(feature);
            return importKnown(current, defaults, legacy, roots);
        } catch (IOException e) {
            plugin.getLogger().warning("Skipped legacy " + oldPlugin + " config: " + e.getMessage());
            return false;
        }
    }

    private static boolean importKnown(ConfigurationSection current, ConfigurationSection defaults,
                                       ConfigurationSection legacy, List<String> roots) {
        boolean changed = false;
        for (String key : defaults.getKeys(false)) {
            if (roots != null && !roots.contains(key)) continue;
            Object previous = legacy.get(key);
            if (previous == null) continue;
            Object expected = defaults.get(key);
            if (previous instanceof ConfigurationSection section && expected instanceof ConfigurationSection def) {
                if (current.contains(key) && !current.isConfigurationSection(key)) continue;
                var nested = current.getConfigurationSection(key);
                if (nested == null) nested = current.createSection(key);
                changed |= importKnown(nested, def, section, null);
            } else if (!current.contains(key)
                    && (expected.getClass().isInstance(previous)
                    || previous instanceof Number && expected instanceof Number)) {
                current.set(key, previous);
                changed = true;
            }
        }
        return changed;
    }

    static void validate(YamlConfiguration yaml) throws IOException {
        for (String path : List.of("info-bar.refresh-ticks", "action-bar.refresh-ticks",
                "util.peeling-recovery.cleanup-interval-ticks", "util.auto-respawn.delay-ticks",
                "admin.sonic-boom.interval-ticks")) {
            if (!(yaml.get(path) instanceof Number) || yaml.getLong(path) < 1) {
                throw new IOException(path + " must be positive");
            }
        }
        for (String path : List.of("world-protection.invalid-chat-pattern", "util.souvenir.general-lore-pattern",
                "util.souvenir.workbench-lore-pattern", "util.souvenir.architecture-lore-pattern",
                "util.souvenir.teleport-lore-pattern", "brewery.wine-lore-pattern")) {
            if (!(yaml.get(path) instanceof String pattern)) throw new IOException(path + " must be a string");
            try {
                Pattern.compile(pattern);
            } catch (IllegalArgumentException e) {
                throw new IOException(path + " is not a valid regular expression");
            }
        }
        try {
            BarColor.valueOf(yaml.getString("info-bar.bar-color", ""));
            BarStyle.valueOf(yaml.getString("info-bar.bar-style", ""));
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid info-bar.bar-color or info-bar.bar-style");
        }
    }

    private record Input(ConfigDisk.Snapshot disk, byte[] bundled, YamlConfiguration defaults,
                         YamlConfiguration yaml, String versionKey, int installed, int current) {
        static Input read(JavaPlugin plugin, Path folder, String name, String key) throws IOException {
            var disk = ConfigDisk.read(folder.resolve(name));
            byte[] bundled = ConfigYaml.resource(plugin, name);
            var defaults = ConfigYaml.parse(bundled, "bundled " + name);
            var yaml = disk.exists() ? ConfigYaml.parse(disk.original(), name) : new YamlConfiguration();
            int installed = ConfigYaml.version(yaml, key);
            int current = ConfigYaml.version(defaults, key);
            if (current == 0 || installed > current) throw new IOException("Unsupported schema in " + name);
            return new Input(disk, bundled, defaults, yaml, key, installed, current);
        }

        boolean upgradeNeeded() {
            return installed < current;
        }

        void complete() {
            ConfigYaml.mergeMissing(yaml, defaults, Set.of(versionKey));
            yaml.set(versionKey, current);
        }

        void save(JavaPlugin plugin, boolean changed) throws IOException {
            if (!upgradeNeeded() && !changed) return;
            byte[] bytes = !disk.exists() && !changed ? bundled : ConfigYaml.serialize(yaml);
            Path backup = disk.save(bytes, ".v" + installed);
            if (backup != null) plugin.getLogger().info("Backed up upgraded YAML to " + backup.getFileName());
        }
    }
}
