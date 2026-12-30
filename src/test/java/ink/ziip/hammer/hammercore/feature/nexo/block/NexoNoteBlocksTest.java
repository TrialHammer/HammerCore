package ink.ziip.hammer.hammercore.feature.nexo.block;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Directional;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NexoNoteBlocksTest {
    private final NexoNoteBlocks.Site site = NexoNoteBlocks.Site.parse(
            Map.of("world", "world", "x", -1210, "y", 90, "z", -553));
    private final NamespacedKey noteKey = NamespacedKey.minecraft("note");
    private final NamespacedKey poweredKey = NamespacedKey.minecraft("powered");
    private final NamespacedKey instrumentKey = NamespacedKey.minecraft("instrument");

    @Test
    void physicsIsLimitedToOneColumnAndThreeBlocks() {
        for (int y = 89; y <= 91; y++) assertTrue(site.matches("world", -1210, y, -553, 1));
        assertFalse(site.matches("world", -1210, 92, -553, 1));
        assertFalse(site.matches("world", -1211, 90, -553, 1));
        assertFalse(site.matches("world", -1210, 90, -552, 1));
        assertFalse(site.matches("world_nether", -1210, 90, -553, 1));
    }

    @Test
    void notePlayIsLimitedToTheConfiguredBlock() {
        assertTrue(site.matches("world", -1210, 90, -553, 0));
        assertFalse(site.matches("world", -1210, 89, -553, 0));
        assertFalse(site.matches("world", -1210, 91, -553, 0));
    }

    @Test
    void disabledIntegrationNeedsNoNexoAndBadEntriesNeverDefaultToZero() {
        assertNull(NexoNoteBlocks.install(null, null, List.of(), false, false));
        for (Object bad : List.of("world", Map.of("x", 0, "y", 0, "z", 0),
                Map.of("world", "", "x", 0, "y", 0, "z", 0),
                Map.of("world", "world", "x", 0, "y", 0.5, "z", 0))) {
            assertThrows(IllegalArgumentException.class, () -> NexoNoteBlocks.Site.parse(bad));
        }
    }

    @Test
    void rightClickTuningCyclesFull25NoteOctaveRangeAndCleansZeroKeys() {
        PersistentDataContainer pdc = mapPdc();
        for (int expected = 1; expected <= 24; expected++) {
            var outcome = NexoNoteBlocks.applyRightClickTune(pdc, noteKey, instrumentKey, "basedrum");
            assertEquals((byte) expected, outcome.note());
            assertTrue(outcome.playSound());
            assertTrue(outcome.notifyNeighbors());
            assertEquals((byte) expected, NexoNoteBlocks.readNote(pdc, noteKey));
            assertEquals("basedrum", NexoNoteBlocks.readInstrument(pdc, instrumentKey));
        }

        // 25th click wraps 24 -> 0 and clears default keys so chunks stay compact.
        var wrapped = NexoNoteBlocks.applyRightClickTune(pdc, noteKey, instrumentKey, "harp");
        assertEquals((byte) 0, wrapped.note());
        assertFalse(pdc.has(noteKey, PersistentDataType.BYTE));
        assertFalse(pdc.has(instrumentKey, PersistentDataType.STRING));
    }

    @Test
    void redstonePowerEdgesPlayOnlyOnRisingEdgeAndNotifyOnBothEdges() {
        PersistentDataContainer pdc = mapPdc();
        NexoNoteBlocks.writeNote(pdc, noteKey, (byte) 14);

        var rising = NexoNoteBlocks.applyPhysicsUpdate(pdc, noteKey, poweredKey, instrumentKey, true, "harp");
        assertEquals((byte) 14, rising.note());
        assertTrue(rising.playSound());
        assertTrue(rising.notifyNeighbors());
        assertTrue(NexoNoteBlocks.readPowered(pdc, poweredKey));

        var steadyHigh = NexoNoteBlocks.applyPhysicsUpdate(pdc, noteKey, poweredKey, instrumentKey, true, "harp");
        assertFalse(steadyHigh.playSound());
        assertFalse(steadyHigh.notifyNeighbors());

        var falling = NexoNoteBlocks.applyPhysicsUpdate(pdc, noteKey, poweredKey, instrumentKey, false, "harp");
        assertFalse(falling.playSound());
        assertTrue(falling.notifyNeighbors());
        assertFalse(NexoNoteBlocks.readPowered(pdc, poweredKey));
        assertFalse(pdc.has(poweredKey, PersistentDataType.BOOLEAN));
    }

    @Test
    void verticalInstrumentChangeDrivesObserverUpdatesForTntDuplicatorsWithoutSound() {
        PersistentDataContainer pdc = mapPdc();

        // Piston pushes observer beneath note block: harp -> basedrum triggers observers silently.
        var toBasedrum = NexoNoteBlocks.applyPhysicsUpdate(pdc, noteKey, poweredKey, instrumentKey, false, "basedrum");
        assertFalse(toBasedrum.playSound());
        assertTrue(toBasedrum.notifyNeighbors());
        assertEquals("basedrum", NexoNoteBlocks.readInstrument(pdc, instrumentKey));

        // Unchanged tick emits nothing.
        var steady = NexoNoteBlocks.applyPhysicsUpdate(pdc, noteKey, poweredKey, instrumentKey, false, "basedrum");
        assertFalse(steady.playSound());
        assertFalse(steady.notifyNeighbors());

        // Return piston pulls observer away (MOVING_PISTON / TNT = harp): basedrum -> harp triggers observers again.
        var backToHarp = NexoNoteBlocks.applyPhysicsUpdate(pdc, noteKey, poweredKey, instrumentKey, false, "harp");
        assertFalse(backToHarp.playSound());
        assertTrue(backToHarp.notifyNeighbors());
        assertFalse(pdc.has(instrumentKey, PersistentDataType.STRING));
    }

    @Test
    void legacyBlockDataMigratesToPdcWithoutOverwritingExistingPdcNote() {
        PersistentDataContainer pdc = mapPdc();
        NexoNoteBlocks.migrateBlockDataToPdc(pdc, noteKey, poweredKey, instrumentKey, (byte) 7, true, "bell");
        assertEquals((byte) 7, NexoNoteBlocks.readNote(pdc, noteKey));
        assertTrue(NexoNoteBlocks.readPowered(pdc, poweredKey));
        assertEquals("bell", NexoNoteBlocks.readInstrument(pdc, instrumentKey));

        // Existing PDC pitch takes precedence over stale BlockData.
        NexoNoteBlocks.migrateBlockDataToPdc(pdc, noteKey, poweredKey, instrumentKey, (byte) 24, false, "harp");
        assertEquals((byte) 7, NexoNoteBlocks.readNote(pdc, noteKey));
        assertEquals("harp", NexoNoteBlocks.readInstrument(pdc, instrumentKey));
    }

    @Test
    void rightClickBypassHandlesSneakItemsAndTopInstrumentSkulls() {
        // Empty-hand click (standing or sneaking) tunes the note block.
        assertFalse(NexoNoteBlocks.shouldBypassRightClickTune(false, true, null, true, null, BlockFace.NORTH));
        assertFalse(NexoNoteBlocks.shouldBypassRightClickTune(true, true, null, true, null, BlockFace.NORTH));

        // Standing click while holding a normal block tunes the note block instead of placing the block.
        assertFalse(NexoNoteBlocks.shouldBypassRightClickTune(false, false, Material.STONE, true, null, BlockFace.UP));

        // Sneaking while holding an item in either hand bypasses tuning so the block/item can be placed.
        assertTrue(NexoNoteBlocks.shouldBypassRightClickTune(true, false, Material.STONE, true, null, BlockFace.UP));
        assertTrue(NexoNoteBlocks.shouldBypassRightClickTune(true, true, null, false, Material.STONE, BlockFace.NORTH));

        // Clicking the top face with a mob/player head places the head without needing to sneak.
        assertTrue(NexoNoteBlocks.shouldBypassRightClickTune(false, false, Material.ZOMBIE_HEAD, true, null, BlockFace.UP));
        assertTrue(NexoNoteBlocks.shouldBypassRightClickTune(false, false, Material.PLAYER_HEAD, true, null, BlockFace.UP));
        assertFalse(NexoNoteBlocks.shouldBypassRightClickTune(false, false, Material.ZOMBIE_HEAD, true, null, BlockFace.NORTH));
    }

    @Test
    void pitchFormulaMatchesVanillaTwoOctaveCurve() {
        assertEquals(0.5f, NexoNoteBlocks.pitchForNote((byte) 0), 1e-6f);
        assertEquals(1.0f, NexoNoteBlocks.pitchForNote((byte) 12), 1e-6f);
        assertEquals(2.0f, NexoNoteBlocks.pitchForNote((byte) 24), 1e-6f);
    }

    @Test
    void transientStateNeedsSameTickWorldPositionAndPitch() {
        var transitions = new NexoNoteBlocks.Transitions();
        var elsewhere = new NexoNoteBlocks.Site("nether", site.x(), site.y(), site.z());
        assertFalse(transitions.vanilla(10, site, (byte) 0, true));
        assertTrue(transitions.vanilla(10, site, (byte) 0, false));
        assertTrue(transitions.vanilla(10, site, (byte) 0, true));
        assertFalse(transitions.vanilla(10, site, (byte) 1, true));
        assertFalse(transitions.vanilla(10, elsewhere, (byte) 0, true));
        assertFalse(transitions.vanilla(11, site, (byte) 0, true));
    }

    @Test
    void automaticDetectionRequiresRedstone() {
        assertTrue(NexoNoteBlocks.isCircuit(Material.OBSERVER));
        assertTrue(NexoNoteBlocks.isCircuit(Material.REDSTONE_WIRE));
        assertTrue(NexoNoteBlocks.isCircuit(Material.REPEATER));
        assertFalse(NexoNoteBlocks.isCircuit(Material.STONE));
        assertFalse(NexoNoteBlocks.isCircuit(Material.AIR));
    }

    @Test
    void opposingObserversAndPistonsWorkAlongEitherAxis() {
        for (BlockFace face : List.of(BlockFace.NORTH, BlockFace.EAST)) {
            Block note = mock(Block.class);
            Block below = mock(Block.class);
            when(note.getX()).thenReturn(8);
            when(note.getZ()).thenReturn(8);
            when(below.getX()).thenReturn(8);
            when(below.getZ()).thenReturn(8);
            when(note.getRelative(BlockFace.DOWN)).thenReturn(below);
            BlockFace opposite = face.getOppositeFace();
            for (BlockFace side : List.of(face, opposite)) {
                Block observer = directional(Material.OBSERVER, side.getOppositeFace());
                Block piston = directional(Material.PISTON, side.getOppositeFace());
                when(note.getRelative(side, 1)).thenReturn(observer);
                when(below.getRelative(side, 2)).thenReturn(piston);
            }
            assertTrue(NexoNoteBlocks.isDuplicator(note));
            Block moving = mock(Block.class);
            when(moving.getType()).thenReturn(Material.MOVING_PISTON);
            when(below.getRelative(face, 2)).thenReturn(moving);
            assertTrue(NexoNoteBlocks.isDuplicator(note));
            when(moving.getType()).thenReturn(Material.STONE);
            assertFalse(NexoNoteBlocks.isDuplicator(note));
            when(moving.getType()).thenReturn(Material.MOVING_PISTON);
            Block wrong = directional(Material.OBSERVER, face);
            when(note.getRelative(face, 1)).thenReturn(wrong);
            assertFalse(NexoNoteBlocks.isDuplicator(note));
        }
    }

    @Test
    void doesNotReadAcrossUnloadedChunkBorders() {
        Block note = mock(Block.class);
        Block below = mock(Block.class);
        org.bukkit.World world = mock(org.bukkit.World.class);
        when(note.getWorld()).thenReturn(world);
        when(note.getRelative(BlockFace.DOWN)).thenReturn(below);
        when(note.getX()).thenReturn(-1);
        when(note.getZ()).thenReturn(-16);
        assertFalse(NexoNoteBlocks.isDuplicator(note));
        verify(world).isChunkLoaded(-1, -2);
        verify(world).isChunkLoaded(0, -1);
        verify(note, never()).getRelative(any(BlockFace.class), anyInt());
    }

    private static Block directional(Material type, BlockFace face) {
        Block block = mock(Block.class);
        Directional direction = mock(Directional.class);
        when(direction.getFacing()).thenReturn(face);
        when(block.getBlockData()).thenReturn(direction);
        when(block.getType()).thenReturn(type);
        return block;
    }

    private static PersistentDataContainer mapPdc() {
        Map<NamespacedKey, Object> values = new HashMap<>();
        return (PersistentDataContainer) Proxy.newProxyInstance(
                PersistentDataContainer.class.getClassLoader(),
                new Class<?>[]{PersistentDataContainer.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "set" -> {
                        values.put((NamespacedKey) args[0], args[2]);
                        yield null;
                    }
                    case "has" -> {
                        NamespacedKey key = (NamespacedKey) args[0];
                        if (args.length == 1) yield values.containsKey(key);
                        PersistentDataType<?, ?> type = (PersistentDataType<?, ?>) args[1];
                        Object v = values.get(key);
                        yield v != null && type.getComplexType().isInstance(v);
                    }
                    case "get" -> {
                        Object v = values.get((NamespacedKey) args[0]);
                        PersistentDataType<?, ?> type = (PersistentDataType<?, ?>) args[1];
                        yield type.getComplexType().isInstance(v) ? v : null;
                    }
                    case "getOrDefault" -> {
                        Object v = values.get((NamespacedKey) args[0]);
                        PersistentDataType<?, ?> type = (PersistentDataType<?, ?>) args[1];
                        yield type.getComplexType().isInstance(v) ? v : args[2];
                    }
                    case "remove" -> {
                        values.remove((NamespacedKey) args[0]);
                        yield null;
                    }
                    case "getKeys" -> values.keySet();
                    case "isEmpty" -> values.isEmpty();
                    case "getSize" -> values.size();
                    default -> throw new UnsupportedOperationException(method.getName());
                }
        );
    }
}
