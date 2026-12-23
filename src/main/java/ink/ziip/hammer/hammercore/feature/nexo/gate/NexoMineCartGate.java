package ink.ziip.hammer.hammercore.feature.nexo.gate;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.api.NexoItems;
import com.nexomc.nexo.api.events.custom_block.NexoBlockBreakEvent;
import com.nexomc.nexo.api.events.custom_block.NexoBlockInteractEvent;
import com.nexomc.nexo.api.events.custom_block.NexoBlockPlaceEvent;
import com.nexomc.nexo.mechanics.custom_block.CustomBlockMechanic;
import com.nexomc.nexo.mechanics.custom_block.noteblock.NoteBlockMechanic;
import com.nexomc.nexo.mechanics.custom_block.noteblock.directional.DirectionalBlock;
import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.util.Scheduler;
import ink.ziip.hammer.hammercore.feature.minecart.gate.MineCartGates;
import ink.ziip.hammer.hammercore.feature.minecart.cart.MineCartService;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartStation;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartStatsStore;
import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartTransitManager;
import ink.ziip.hammer.hammercore.manager.ConfigManager;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Optional Nexo custom block integration for minecart turnstile gates.
 *
 * <p>Placing any configured Nexo gate block automatically registers it as a
 * turnstile and binds it to the nearest Dynmap metro station. Directional
 * {@code FURNACE} NoteBlock child variants ({@code _north/_south/_east/_west})
 * are normalized back to their parent item id.</p>
 */
public final class NexoMineCartGate implements Listener {

    private static final String PERMISSION_ADMIN = "hammercore.minecart.admin";
    private static final String PRESET_ITEM_ID = "minecart_gate";
    private static final String PRESET_YAML_RESOURCE = "nexo-preset/minecart_gate.yml";
    private static final Pattern TOP_LEVEL_PRESET_KEY = Pattern.compile(
            "^" + Pattern.quote(PRESET_ITEM_ID) + "\\s*:", Pattern.MULTILINE);
    private static final List<String> PRESET_PACK_FILES = List.of(
            "pack/assets/innova_furniture/models/transit/minecart_gate.json",
            "pack/assets/innova_furniture/textures/transit/gate_base.png",
            "pack/assets/innova_furniture/textures/transit/gate_front.png",
            "pack/assets/innova_furniture/textures/transit/gate_back.png",
            "pack/assets/innova_furniture/textures/transit/gate_side.png",
            "pack/assets/innova_furniture/textures/transit/gate_top.png"
    );

    private final JavaPlugin core;
    private boolean registeredExternalPreset;

    public NexoMineCartGate(JavaPlugin core) {
        this.core = core;
    }

    public void installPresetIfNeeded(File nexoDataFolder) {
        if (!ConfigManager.MINECART_NEXO_GATE_ENABLED || !ConfigManager.MINECART_NEXO_INSTALL_PRESET) {
            return;
        }
        Path nexoRoot = nexoDataFolder.toPath();
        for (String rel : PRESET_PACK_FILES) {
            Path target = nexoRoot.resolve(rel);
            if (Files.exists(target)) {
                continue;
            }
            try (InputStream in = core.getResource("nexo-preset/" + rel)) {
                if (in != null) {
                    Files.createDirectories(target.getParent());
                    Files.copy(in, target);
                }
            } catch (IOException exception) {
                core.getLogger().log(Level.FINE, "Skipped copying Nexo gate preset asset " + rel, exception);
            }
        }

        // Nexo loads items/ asynchronously after plugin enable, so check both
        // Nexo's live registry and the YAML files on disk before installing a preset.
        if (NexoItems.exists(PRESET_ITEM_ID) || hasPresetDefinedOnDisk(nexoRoot.resolve("items"))) {
            return;
        }

        Path furnitureFile = nexoRoot.resolve("items/furniture/transit.yml");
        try {
            Files.createDirectories(furnitureFile.getParent());
            try (InputStream rawIn = core.getResource(PRESET_YAML_RESOURCE)) {
                if (rawIn != null) {
                    Files.copy(rawIn, furnitureFile);
                    if (!NexoItems.itemMap().isEmpty()) {
                        NexoItems.loadItems();
                    }
                    core.getLogger().info("Installed default Nexo minecart_gate item config to items/furniture/" + furnitureFile.getFileName());
                    return;
                }
            }
        } catch (IOException ignored) {
            // Fall back to external item registration only when plugins/Nexo/items is not writable.
        }

        try (InputStream in = core.getResource(PRESET_YAML_RESOURCE)) {
            if (in == null) {
                return;
            }
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
            ConfigurationSection section = yaml.getConfigurationSection(PRESET_ITEM_ID);
            if (section != null && NexoItems.registerExternalItem(core, section) != null) {
                NexoItems.loadItems();
                registeredExternalPreset = true;
                core.getLogger().info("Registered built-in Nexo minecart_gate custom block preset.");
            }
        } catch (Exception | LinkageError exception) {
            core.getLogger().log(Level.WARNING, "Could not auto-register Nexo minecart_gate preset", exception);
        }
    }

