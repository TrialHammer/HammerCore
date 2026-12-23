package ink.ziip.hammer.hammercore.feature.nexo.block;

import com.nexomc.nexo.api.NexoBlocks;
import org.bukkit.Bukkit;
import org.bukkit.GameEvent;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.NoteBlock;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.world.GenericGameEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredListener;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Keep vanilla updates in redstone circuits and at explicitly selected blocks. Nexo also uses vanilla
 * instrument/note combinations for custom blocks, so state alone is ambiguous. */
public final class NexoNoteBlocks implements AutoCloseable {
    private static final String LISTENER =
            "com.nexomc.nexo.mechanics.custom_block.noteblock.NoteBlockMechanicPhysicsListener";
    private static final BlockFace[] SIDES = {BlockFace.DOWN, BlockFace.UP, BlockFace.NORTH,
            BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST};
    private final boolean automatic;
    private final Site[] sites;
    private final Hook physics;
    private final Hook sounds;
    private final Transitions transitions = new Transitions();

    // Shape and power changes can arrive as separate events in one tick.
    // Keep only coordinates and pitch. Never retain a chunk or a block.
    static final class Transitions {
        private int tick;
        private final Map<Site, Byte> pitches = new HashMap<>();

        synchronized boolean vanilla(int now, Site site, byte pitch, boolean mapped) {
            if (tick != now) {
                pitches.clear();
                tick = now;
            }
            if (!mapped) {
                pitches.put(site, pitch);
                return true;
            }
            Byte previous = pitches.get(site);
            return previous != null && previous == pitch;
        }
    }

    record Site(String world, int x, int y, int z) {
        static Site parse(Object value) {
            if (value instanceof Map<?, ?> map && map.get("world") instanceof String world && !world.isBlank()
                    && map.get("x") instanceof Integer x && map.get("y") instanceof Integer y
                    && map.get("z") instanceof Integer z) {
                return new Site(world, x, y, z);
            }
            throw new IllegalArgumentException("Expected world and integer x, y, z in nexo.vanilla-note-blocks");
        }

        boolean matches(String name, int bx, int by, int bz, int verticalRange) {
            return x == bx && z == bz && Math.abs((long)y - by) <= verticalRange && world.equals(name);
        }
    }

    public static NexoNoteBlocks install(Plugin nexo, List<?> entries, boolean automatic) {
        if (!automatic && entries.isEmpty()) return null;
        Site[] sites = entries.stream().map(Site::parse).distinct().toArray(Site[]::new);
        if (!"1.30".equals(nexo.getPluginMeta().getVersion())) {
            throw new IllegalStateException("Note block integration requires Nexo 1.30");
        }
        return new NexoNoteBlocks(nexo, sites, automatic);
    }

    private NexoNoteBlocks(Plugin nexo, Site[] sites, boolean automatic) {
        this.automatic = automatic;
        this.sites = sites;
        // Resolve both handlers before changing either. With Paper updates disabled
        // the Nexo physics listener is absent and no override can be applied.
        physics = Hook.find(nexo, BlockPhysicsEvent.getHandlerList(), event ->
                skipPhysics(((BlockPhysicsEvent)event).getBlock()));
        sounds = Hook.find(nexo, GenericGameEvent.getHandlerList(), event -> {
            GenericGameEvent game = (GenericGameEvent)event;
            if (game.isAsynchronous() || game.getEvent() != GameEvent.NOTE_BLOCK_PLAY) return false;
            var location = game.getLocation();
            return location.isWorldLoaded() && location.getWorld().isChunkLoaded(
                    location.getBlockX() >> 4, location.getBlockZ() >> 4) && vanilla(location.getBlock());
        });
        physics.install();
        try {
            sounds.install();
        } catch (RuntimeException | LinkageError failure) {
            physics.restore();
            throw failure;
        }
    }

    // Nexo 1.30 inspects just this vertical column. If any note block in
    // the event belongs to Nexo, retain its normal protection for the event.
    private boolean skipPhysics(Block block) {
        for (int dy = -1; dy <= 1; dy++) {
            Block candidate = dy == 0 ? block : block.getRelative(0, dy, 0);
            if (candidate.getType() == Material.NOTE_BLOCK && !vanilla(candidate)) return false;
        }
        return true;
    }

