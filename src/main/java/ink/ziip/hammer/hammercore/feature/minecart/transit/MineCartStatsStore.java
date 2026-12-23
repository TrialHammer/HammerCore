package ink.ziip.hammer.hammercore.feature.minecart.transit;

import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.LongAdder;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Crash-safe SQLite store and in-memory hot cache for metro turnstile taps and
 * origin-destination (OD) trips.
 *
 * <p>All command queries and Dynmap heatmap builds read from the in-memory
 * aggregates in {@code O(1)} / {@code O(S)} without touching disk on server
 * threads, while writes are serialized onto a single background worker.</p>
 */
public final class MineCartStatsStore implements AutoCloseable {

    private static final long SEVEN_DAYS_MILLIS = 7L * 24L * 3600L * 1000L;

    public record CompletedTrip(
            UUID playerUuid,
            String playerName,
            String originKey,
            String originName,
            String originLine,
            String destKey,
            String destName,
            String destLine,
            long startedAt,
            long endedAt,
            String closeType
    ) {
        public long durationSeconds() {
            return Math.max(0L, (endedAt - startedAt) / 1000L);
        }
    }

    public record StationSummary(
            String stationName,
            long boardings,
            long alightings,
            long recent7dTraffic,
            long tapIns,
            long tapOuts
    ) {
        public long totalTraffic() {
            return boardings + alightings;
        }

        public long heatScore() {
            long tripHeat = totalTraffic();
            long tapHeat = tapIns + tapOuts;
            return Math.max(tripHeat, tapHeat);
        }
    }

    public record RouteSummary(
            String originName,
            String destName,
            long trips,
            long recent7dTrips,
            long avgDurationSeconds
    ) {
    }

    public record CorridorSummary(
            String stationA,
            String stationB,
            long aToB,
            long bToA,
            long recent7dTrips,
            long avgDurationSeconds
    ) {
        public long totalTrips() {
            return aToB + bToA;
        }
    }

    public record GateTapSummary(String gateKey, long tapIns, long tapOuts) {
        public long total() {
            return tapIns + tapOuts;
        }
    }

    private static final class StationCounters {
        final LongAdder boardings = new LongAdder();
        final LongAdder alightings = new LongAdder();
        final LongAdder recent7d = new LongAdder();
        final LongAdder tapIns = new LongAdder();
        final LongAdder tapOuts = new LongAdder();
    }

    private static final class RouteCounters {
        final LongAdder trips = new LongAdder();
        final LongAdder recent7d = new LongAdder();
        final LongAdder totalDurationSeconds = new LongAdder();
    }

    private static final class GateCounters {
        final LongAdder tapIns = new LongAdder();
        final LongAdder tapOuts = new LongAdder();
    }

    private final Path dbPath;
    private final String jdbcUrl;
    private final Logger logger;
    private final boolean asyncWrites;
    private final ExecutorService writer;
    private final Map<String, StationCounters> stations = new ConcurrentHashMap<>();
    private final Map<String, RouteCounters> routes = new ConcurrentHashMap<>();
    private final Map<String, GateCounters> gateTaps = new ConcurrentHashMap<>();
    private final AtomicBoolean dirty = new AtomicBoolean(true);
    private volatile boolean available;

