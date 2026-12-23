package ink.ziip.hammer.hammercore.feature.nexo.block;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Directional;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NexoNoteBlocksTest {
    private final NexoNoteBlocks.Site site = NexoNoteBlocks.Site.parse(
            Map.of("world", "world", "x", -1210, "y", 90, "z", -553));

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
    void emptyConfigurationNeedsNoNexoAndBadEntriesNeverDefaultToZero() {
        assertNull(NexoNoteBlocks.install(null, List.of(), false));
        for (Object bad : List.of("world", Map.of("x", 0, "y", 0, "z", 0),
                Map.of("world", "", "x", 0, "y", 0, "z", 0),
                Map.of("world", "world", "x", 0, "y", 0.5, "z", 0))) {
            assertThrows(IllegalArgumentException.class, () -> NexoNoteBlocks.Site.parse(bad));
        }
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
}