    private boolean vanilla(Block block) {
        if (block.getType() != Material.NOTE_BLOCK) return false;
        for (Site site : sites) {
            if (site.x == block.getX() && site.z == block.getZ()
                    && site.matches(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(), 0)) return true;
        }
        if (!automatic || !nearCircuit(block)) return false;
        NoteBlock note = (NoteBlock)block.getBlockData();
        boolean mapped = NexoBlocks.noteBlockMechanic(note) != null;
        var site = new Site(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        if (transitions.vanilla(Bukkit.getCurrentTick(), site, note.getNote().getId(), mapped)) return true;
        // A moving observer under a note block temporarily selects the bass
        // drum. Require the opposed observer/piston assembly for this overlap.
        return note.getInstrument() == org.bukkit.Instrument.BASS_DRUM && isDuplicator(block);
    }

    private static boolean nearCircuit(Block block) {
        for (BlockFace side : SIDES) {
            Block neighbour = loadedRelative(block, side, 1);
            if (neighbour != null && isCircuit(neighbour.getType())) return true;
        }
        return false;
    }

    static boolean isCircuit(Material type) {
        return switch (type) {
            case OBSERVER, PISTON, STICKY_PISTON, MOVING_PISTON, PISTON_HEAD, REDSTONE_WIRE,
                 REPEATER, COMPARATOR, POWERED_RAIL, ACTIVATOR_RAIL, DETECTOR_RAIL,
                 REDSTONE_TORCH, REDSTONE_WALL_TORCH, REDSTONE_LAMP -> true;
            default -> false;
        };
    }

    static boolean isDuplicator(Block note) {
        Block below = note.getRelative(BlockFace.DOWN);
        return aligned(note, below, BlockFace.NORTH) || aligned(note, below, BlockFace.EAST);
    }

    private static boolean aligned(Block note, Block below, BlockFace face) {
        BlockFace opposite = face.getOppositeFace();
        return facing(loadedRelative(note, face, 1), Material.OBSERVER, opposite)
                && facing(loadedRelative(note, opposite, 1), Material.OBSERVER, face)
                && facing(loadedRelative(below, face, 2), Material.PISTON, opposite)
                && facing(loadedRelative(below, opposite, 2), Material.PISTON, face);
    }

    private static boolean facing(Block block, Material type, BlockFace face) {
        if (block == null) return false;
        // The piston base itself becomes MOVING_PISTON while retracting.
        if (type == Material.PISTON && block.getType() == Material.MOVING_PISTON) return true;
        return block.getType() == type && block.getBlockData() instanceof Directional data
                && data.getFacing() == face;
    }

    private static Block loadedRelative(Block block, BlockFace side, int distance) {
        int x = block.getX(), z = block.getZ();
        int cx = (x + side.getModX() * distance) >> 4;
        int cz = (z + side.getModZ() * distance) >> 4;
        if ((cx != (x >> 4) || cz != (z >> 4)) && !block.getWorld().isChunkLoaded(cx, cz)) return null;
        return block.getRelative(side, distance);
    }

    @Override public void close() {
        sounds.restore();
        physics.restore();
    }

    private record Hook(HandlerList handlers, RegisteredListener original, RegisteredListener filtered) {
        static Hook find(Plugin nexo, HandlerList handlers, Predicate<Event> skip) {
            var found = Arrays.stream(handlers.getRegisteredListeners())
                    .filter(r -> r.getPlugin() == nexo && LISTENER.equals(r.getListener().getClass().getName()))
                    .toList();
            if (found.size() != 1) {
                throw new IllegalStateException("Expected one Nexo physics listener. Check disable-noteblock-updates and Nexo mechanics.");
            }
            RegisteredListener original = found.getFirst();
            // Keep the original owner and listener identity for Nexo's own cleanup.
            var filtered = new RegisteredListener(original.getListener(), (listener, event) -> {
                if (!skip.test(event)) original.callEvent(event);
            }, original.getPriority(), nexo, original.isIgnoringCancelled());
            return new Hook(handlers, original, filtered);
        }

        void install() {
            synchronized (handlers) {
                handlers.register(filtered);
                handlers.unregister(original);
            }
        }

        void restore() {
            synchronized (handlers) {
                if (!Arrays.asList(handlers.getRegisteredListeners()).contains(filtered)) return;
                handlers.unregister(filtered);
                if (original.getPlugin().isEnabled()) handlers.register(original);
            }
        }
    }
}
