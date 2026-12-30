package ink.ziip.hammer.hammercore.feature.nexo;

import com.nexomc.nexo.api.events.NexoMechanicsRegisteredEvent;
import ink.ziip.hammer.hammercore.feature.nexo.block.NexoNoteBlocks;
import ink.ziip.hammer.hammercore.feature.nexo.catalog.NexoFabricLoom;
import ink.ziip.hammer.hammercore.feature.nexo.catalog.NexoRecipeCatalog;
import ink.ziip.hammer.hammercore.feature.nexo.furniture.NexoFurnitureProtection;
import ink.ziip.hammer.hammercore.feature.nexo.gate.NexoMineCartGate;
import ink.ziip.hammer.hammercore.feature.nexo.glyph.NexoBuiltinGlyphs;
import ink.ziip.hammer.hammercore.feature.nexo.glyph.NexoShiftPackets;

import org.bukkit.ChatColor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.logging.Level;

/** Keeps all optional Nexo class references behind the plugin-availability check. */
public final class NexoIntegration {
    private final JavaPlugin core;
    private Listener mechanicsReloadListener;
    private Listener furniture;
    private Listener fabricLoom;
    private NexoMineCartGate mineCartGate;
    private Runnable stopShiftPackets;
    private NexoNoteBlocks noteBlocks;

    public NexoIntegration(JavaPlugin core) {
        this.core = core;
    }

    public void start() {
        Plugin nexo = plugin("Nexo");
        if (nexo != null && nexo.isEnabled() && plugin("InnovaGlyphCompat") == null) {
            try {
                NexoBuiltinGlyphs.install(core);
            } catch (RuntimeException | LinkageError | ReflectiveOperationException e) {
                core.getLogger().log(Level.WARNING, "Could not install the Innova Nexo built-in glyph layout", e);
            }
        } else if (plugin("InnovaGlyphCompat") != null) {
            core.getLogger().warning("Remove the old InnovaGlyphCompat.jar before using HammerCore's Nexo glyph integration.");
        }
        if (nexo != null && nexo.isEnabled()) {
            try {
                if (NexoBuiltinGlyphs.isInnovaLayout()) {
                    Plugin packetEvents = plugin("packetevents");
                    if (packetEvents != null && packetEvents.isEnabled()) {
                        stopShiftPackets = NexoShiftPackets.register(core.getLogger());
                        core.getLogger().info("Explicit Innova Nexo shift fonts enabled for menus, chat and HUD.");
                    } else {
                        core.getLogger().warning("PacketEvents is unavailable; legacy Innova text will use the default font.");
                    }
                }
            } catch (RuntimeException | LinkageError e) {
                core.getLogger().log(Level.WARNING, "Could not enable explicit Innova shift fonts", e);
            }
            try {
                mechanicsReloadListener = new MechanicsReloadBridge();
                core.getServer().getPluginManager().registerEvents(mechanicsReloadListener, core);
            } catch (RuntimeException | LinkageError e) {
                mechanicsReloadListener = null;
                core.getLogger().log(Level.WARNING, "Could not bind Nexo mechanics reload listener", e);
            }
        }
        refreshGameplay();
    }

