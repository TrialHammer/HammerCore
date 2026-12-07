package ink.ziip.hammer.hammercore.feature.minecart;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
}
