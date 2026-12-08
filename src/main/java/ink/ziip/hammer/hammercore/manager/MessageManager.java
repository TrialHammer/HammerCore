package ink.ziip.hammer.hammercore.manager;

import ink.ziip.hammer.hammercore.api.util.Utils;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * All player-facing text is loaded from {@code messages.yml}. The resource
 * bundled in the jar acts as the default set, so no user-visible strings are
 * hardcoded in Java.
 */
public class MessageManager {

    private FileConfiguration config;

    public static String NO_PERMISSION;
    public static String DRINKING_ALCOHOL_IS_BAD_FOR_YOUR_HEALTH;
    public static String MENG_PO_SOUP_TIPS;
    public static String WHAT_ARE_YOU_DOING;
    public static String NO_ENTITY_WAS_TARGETED;
    public static String INVALID_CHARACTERS;

    public void apply(FileConfiguration candidate) {
        config = candidate;
        loadMessages();
    }

    /** Move recognized legacy keys while preserving explicitly customised messages.yml values. */
    static boolean migrateLegacyMessages(FileConfiguration legacyConfig, FileConfiguration messages,
                                         FileConfiguration bundled) {
        var section = legacyConfig.getConfigurationSection("message");
        if (section == null) return false;

        Map<String, String> mapping = Map.of(
                "no-permission", "command.no-permission",
                "what-are-you-doing", "command.what-are-you-doing",
                "no-entity-was-targeted", "command.no-entity-targeted",
                "drinking-alcohol-is-bad-for-your-health", "brewery.drinking-warning",
                "meng-po-soup-tips", "brewery.meng-po-soup");

        // A legacy config.yml value is a real server-owner setting; a messages.yml
        // entry that still equals the bundled default is only a default. Prefer the
        // legacy value, but never overwrite text the owner already customised.
        boolean dirty = false;
        for (var entry : mapping.entrySet()) {
            if (!(section.get(entry.getKey()) instanceof String legacyValue)) continue;
            String target = entry.getValue();
            String current = messages.getString(target);
            String defaultText = bundled.getString(target);
            if (current == null || current.equals(defaultText)) messages.set(target, legacyValue);
            section.set(entry.getKey(), null);
            dirty = true;
        }
        if (dirty && section.getKeys(false).isEmpty()) legacyConfig.set("message", null);
        return dirty;
    }

    private void loadMessages() {
        NO_PERMISSION = text("command.no-permission");
        WHAT_ARE_YOU_DOING = text("command.what-are-you-doing");
        NO_ENTITY_WAS_TARGETED = text("command.no-entity-targeted");
        DRINKING_ALCOHOL_IS_BAD_FOR_YOUR_HEALTH = text("brewery.drinking-warning");
        MENG_PO_SOUP_TIPS = text("brewery.meng-po-soup");
        INVALID_CHARACTERS = text("util.invalid-characters");
    }

    /** Returns the configured, colour-translated text, or an empty string when absent. */
    public String text(String key) {
        String value = config.getString(key);
        return value == null ? "" : Utils.translateColorCodes(value);
    }

    public String format(String key, Map<String, String> placeholders) {
        String value = text(key);
        for (var entry : placeholders.entrySet()) {
            value = value.replace("%" + entry.getKey() + "%", entry.getValue());
        }
        return value;
    }

    /** Returns the configured, colour-translated list, or an empty list when absent. */
    public List<String> lines(String key) {
        List<String> values = config.getStringList(key);
        List<String> result = new ArrayList<>(values.size());
        for (String value : values) {
            result.add(Utils.translateColorCodes(value));
        }
        return result;
    }

    /** Returns the configured raw value or {@code null} when absent. */
    public String raw(String key) {
        return config.getString(key);
    }

    public void send(org.bukkit.command.CommandSender sender, String key, Map<String, String> placeholders) {
        String message = format(key, placeholders);
        if (!message.isBlank()) sender.sendMessage(message);
    }
}