    public MineCartStatsStore(Path dbPath, @Nullable Logger logger, boolean asyncWrites) {
        this.dbPath = dbPath;
        this.jdbcUrl = "jdbc:sqlite:" + dbPath.toAbsolutePath();
        this.logger = logger != null ? logger : Logger.getLogger(MineCartStatsStore.class.getName());
        this.asyncWrites = asyncWrites;
        this.writer = asyncWrites ? Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "HammerCore-MineCartStats");
            thread.setDaemon(true);
            return thread;
        }) : null;
    }

    public void open() {
        try {
            Files.createDirectories(dbPath.getParent());
            try {
                Class.forName("org.sqlite.JDBC");
            } catch (ClassNotFoundException ignored) {
                // ServiceLoader may still resolve the JDBC driver if present.
            }
            try (Connection conn = DriverManager.getConnection(jdbcUrl);
                 Statement stmt = conn.createStatement()) {
                stmt.execute("PRAGMA journal_mode=WAL;");
                stmt.execute("PRAGMA synchronous=NORMAL;");
                stmt.execute("""
                        CREATE TABLE IF NOT EXISTS minecart_trips (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            player_uuid TEXT NOT NULL,
                            player_name TEXT NOT NULL,
                            origin_key TEXT NOT NULL,
                            origin_name TEXT NOT NULL,
                            origin_line TEXT NOT NULL,
                            dest_key TEXT NOT NULL,
                            dest_name TEXT NOT NULL,
                            dest_line TEXT NOT NULL,
                            started_at INTEGER NOT NULL,
                            ended_at INTEGER NOT NULL,
                            close_type TEXT NOT NULL
                        );
                        """);
                stmt.execute("CREATE INDEX IF NOT EXISTS idx_minecart_trips_ended ON minecart_trips(ended_at);");
                stmt.execute("""
                        CREATE TABLE IF NOT EXISTS minecart_gate_taps (
                            gate_key TEXT PRIMARY KEY,
                            station_name TEXT NOT NULL,
                            tap_ins INTEGER NOT NULL DEFAULT 0,
                            tap_outs INTEGER NOT NULL DEFAULT 0,
                            updated_at INTEGER NOT NULL
                        );
                        """);
            }
            available = true;
            reloadCaches(System.currentTimeMillis());
        } catch (Exception exception) {
            available = false;
            logger.log(Level.WARNING, "Could not open SQLite metro stats store at " + dbPath + "; keeping stats in memory only", exception);
        }
    }

    private void reloadCaches(long nowMillis) throws SQLException {
        stations.clear();
        routes.clear();
        gateTaps.clear();
        long cutoff = nowMillis - SEVEN_DAYS_MILLIS;

        try (Connection conn = DriverManager.getConnection(jdbcUrl)) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT origin_name, dest_name, started_at, ended_at FROM minecart_trips");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String origin = rs.getString(1);
                    String dest = rs.getString(2);
                    long started = rs.getLong(3);
                    long ended = rs.getLong(4);
                    applyTripToMemory(origin, dest, Math.max(0L, (ended - started) / 1000L), ended >= cutoff);
                }
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT gate_key, station_name, tap_ins, tap_outs FROM minecart_gate_taps");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String gateKey = rs.getString(1);
                    String stationName = rs.getString(2);
                    long ins = rs.getLong(3);
                    long outs = rs.getLong(4);
                    GateCounters gc = gateTaps.computeIfAbsent(gateKey, k -> new GateCounters());
                    gc.tapIns.add(ins);
                    gc.tapOuts.add(outs);
                    if (stationName != null && !stationName.isBlank()) {
                        StationCounters sc = stations.computeIfAbsent(stationName, k -> new StationCounters());
                        sc.tapIns.add(ins);
                        sc.tapOuts.add(outs);
                    }
                }
            }
        }
        dirty.set(true);
    }

    public void recordGateTap(@Nullable String gateKey, @Nullable String stationName, boolean tapIn, long nowMillis) {
        if (gateKey != null && !gateKey.isBlank()) {
            GateCounters gc = gateTaps.computeIfAbsent(gateKey, k -> new GateCounters());
            if (tapIn) {
                gc.tapIns.increment();
            } else {
                gc.tapOuts.increment();
            }
        }
        if (stationName != null && !stationName.isBlank()) {
            StationCounters sc = stations.computeIfAbsent(stationName, k -> new StationCounters());
            if (tapIn) {
                sc.tapIns.increment();
            } else {
                sc.tapOuts.increment();
            }
        }
        dirty.set(true);
        if (!available || gateKey == null || gateKey.isBlank()) {
            return;
        }
        String safeStation = stationName == null ? "" : stationName;
        submitWrite(() -> persistGateTap(gateKey, safeStation, tapIn, nowMillis));
    }

    public void recordTrip(CompletedTrip trip) {
        applyTripToMemory(trip.originName(), trip.destName(), trip.durationSeconds(), true);
        dirty.set(true);
        if (!available) {
            return;
        }
        submitWrite(() -> persistTrip(trip));
    }

    private void applyTripToMemory(String originName, String destName, long durationSeconds, boolean within7d) {
        StationCounters origin = stations.computeIfAbsent(originName, k -> new StationCounters());
        origin.boardings.increment();
        if (within7d) {
            origin.recent7d.increment();
        }
        StationCounters dest = stations.computeIfAbsent(destName, k -> new StationCounters());
        dest.alightings.increment();
        if (within7d) {
            dest.recent7d.increment();
        }
        RouteCounters rc = routes.computeIfAbsent(routeKey(originName, destName), k -> new RouteCounters());
        rc.trips.increment();
        rc.totalDurationSeconds.add(durationSeconds);
        if (within7d) {
            rc.recent7d.increment();
        }
    }

    private void persistGateTap(String gateKey, String stationName, boolean tapIn, long nowMillis) {
        String sql = tapIn
                ? """
                INSERT INTO minecart_gate_taps (gate_key, station_name, tap_ins, tap_outs, updated_at)
                VALUES (?, ?, 1, 0, ?)
                ON CONFLICT(gate_key) DO UPDATE SET
                    station_name = CASE WHEN excluded.station_name <> '' THEN excluded.station_name ELSE minecart_gate_taps.station_name END,
                    tap_ins = minecart_gate_taps.tap_ins + 1,
                    updated_at = excluded.updated_at;
                """
                : """
                INSERT INTO minecart_gate_taps (gate_key, station_name, tap_ins, tap_outs, updated_at)
                VALUES (?, ?, 0, 1, ?)
                ON CONFLICT(gate_key) DO UPDATE SET
                    station_name = CASE WHEN excluded.station_name <> '' THEN excluded.station_name ELSE minecart_gate_taps.station_name END,
                    tap_outs = minecart_gate_taps.tap_outs + 1,
                    updated_at = excluded.updated_at;
                """;
        try (Connection conn = DriverManager.getConnection(jdbcUrl);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, gateKey);
            ps.setString(2, stationName);
            ps.setLong(3, nowMillis);
            ps.executeUpdate();
        } catch (SQLException exception) {
            logger.log(Level.WARNING, "Failed to persist minecart gate tap", exception);
        }
    }

    private void persistTrip(CompletedTrip trip) {
        String sql = """
                INSERT INTO minecart_trips (
                    player_uuid, player_name,
                    origin_key, origin_name, origin_line,
                    dest_key, dest_name, dest_line,
                    started_at, ended_at, close_type
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);
                """;
        try (Connection conn = DriverManager.getConnection(jdbcUrl);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, trip.playerUuid().toString());
            ps.setString(2, trip.playerName());
            ps.setString(3, trip.originKey());
            ps.setString(4, trip.originName());
            ps.setString(5, trip.originLine());
            ps.setString(6, trip.destKey());
            ps.setString(7, trip.destName());
            ps.setString(8, trip.destLine());
            ps.setLong(9, trip.startedAt());
            ps.setLong(10, trip.endedAt());
            ps.setString(11, trip.closeType());
            ps.executeUpdate();
        } catch (SQLException exception) {
            logger.log(Level.WARNING, "Failed to persist minecart trip", exception);
        }
    }

    private void submitWrite(Runnable action) {
        if (!asyncWrites || writer == null) {
            action.run();
            return;
        }
        writer.execute(action);
    }

    public void markDirty() {
        dirty.set(true);
    }

    public boolean consumeDirty() {
        return dirty.getAndSet(false);
    }

    public StationSummary stationSummary(String stationName) {
        StationCounters sc = stations.get(stationName);
        if (sc == null) {
            return new StationSummary(stationName, 0, 0, 0, 0, 0);
        }
        return new StationSummary(
                stationName,
                sc.boardings.sum(),
                sc.alightings.sum(),
                sc.recent7d.sum(),
                sc.tapIns.sum(),
                sc.tapOuts.sum());
    }

    public GateTapSummary gateTapSummary(String gateKey) {
        GateCounters gc = gateTaps.get(gateKey);
        if (gc == null) {
            return new GateTapSummary(gateKey, 0, 0);
        }
        return new GateTapSummary(gateKey, gc.tapIns.sum(), gc.tapOuts.sum());
    }

    public List<StationSummary> topStations(int limit) {
        List<StationSummary> list = new ArrayList<>(stations.size());
        for (String name : stations.keySet()) {
            StationSummary summary = stationSummary(name);
            if (summary.heatScore() > 0) {
                list.add(summary);
            }
        }
        list.sort(Comparator.comparingLong(StationSummary::totalTraffic)
                .thenComparingLong(StationSummary::heatScore)
                .reversed()
                .thenComparing(StationSummary::stationName));
        return limit > 0 && list.size() > limit ? list.subList(0, limit) : list;
    }

    public List<RouteSummary> topRoutes(int limit) {
        List<RouteSummary> list = allDirectedRoutes();
        list.sort(Comparator.comparingLong(RouteSummary::trips)
                .reversed()
                .thenComparing(RouteSummary::originName)
                .thenComparing(RouteSummary::destName));
        return limit > 0 && list.size() > limit ? list.subList(0, limit) : list;
    }

    public List<RouteSummary> topOutboundFrom(String stationName, int limit) {
        List<RouteSummary> list = new ArrayList<>();
        for (RouteSummary route : allDirectedRoutes()) {
            if (route.originName().equals(stationName) && route.trips() > 0) {
                list.add(route);
            }
        }
        list.sort(Comparator.comparingLong(RouteSummary::trips).reversed().thenComparing(RouteSummary::destName));
        return limit > 0 && list.size() > limit ? list.subList(0, limit) : list;
    }

    public List<RouteSummary> topInboundTo(String stationName, int limit) {
        List<RouteSummary> list = new ArrayList<>();
        for (RouteSummary route : allDirectedRoutes()) {
            if (route.destName().equals(stationName) && route.trips() > 0) {
                list.add(route);
            }
        }
        list.sort(Comparator.comparingLong(RouteSummary::trips).reversed().thenComparing(RouteSummary::originName));
        return limit > 0 && list.size() > limit ? list.subList(0, limit) : list;
    }

    /** Undirected station-to-station corridors for bidirectional flow polylines on Dynmap. */
    public List<CorridorSummary> topCorridors(int limit, long minTotalTrips) {
        Map<String, long[]> agg = new HashMap<>();
        Map<String, String[]> names = new HashMap<>();
        for (Map.Entry<String, RouteCounters> entry : routes.entrySet()) {
            String[] pair = splitRouteKey(entry.getKey());
            if (pair == null) {
                continue;
            }
            RouteCounters rc = entry.getValue();
            long count = rc.trips.sum();
            if (count <= 0) {
                continue;
            }
            boolean forward = pair[0].compareTo(pair[1]) <= 0;
            String a = forward ? pair[0] : pair[1];
            String b = forward ? pair[1] : pair[0];
            String cKey = routeKey(a, b);
            names.putIfAbsent(cKey, new String[]{a, b});
            long[] values = agg.computeIfAbsent(cKey, k -> new long[4]);
            if (forward) {
                values[0] += count;
            } else {
                values[1] += count;
            }
            values[2] += rc.recent7d.sum();
            values[3] += rc.totalDurationSeconds.sum();
        }
        List<CorridorSummary> list = new ArrayList<>(agg.size());
        for (Map.Entry<String, long[]> entry : agg.entrySet()) {
            long[] v = entry.getValue();
            long total = v[0] + v[1];
            if (total < minTotalTrips) {
                continue;
            }
            String[] pair = names.get(entry.getKey());
            list.add(new CorridorSummary(pair[0], pair[1], v[0], v[1], v[2], total > 0 ? v[3] / total : 0L));
        }
        list.sort(Comparator.comparingLong(CorridorSummary::totalTrips)
                .reversed()
                .thenComparing(CorridorSummary::stationA)
                .thenComparing(CorridorSummary::stationB));
        return limit > 0 && list.size() > limit ? list.subList(0, limit) : list;
    }

    private List<RouteSummary> allDirectedRoutes() {
        List<RouteSummary> list = new ArrayList<>(routes.size());
        for (Map.Entry<String, RouteCounters> entry : routes.entrySet()) {
            String[] pair = splitRouteKey(entry.getKey());
            if (pair == null) {
                continue;
            }
            RouteCounters rc = entry.getValue();
            long count = rc.trips.sum();
            if (count <= 0) {
                continue;
            }
            long avgSec = rc.totalDurationSeconds.sum() / count;
            list.add(new RouteSummary(pair[0], pair[1], count, rc.recent7d.sum(), avgSec));
        }
        return list;
    }

    private static String routeKey(String origin, String dest) {
        return origin + "\u0000" + dest;
    }

    @Nullable
    private static String[] splitRouteKey(String key) {
        int sep = key.indexOf('\u0000');
        if (sep <= 0 || sep >= key.length() - 1) {
            return null;
        }
        return new String[]{key.substring(0, sep), key.substring(sep + 1)};
    }

    @Override
    public void close() {
        if (writer != null) {
            writer.shutdown();
            try {
                writer.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
