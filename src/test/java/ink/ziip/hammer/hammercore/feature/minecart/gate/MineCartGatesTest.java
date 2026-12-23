package ink.ziip.hammer.hammercore.feature.minecart.gate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ink.ziip.hammer.hammercore.feature.minecart.transit.MineCartStation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

class MineCartGatesTest {

    @TempDir
    Path folder;

    @BeforeEach
    void setUp() {
        MineCartGates.load(folder);
    }

    @Test
    void matchesOnlyTheRegisteredPositionAndBlock() {
        MineCartGates.add("world", 10, 64, -3, "STONE");

        assertTrue(MineCartGates.isGate("world", 10, 64, -3, "STONE"));
        assertFalse(MineCartGates.isGate("world", 10, 64, -3, "DIRT"));
        assertFalse(MineCartGates.isGate("world", 10, 64, -2, "STONE"));
        assertFalse(MineCartGates.isGate("world_nether", 10, 64, -3, "STONE"));
    }

    @Test
    void removesARegisteredGate() {
        MineCartGates.add("world", 0, 0, 0, "STONE");

        assertTrue(MineCartGates.remove("world", 0, 0, 0));
        assertFalse(MineCartGates.remove("world", 0, 0, 0));
        assertFalse(MineCartGates.isGate("world", 0, 0, 0, "STONE"));
    }

    @Test
    void listsGatesInANumericOrder() {
        MineCartGates.add("world", 10, 64, 0, "STONE");
        MineCartGates.add("world", 2, 64, 0, "STONE");
        MineCartGates.add("world", 1, 64, 0, "DIRT");

        List<Integer> xs = MineCartGates.sorted().stream().map(MineCartGates.Gate::x).toList();

        assertEquals(List.of(1, 2, 10), xs);
    }

    @Test
    void clearsEveryGate() {
        MineCartGates.add("world", 1, 64, 0, "STONE");
        MineCartGates.add("world", 2, 64, 0, "STONE");

        assertEquals(2, MineCartGates.clear());
        assertEquals(0, MineCartGates.size());
        assertFalse(MineCartGates.isGate("world", 1, 64, 0, "STONE"));
    }

    @Test
    void survivesAReload() {
        MineCartGates.add("world", 7, 70, 7, "NOTE_BLOCK");

        MineCartGates.load(folder);

        assertTrue(MineCartGates.isGate("world", 7, 70, 7, "NOTE_BLOCK"));
        assertEquals(1, MineCartGates.size());
    }

    @Test
    void persistsNexoIdAndStationMetadataAcrossReloads() {
        MineCartStation station = new MineCartStation(
                "line-9:Fanxiang", "饭香", "line-9", "地铁九号线", "world", 905.0, 53.0, 701.0);
        MineCartGates.addOrUpdate("world", 904, 53, 700, "NOTE_BLOCK", "minecart_gate", station);

        // Re-saving without an explicit station keeps the existing binding intact.
        MineCartGates.addOrUpdate("world", 904, 53, 700, "NOTE_BLOCK", "minecart_gate", null);

        MineCartGates.load(folder);

        MineCartGates.Gate loaded = MineCartGates.gateAt("world", 904, 53, 700, "NOTE_BLOCK");
        assertNotNull(loaded);
        assertEquals("minecart_gate", loaded.nexoId());
        assertEquals("line-9:Fanxiang", loaded.stationKey());
        assertEquals("饭香", loaded.stationName());
        assertEquals("地铁九号线", loaded.lineLabel());
        assertEquals("饭香 · 地铁九号线", loaded.stationDisplay());
        assertEquals(1, MineCartGates.countForStationName("饭香"));

        assertTrue(MineCartGates.unbindStation("world", 904, 53, 700));
        MineCartGates.load(folder);
        MineCartGates.Gate unbound = MineCartGates.gateAt("world", 904, 53, 700, "NOTE_BLOCK");
        assertNotNull(unbound);
        assertEquals("minecart_gate", unbound.nexoId());
        assertFalse(unbound.hasStation());
        assertNull(unbound.stationName());
        assertEquals(0, MineCartGates.countForStationName("饭香"));
    }
}