    public void refreshGameplay() {
        stopGameplay();
        var command = core.getCommand("innovacatalog");
        command.setTabCompleter((sender, cmd, alias, args) -> java.util.List.of());
        command.setExecutor((sender, cmd, alias, args) -> {
            sender.sendMessage(ChatColor.GRAY + "当前服务器未启用 Innova 配方目录。");
            return true;
        });
        Plugin nexo = plugin("Nexo");
        if (nexo == null || !nexo.isEnabled() || !core.getConfig().getBoolean("settings.enabled", true)) return;
        installNoteBlocks(nexo);
        try {
            mineCartGate = new NexoMineCartGate(core);
            mineCartGate.installPresetIfNeeded(nexo.getDataFolder());
            core.getServer().getPluginManager().registerEvents(mineCartGate, core);
        } catch (RuntimeException | LinkageError e) {
            if (mineCartGate != null) {
                HandlerList.unregisterAll(mineCartGate);
                mineCartGate.cleanup();
                mineCartGate = null;
            }
            core.getLogger().log(Level.WARNING, "Could not enable Nexo minecart gate integration", e);
        }
        if (plugin("InnovaNativeCompat") != null) {
            core.getLogger().warning("Remove the old InnovaNativeCompat.jar to activate HammerCore's furniture protection and recipe catalogue.");
            return;
        }
        try {
            var catalog = new NexoRecipeCatalog(core, nexo.getDataFolder());
            furniture = new NexoFurnitureProtection();
            core.getServer().getPluginManager().registerEvents(furniture, core);
            fabricLoom = new NexoFabricLoom(core);
            core.getServer().getPluginManager().registerEvents(fabricLoom, core);
            command.setExecutor(catalog);
            core.getLogger().info("Nexo furniture ownership and Innova recipe catalogue enabled.");
        } catch (RuntimeException | LinkageError e) {
            stopGameplay();
            core.getLogger().log(Level.WARNING, "Could not enable Nexo gameplay integration", e);
        }
    }

    private void installNoteBlocks(Plugin nexo) {
        if (noteBlocks != null) {
            noteBlocks.close();
            noteBlocks = null;
        }
        try {
            boolean enabled = core.getConfig().getBoolean("nexo.note-blocks-enabled", true);
            var sites = core.getConfig().getList("nexo.vanilla-note-blocks", java.util.List.of());
            boolean automatic = core.getConfig().getBoolean("nexo.automatic-redstone", false);
            noteBlocks = NexoNoteBlocks.install(core, nexo, sites, automatic, enabled);
            if (noteBlocks != null) {
                if (noteBlocks.isIsolatedMode()) {
                    core.getLogger().info("Enabled state-isolated vanilla note blocks with Nexo (zero custom-block state overlap; "
                            + sites.size() + " legacy locations tracked).");
                } else {
                    core.getLogger().warning("Paper block-updates.disable-noteblock-updates is false! "
                            + "Set it to true in config/paper-global.yml so vanilla note blocks never flash into Nexo custom blocks. "
                            + "Fallback redstone filter active (" + sites.size() + " locations, automatic=" + automatic + ").");
                }
            }
        } catch (RuntimeException | LinkageError e) {
            core.getLogger().log(Level.WARNING, "Could not enable vanilla note block integration with Nexo", e);
        }
    }

    public void stop() {
        if (mechanicsReloadListener != null) {
            HandlerList.unregisterAll(mechanicsReloadListener);
            mechanicsReloadListener = null;
        }
        if (stopShiftPackets != null) {
            stopShiftPackets.run();
            stopShiftPackets = null;
        }
        stopGameplay();
    }

    private void stopGameplay() {
        if (noteBlocks != null) {
            noteBlocks.close();
            noteBlocks = null;
        }
        if (mineCartGate != null) {
            HandlerList.unregisterAll(mineCartGate);
            mineCartGate.cleanup();
            mineCartGate = null;
        }
        if (furniture != null) HandlerList.unregisterAll(furniture);
        furniture = null;
        if (fabricLoom != null) HandlerList.unregisterAll(fabricLoom);
        fabricLoom = null;
    }

    private Plugin plugin(String name) {
        return core.getServer().getPluginManager().getPlugin(name);
    }

    private final class MechanicsReloadBridge implements Listener {
        @EventHandler
        public void onMechanicsRegistered(NexoMechanicsRegisteredEvent event) {
            Plugin nexo = plugin("Nexo");
            if (nexo != null && nexo.isEnabled() && core.getConfig().getBoolean("settings.enabled", true)) {
                installNoteBlocks(nexo);
            }
        }
    }
}