    static boolean hasPresetDefinedOnDisk(Path itemsDir) {
        if (!Files.isDirectory(itemsDir)) {
            return false;
        }
        try (Stream<Path> walk = Files.walk(itemsDir, 4)) {
            return walk.filter(Files::isRegularFile)
                    .filter(path -> {
                        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                        return name.endsWith(".yml") || name.endsWith(".yaml");
                    })
                    .anyMatch(NexoMineCartGate::containsPresetKey);
        } catch (IOException ignored) {
            return false;
        }
    }

    static boolean containsPresetKey(Path yamlFile) {
        try {
            String content = Files.readString(yamlFile, StandardCharsets.UTF_8);
            return TOP_LEVEL_PRESET_KEY.matcher(content).find();
        } catch (IOException ignored) {
            return false;
        }
    }

    public void cleanup() {
        if (registeredExternalPreset) {
            try {
                NexoItems.unregisterExternalItems(core);
            } catch (RuntimeException | LinkageError ignored) {
            }
            registeredExternalPreset = false;
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(NexoBlockPlaceEvent event) {
        if (!featureActive()) {
            return;
        }
        String nexoId = canonicalBlockId(event.getMechanic());
        if (!isConfiguredGateBlock(nexoId)) {
            return;
        }
        Player player = event.getPlayer();
        if (ConfigManager.MINECART_NEXO_REQUIRE_ADMIN_PLACE && !player.hasPermission(PERMISSION_ADMIN)) {
            event.setCancelled(true);
            HammerCore.getInstance().getMessageManager().send(player, "minecart.gate-no-place-permission", Map.of());
            return;
        }

        Block block = event.getBlock();
        // Nexo fires NexoBlockPlaceEvent before setting the underlying NoteBlock;
        // verify 1 tick later on the block's region thread so cancelled placements are ignored.
        Scheduler.runAtLater(core, block.getLocation(), () -> {
            CustomBlockMechanic placedMechanic = NexoBlocks.customBlockMechanic(block);
            String placedId = canonicalBlockId(placedMechanic);
            if (!isConfiguredGateBlock(placedId)) {
                return;
            }
            MineCartStation station = MineCartTransitManager.findNearestStationForGate(block);
            MineCartGates.Gate gate = MineCartGates.addOrUpdate(
                    block.getWorld().getName(),
                    block.getX(),
                    block.getY(),
                    block.getZ(),
                    block.getType().name(),
                    placedId,
                    station
            );
            MineCartStatsStore stats = MineCartTransitManager.stats();
            if (stats != null) {
                stats.markDirty();
            }
            if (player.isOnline()) {
                if (gate.hasStation()) {
                    HammerCore.getInstance().getMessageManager().send(player, "minecart.nexo-gate-placed-bound",
                            Map.of("station", gate.stationDisplay()));
                } else {
                    HammerCore.getInstance().getMessageManager().send(player, "minecart.nexo-gate-placed-unbound", Map.of());
                }
            }
        }, 1L);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(NexoBlockInteractEvent event) {
        if (!featureActive() || event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        String nexoId = canonicalBlockId(event.getMechanic());
        if (!isConfiguredGateBlock(nexoId)) {
            return;
        }
        event.setCanToggleLight(Event.Result.DENY);
        event.setCancelled(true);
        if (event.getHand() != null && event.getHand() != EquipmentSlot.HAND) {
            return;
        }

        Block block = event.getBlock();
        String world = block.getWorld().getName();
        MineCartGates.Gate gate = MineCartGates.gateAt(world, block.getX(), block.getY(), block.getZ(), block.getType().name());
        if (gate == null) {
            // Self-heal blocks placed via WorldEdit / schematics on first player click.
            MineCartStation station = MineCartTransitManager.findNearestStationForGate(block);
            gate = MineCartGates.addOrUpdate(world, block.getX(), block.getY(), block.getZ(),
                    block.getType().name(), nexoId, station);
            MineCartStatsStore stats = MineCartTransitManager.stats();
            if (stats != null) {
                stats.markDirty();
            }
        }
        MineCartService.useAtGate(event.getPlayer(), gate);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(NexoBlockBreakEvent event) {
        if (!Boolean.TRUE.equals(ConfigManager.SETTINGS_ENABLED)
                || !ConfigManager.MINECART_ENABLED
                || !ConfigManager.MINECART_SPECIAL_ENABLED) {
            return;
        }
        Block block = event.getBlock();
        String world = block.getWorld().getName();
        String nexoId = canonicalBlockId(event.getMechanic());
        boolean isRegistered = MineCartGates.isGate(world, block.getX(), block.getY(), block.getZ(), block.getType().name());
        boolean isNexoGate = ConfigManager.MINECART_NEXO_GATE_ENABLED && isConfiguredGateBlock(nexoId);
        if (!isRegistered && !isNexoGate) {
            return;
        }
        Player player = event.getPlayer();
        if (player != null && !player.hasPermission(PERMISSION_ADMIN)) {
            event.setCancelled(true);
            HammerCore.getInstance().getMessageManager().send(player, "minecart.gate-break-denied", Map.of());
            return;
        }
        if (MineCartGates.remove(world, block.getX(), block.getY(), block.getZ())) {
            MineCartStatsStore stats = MineCartTransitManager.stats();
            if (stats != null) {
                stats.markDirty();
            }
            if (player != null) {
                HammerCore.getInstance().getMessageManager().send(player, "minecart.gate-removed", Map.of());
            }
        }
    }

    @Nullable
    static String canonicalBlockId(@Nullable CustomBlockMechanic mechanic) {
        if (mechanic == null) {
            return null;
        }
        if (mechanic instanceof NoteBlockMechanic noteBlock) {
            DirectionalBlock directional = noteBlock.getDirectional();
            if (directional != null && directional.getParentBlock() != null && !directional.getParentBlock().isBlank()) {
                return directional.getParentBlock();
            }
        }
        return mechanic.getItemID();
    }

    private static boolean isConfiguredGateBlock(@Nullable String nexoId) {
        if (nexoId == null || nexoId.isBlank() || ConfigManager.MINECART_NEXO_GATE_BLOCKS == null) {
            return false;
        }
        for (String configured : ConfigManager.MINECART_NEXO_GATE_BLOCKS) {
            if (configured != null && configured.trim().equalsIgnoreCase(nexoId.trim().toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static boolean featureActive() {
        return Boolean.TRUE.equals(ConfigManager.SETTINGS_ENABLED)
                && ConfigManager.MINECART_ENABLED
                && ConfigManager.MINECART_SPECIAL_ENABLED
                && ConfigManager.MINECART_NEXO_GATE_ENABLED;
    }
}
