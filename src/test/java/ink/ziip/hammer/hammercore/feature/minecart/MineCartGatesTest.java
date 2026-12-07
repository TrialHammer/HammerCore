package ink.ziip.hammer.hammercore.feature.minecart;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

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
        String key = MineCartGates.key("world", 10, 64, -3);
        MineCartGates.add(key, "STONE");

        assertTrue(MineCartGates.isGate(key, "STONE"));
        assertFalse(MineCartGates.isGate(key, "DIRT"));
        assertFalse(MineCartGates.isGate(MineCartGates.key("world", 10, 64, -2), "STONE"));
        assertFalse(MineCartGates.isGate(MineCartGates.key("world_nether", 10, 64, -3), "STONE"));
    }

    @Test
    void removesARegisteredGate() {
        String key = MineCartGates.key("world", 0, 0, 0);
        MineCartGates.add(key, "STONE");

        assertTrue(MineCartGates.remove(key));
        assertFalse(MineCartGates.remove(key));
        assertFalse(MineCartGates.isGate(key, "STONE"));
    }

    @Test
    void survivesAReload() {
        String key = MineCartGates.key("world", 7, 70, 7);
        MineCartGates.add(key, "NOTE_BLOCK");

        MineCartGates.load(folder);

        assertTrue(MineCartGates.isGate(key, "NOTE_BLOCK"));
        assertEquals(1, MineCartGates.size());
    }
}
