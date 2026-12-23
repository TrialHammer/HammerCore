package ink.ziip.hammer.hammercore.feature.minecart.transit;

import ink.ziip.hammer.hammercore.HammerCore;
import ink.ziip.hammer.hammercore.api.util.Scheduler;
import ink.ziip.hammer.hammercore.feature.minecart.gate.MineCartGates;
import ink.ziip.hammer.hammercore.manager.ConfigManager;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;

/**
 * Coordinates the metro stats database, the per-player trip state machine,
 * station auto-matching, and periodic Dynmap heatmap updates.
 */
public final class MineCartTransitManager {

    private static final String STATS_DB_FILE = "minecart-stats.db";
    private static final double Y_DISTANCE_WEIGHT = 2.5D;

    private static MineCartStatsStore statsStore;
    private static MineCartTransitTracker tracker;
    private static MineCartDynmapBridge dynmapBridge;
    private static ScheduledTask refreshTask;

    private MineCartTransitManager() {
    }

    public static synchronized void load(Path dataFolder) {
        unload();
        HammerCore core = HammerCore.getInstance();
        statsStore = new MineCartStatsStore(
                dataFolder.resolve(STATS_DB_FILE),
                core != null ? core.getLogger() : null,
                true);
        statsStore.open();
        tracker = new MineCartTransitTracker(statsStore);
        tracker.configure(
                ConfigManager.MINECART_TRANSIT_MIN_TRIP_DISTANCE,
                ConfigManager.MINECART_TRANSIT_TRIP_COOLDOWN_SECONDS * 1000L);

        if (core != null) {
            dynmapBridge = new MineCartDynmapBridge(core.getLogger());
            dynmapBridge.start(() -> Scheduler.runGlobalLater(core, () -> refreshHeatmap(true), 20L));
            long periodTicks = Math.max(200L, ConfigManager.MINECART_DYNMAP_REFRESH_SECONDS * 20L);
            refreshTask = Scheduler.runGlobalTimer(core, () -> refreshHeatmap(false), 60L, periodTicks);
        }
    }

    public static synchronized void unload() {
        Scheduler.cancel(refreshTask);
        refreshTask = null;
        if (dynmapBridge != null) {
            dynmapBridge.stop(ConfigManager.MINECART_DYNMAP_HEATMAP_SET_ID);
            dynmapBridge = null;
        }
        if (statsStore != null) {
            statsStore.close();
            statsStore = null;
        }
        tracker = null;
    }

    @Nullable
    public static MineCartTransitTracker tracker() {
        return tracker;
    }

    @Nullable
    public static MineCartStatsStore stats() {
        return statsStore;
    }

    @Nullable
    public static MineCartDynmapBridge dynmap() {
        return dynmapBridge;
    }

    public static List<MineCartStation> allDynmapStations() {
        MineCartDynmapBridge bridge = dynmapBridge;
        if (bridge == null) {
            return List.of();
        }
        return bridge.listStations(ConfigManager.MINECART_DYNMAP_STATION_SET_PREFIXES);
    }

    /** Finds the nearest Dynmap metro station within {@code maxRadius} blocks of a location. */
    @Nullable
    public static MineCartStation findNearestStation(String world, double x, double y, double z, double maxRadius) {
        return MineCartStation.findNearest(allDynmapStations(), world, x, y, z, maxRadius, Y_DISTANCE_WEIGHT);
    }

    @Nullable
    public static MineCartStation findNearestStationForGate(Block block) {
        return findNearestStation(
                block.getWorld().getName(),
                block.getX() + 0.5D,
                block.getY(),
                block.getZ() + 0.5D,
                ConfigManager.MINECART_DYNMAP_AUTO_BIND_RADIUS);
    }

    @Nullable
    public static MineCartStation resolveStationForGate(MineCartGates.Gate gate) {
        if (gate.hasStation()) {
            return new MineCartStation(
                    gate.stationKey() != null ? gate.stationKey() : "custom:" + gate.stationName(),
                    gate.stationName(),
                    "",
                    gate.lineLabel() != null ? gate.lineLabel() : "",
                    gate.world(),
                    gate.x() + 0.5D,
                    gate.y(),
                    gate.z() + 0.5D);
        }
        return findNearestStation(
                gate.world(),
                gate.x() + 0.5D,
                gate.y(),
                gate.z() + 0.5D,
                ConfigManager.MINECART_DYNMAP_AUTO_BIND_RADIUS);
    }

    @Nullable
    public static MineCartStation findNearbyPlatformStation(Location location) {
        if (location == null || location.getWorld() == null) {
            return null;
        }
        return findNearestStation(
                location.getWorld().getName(),
                location.getX(),
                location.getY(),
                location.getZ(),
                ConfigManager.MINECART_TRANSIT_CAPTURE_RADIUS);
    }

    /** Batch-binds every unbound registered gate to its nearest Dynmap station. Returns how many were bound. */
    public static int autoBindUnboundGates() {
        List<MineCartStation> stations = allDynmapStations();
        if (stations.isEmpty()) {
            return 0;
        }
        int bound = 0;
        for (MineCartGates.Gate gate : MineCartGates.sorted()) {
            if (gate.hasStation()) {
                continue;
            }
            MineCartStation nearest = MineCartStation.findNearest(
                    stations,
                    gate.world(),
                    gate.x() + 0.5D,
                    gate.y(),
                    gate.z() + 0.5D,
                    ConfigManager.MINECART_DYNMAP_AUTO_BIND_RADIUS,
                    Y_DISTANCE_WEIGHT);
            if (nearest != null && MineCartGates.bindStation(gate.world(), gate.x(), gate.y(), gate.z(), nearest)) {
                bound++;
            }
        }
        if (bound > 0 && statsStore != null) {
            statsStore.markDirty();
        }
        return bound;
    }

    /** Renders the Dynmap heatmap layer when forced or when stats/gates changed since the last render. */
    public static boolean refreshHeatmap(boolean force) {
        MineCartDynmapBridge bridge = dynmapBridge;
        MineCartStatsStore store = statsStore;
        if (bridge == null || store == null || !ConfigManager.MINECART_DYNMAP_HEATMAP_ENABLED) {
            return false;
        }
        if (!force && !store.consumeDirty()) {
            return false;
        }
        if (force) {
            store.consumeDirty();
        }
        MineCartDynmapBridge.RenderOptions options = new MineCartDynmapBridge.RenderOptions(
                ConfigManager.MINECART_DYNMAP_HEATMAP_ENABLED,
                ConfigManager.MINECART_DYNMAP_HEATMAP_SET_ID,
                ConfigManager.MINECART_DYNMAP_HEATMAP_LABEL,
                ConfigManager.MINECART_DYNMAP_HIDE_BY_DEFAULT,
                ConfigManager.MINECART_DYNMAP_STATION_SET_PREFIXES,
                ConfigManager.MINECART_DYNMAP_MIN_CIRCLE_RADIUS,
                ConfigManager.MINECART_DYNMAP_MAX_CIRCLE_RADIUS,
                ConfigManager.MINECART_DYNMAP_MAX_FLOW_LINES,
                ConfigManager.MINECART_DYNMAP_MIN_ROUTE_TRIPS
        );
        boolean ok = bridge.renderHeatmap(options, store);
        if (!ok) {
            // Dynmap MarkerAPI may not be initialized yet; keep dirty true so the next tick retries.
            store.markDirty();
        }
        return ok;
    }
}
