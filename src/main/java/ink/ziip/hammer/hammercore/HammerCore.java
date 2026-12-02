package ink.ziip.hammer.hammercore;

import ink.ziip.hammer.hammercore.api.object.location.WoodLocation;
import ink.ziip.hammer.hammercore.api.object.user.HammerUser;
import ink.ziip.hammer.hammercore.api.manager.BaseManager;
import ink.ziip.hammer.hammercore.api.util.OptionalPlugins;
import ink.ziip.hammer.hammercore.feature.nexo.NexoIntegration;
import ink.ziip.hammer.hammercore.manager.*;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.function.Supplier;
import java.util.logging.Level;

public final class HammerCore extends JavaPlugin {

    private static HammerCore instance;
    private ConfigManager configManager;
    private MessageManager messageManager;
    private CommandManager commandManager;
    private BaseManager packetListenerManager;
    private BaseManager placeholderExpansionManager;
    private TaskManager taskManager;
    private ListenerManager listenerManager;
    private FeatureManager featureManager;
    private NexoIntegration nexoIntegration;
    private volatile CoreConfiguration configuration;

    public HammerCore() {
        instance = this;
    }

    @Override
    public void onEnable() {
        // Configuration and messages are always loaded so /hammercore reload can recover a disabled plugin.
        configManager = new ConfigManager();
        messageManager = new MessageManager();
        loadConfiguration();
        featureManager = new FeatureManager(this);

        commandManager = new CommandManager();
        commandManager.load();

        nexoIntegration = new NexoIntegration(this);
        nexoIntegration.start();

        if (!Boolean.TRUE.equals(ConfigManager.SETTINGS_ENABLED)) {
            getLogger().info("HammerCore features are disabled via settings.enabled; use /hammercore reload after enabling.");
            return;
        }

        startFeatures();
    }

    @Override
    public void onDisable() {
        if (nexoIntegration != null) nexoIntegration.stop();
        if (featureManager != null) featureManager.unload();
        if (listenerManager != null) listenerManager.unload();
        if (taskManager != null) taskManager.unload();
        stopOptional("ProtocolLib", packetListenerManager);
        stopOptional("PlaceholderAPI", placeholderExpansionManager);
        if (commandManager != null) commandManager.unload();

        HammerUser.cleanHammerUsers();
        WoodLocation.cleanWoods();
    }

    public static HammerCore getInstance() {
        return instance;
    }

    public MessageManager getMessageManager() {
        return messageManager;
    }

    public ConfigManager getConfigManager() {
        return configManager;
    }

    public FeatureManager getFeatureManager() {
        return featureManager;
    }

    @Override
    public FileConfiguration getConfig() {
        CoreConfiguration current = configuration;
        return current == null ? super.getConfig() : current.settings();
    }

    private void loadConfiguration() {
        CoreConfiguration candidate = CoreConfiguration.load(this);
        configManager.apply(candidate.settings());
        messageManager.apply(candidate.messages());
        configuration = candidate;
    }

    /** Reloads YAML, messages, permissions and re-registers listeners and tasks. */
    public synchronized void reloadRuntimeConfiguration() {
        loadConfiguration();
        featureManager.unload();
        if (listenerManager != null) listenerManager.unload();
        if (taskManager != null) taskManager.unload();
        stopOptional("ProtocolLib", packetListenerManager);
        stopOptional("PlaceholderAPI", placeholderExpansionManager);
        packetListenerManager = null;
        placeholderExpansionManager = null;
        nexoIntegration.refreshGameplay();

        if (!Boolean.TRUE.equals(ConfigManager.SETTINGS_ENABLED)) {
            getLogger().info("HammerCore features are disabled via settings.enabled.");
            return;
        }

        startFeatures();
        if (ConfigManager.SETTINGS_DEBUG) {
            getLogger().info("Reloaded HammerCore configuration and messages.");
        }
    }

    private void startFeatures() {
        placeholderExpansionManager = startOptional("PlaceholderAPI", () -> new PlaceholderExpansionManager());
        packetListenerManager = startOptional("ProtocolLib", () -> new PacketListenerManager());
        if (taskManager == null) taskManager = new TaskManager();
        taskManager.load();
        if (listenerManager == null) listenerManager = new ListenerManager();
        listenerManager.load();
        featureManager.load();
    }

    private BaseManager startOptional(String name, Supplier<BaseManager> factory) {
        if (!OptionalPlugins.enabled(name)) return null;
        BaseManager manager = null;
        try {
            manager = factory.get();
            manager.load();
            return manager;
        } catch (RuntimeException | LinkageError exception) {
            stopOptional(name, manager);
            getLogger().log(Level.WARNING, "Could not enable the optional " + name + " integration", exception);
            return null;
        }
    }

    private void stopOptional(String name, BaseManager manager) {
        if (manager == null) return;
        try {
            manager.unload();
        } catch (RuntimeException | LinkageError exception) {
            getLogger().log(Level.WARNING, "Could not clean up the optional " + name + " integration", exception);
        }
    }
}
