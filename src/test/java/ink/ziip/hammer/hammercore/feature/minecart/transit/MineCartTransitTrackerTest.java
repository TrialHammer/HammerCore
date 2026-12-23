package ink.ziip.hammer.hammercore.feature.minecart.transit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MineCartTransitTrackerTest {

    @TempDir
    Path folder;

    private MineCartStatsStore store;
    private MineCartTransitTracker tracker;

    private final MineCartStation fanxiang = new MineCartStation(
            "line-9:Fanxiang", "饭香", "line-9", "地铁九号线", "world", 905.0, 53.0, 701.0);
    private final MineCartStation daochengbei = new MineCartStation(
            "line-10:daochengbei", "岛城北", "line-10", "地铁十号线", "world", 2144.0, 33.0, -737.0);
    private final MineCartStation kuyegang = new MineCartStation(
            "line-2:Kuyegang", "枯叶港", "line-2", "地铁二号线", "world", 2201.0, 62.0, 524.0);

    @BeforeEach
    void setUp() {
        store = new MineCartStatsStore(folder.resolve("minecart-stats.db"), null, false);
        store.open();
        tracker = new MineCartTransitTracker(store);
        tracker.configure(32.0D, 15_000L);
    }

    @AfterEach
    void tearDown() {
        if (store != null) {
            store.close();
        }
    }

    @Test
    void recordsGateToGateTripAndReloadsFromSqlite() {
        UUID player = UUID.randomUUID();
        long t0 = System.currentTimeMillis() - 90_000L;

        tracker.onClaim(player, "world|905|53|700", fanxiang, "world", 905, 53, 700, t0);
        tracker.onBoard(player, fanxiang, "world", 905, 53, 701, t0 + 2_000L);
        tracker.onDismount(player, daochengbei, "world", 2144, 33, -737, t0 + 80_000L);
        Optional<MineCartStatsStore.CompletedTrip> completed = tracker.onGateRecover(
                player, "Alex", "world|2145|33|-736", daochengbei, "world", 2145, 33, -736, t0 + 86_000L);

        assertTrue(completed.isPresent());
        assertEquals("饭香", completed.get().originName());
        assertEquals("岛城北", completed.get().destName());
        assertEquals(86L, completed.get().durationSeconds());

        assertEquals(1L, store.stationSummary("饭香").boardings());
        assertEquals(1L, store.stationSummary("饭香").tapIns());
        assertEquals(1L, store.stationSummary("岛城北").alightings());
        assertEquals(1L, store.stationSummary("岛城北").tapOuts());

        // Reopen store from disk to verify SQLite durability.
        store.close();
        store = new MineCartStatsStore(folder.resolve("minecart-stats.db"), null, false);
        store.open();

        assertEquals(1L, store.stationSummary("饭香").boardings());
        assertEquals(1L, store.stationSummary("岛城北").alightings());
        assertEquals(1L, store.gateTapSummary("world|905|53|700").tapIns());
        assertEquals(1L, store.gateTapSummary("world|2145|33|-736").tapOuts());

        List<MineCartStatsStore.RouteSummary> routes = store.topRoutes(5);
        assertEquals(1, routes.size());
        assertEquals("饭香", routes.getFirst().originName());
        assertEquals("岛城北", routes.getFirst().destName());
        assertEquals(1L, routes.getFirst().trips());

        List<MineCartStatsStore.CorridorSummary> corridors = store.topCorridors(5, 1);
        assertEquals(1, corridors.size());
        assertEquals(1L, corridors.getFirst().totalTrips());
    }

    @Test
    void filtersOutAccidentalSameStationDoubleClickAndUnboardedClaims() {
        UUID player = UUID.randomUUID();
        long t0 = System.currentTimeMillis();

        // Claim and immediately return at the same gate without ever riding.
        tracker.onClaim(player, "world|905|53|700", fanxiang, "world", 905, 53, 700, t0);
        Optional<MineCartStatsStore.CompletedTrip> cancelled = tracker.onGateRecover(
                player, "Steve", "world|905|53|700", fanxiang, "world", 905, 53, 700, t0 + 1_000L);

        assertFalse(cancelled.isPresent());
        assertEquals(0L, store.stationSummary("饭香").totalTraffic());
        assertEquals(1L, store.stationSummary("饭香").tapIns());
        assertEquals(1L, store.stationSummary("饭香").tapOuts());
        assertTrue(store.topRoutes(5).isEmpty());
    }

    @Test
    void settlesPlatformDismountWhenPlayerReleasesWithoutExitGate() {
        UUID player = UUID.randomUUID();
        long t0 = System.currentTimeMillis() - 60_000L;

        // Player already holds a cart, boards near Fanxiang, alights at Kuyegang, then runs /hmc minecart recover.
        tracker.onBoard(player, fanxiang, "world", 905, 53, 701, t0);
        tracker.onDismount(player, kuyegang, "world", 2201, 62, 524, t0 + 45_000L);
        Optional<MineCartStatsStore.CompletedTrip> auto = tracker.onNonGateRelease(player, "Steve", t0 + 55_000L);

        assertTrue(auto.isPresent());
        assertEquals("AUTO", auto.get().closeType());
        assertEquals("饭香", auto.get().originName());
        assertEquals("枯叶港", auto.get().destName());
        assertEquals(1L, store.stationSummary("枯叶港").alightings());
    }

    @Test
    void enforcesPerPlayerTripCooldownAgainstSpam() {
        UUID player = UUID.randomUUID();
        long t0 = System.currentTimeMillis() - 100_000L;

        tracker.onBoard(player, fanxiang, "world", 905, 53, 701, t0);
        assertTrue(tracker.onGateRecover(
                player, "Steve", "g1", daochengbei, "world", 2144, 33, -737, t0 + 30_000L).isPresent());

        // Second trip 5 seconds later (< 15s cooldown) is suppressed.
        tracker.onBoard(player, daochengbei, "world", 2144, 33, -737, t0 + 31_000L);
        assertFalse(tracker.onGateRecover(
                player, "Steve", "g2", fanxiang, "world", 905, 53, 701, t0 + 35_000L).isPresent());

        // Third trip 20 seconds after the first succeeds.
        tracker.onBoard(player, daochengbei, "world", 2144, 33, -737, t0 + 46_000L);
        assertTrue(tracker.onGateRecover(
                player, "Steve", "g2", fanxiang, "world", 905, 53, 701, t0 + 50_000L).isPresent());
    }

    @Test
    void interpolatesHeatColorsAndSanitizesPopupHtml() {
        assertEquals(0x22C55E, MineCartDynmapBridge.interpolateHeatColor(0.0));
        assertEquals(0xF59E0B, MineCartDynmapBridge.interpolateHeatColor(0.5));
        assertEquals(0xEF4444, MineCartDynmapBridge.interpolateHeatColor(1.0));
        assertEquals("饭香", MineCartDynmapBridge.stripHtml("<b>饭香</b>"));
        assertEquals("&lt;script&gt;", MineCartDynmapBridge.escapeHtml("<script>"));
    }
}
