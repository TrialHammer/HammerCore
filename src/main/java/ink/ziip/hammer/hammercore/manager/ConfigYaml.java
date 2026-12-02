package ink.ziip.hammer.hammercore.manager;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Set;
import java.util.function.ObjIntConsumer;
import java.util.logging.Logger;

/** Shared YAML parsing and version/merge rules. Use the workspace sync tool to propagate changes. */
final class ConfigYaml {
    private ConfigYaml() {
    }

    static byte[] resource(JavaPlugin plugin, String name) throws IOException {
        try (var resource = plugin.getResource(name)) {
            if (resource == null) throw new IOException("Missing bundled resource " + name);
            return resource.readAllBytes();
        }
    }

    static YamlConfiguration parse(byte[] bytes, String name) throws IOException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.options().parseComments(true);
        try {
            yaml.loadFromString(ConfigDisk.utf8(bytes));
            return yaml;
        } catch (InvalidConfigurationException | java.nio.charset.CharacterCodingException e) {
            // Parser diagnostics can contain the value of a secret on the offending line.
            throw new IOException(name + " is not valid UTF-8 YAML");
        }
    }

    static int version(ConfigurationSection config, String path) throws IOException {
        int split = path.lastIndexOf('.');
        if (split >= 0) {
            String parent = path.substring(0, split);
            if (config.contains(parent, true) && !config.isConfigurationSection(parent)) {
                throw new IOException(parent + " must be a YAML map");
            }
        }
        Object raw = config.get(path);
        if (raw == null) return 0;
        if (raw instanceof Integer version && version >= 0) return version;
        throw new IOException(path + " must be a non-negative integer");
    }

    static boolean mergeMissing(ConfigurationSection target, ConfigurationSection defaults, Set<String> ignored) {
        return mergeMissing(target, defaults, ignored, "");
    }

    private static boolean mergeMissing(ConfigurationSection target, ConfigurationSection defaults,
                                        Set<String> ignored, String parent) {
        boolean changed = false;
        for (String key : defaults.getKeys(false)) {
            String path = parent.isEmpty() ? key : parent + "." + key;
            if (ignored.contains(path)) continue;
            Object fallback = defaults.get(key);
            boolean present = target.contains(key, true);
            if (fallback instanceof ConfigurationSection section) {
                ConfigurationSection nested = present ? target.getConfigurationSection(key) : target.createSection(key);
                if (nested != null) changed |= mergeMissing(nested, section, ignored, path);
            } else if (!present) {
                target.set(key, fallback);
            }
            if (!present) {
                target.setComments(key, defaults.getComments(key));
                target.setInlineComments(key, defaults.getInlineComments(key));
                changed = true;
            }
        }
        return changed;
    }

    static Prepared prepare(Path file, byte[] bundled, String versionKey, Set<String> ignored,
                            ObjIntConsumer<YamlConfiguration> migration) throws IOException {
        String name = file.getFileName().toString();
        ConfigDisk.Snapshot disk = ConfigDisk.read(file);
        YamlConfiguration defaults = parse(bundled, "bundled " + name);
        int current = version(defaults, versionKey);
        if (current == 0) throw new IOException("Missing schema version in bundled " + name);
        if (!disk.exists()) return new Prepared(defaults, disk, bundled, 0);

        YamlConfiguration yaml = parse(disk.original(), name);
        int installed = version(yaml, versionKey);
        if (installed > current) throw new IOException(name + " uses schema " + installed + ", supported up to " + current);
        if (installed < current) migration.accept(yaml, installed);
        mergeMissing(yaml, defaults, ignored);
        yaml.set(versionKey, current);
        return new Prepared(yaml, disk, installed < current ? serialize(yaml) : null, installed);
    }

    static byte[] serialize(YamlConfiguration config) {
        return config.saveToString().getBytes(StandardCharsets.UTF_8);
    }

    record Prepared(YamlConfiguration yaml, ConfigDisk.Snapshot disk, byte[] replacement, int from) {
        void save(Logger logger) throws IOException {
            Path backup = disk.save(replacement, ".v" + from);
            if (backup != null) logger.info("Backed up upgraded YAML to " + backup.getFileName());
        }
    }
}
