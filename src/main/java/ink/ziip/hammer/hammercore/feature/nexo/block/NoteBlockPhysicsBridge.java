package ink.ziip.hammer.hammercore.feature.nexo.block;

import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.mechanics.custom_block.noteblock.NoteBlockMechanic;
import org.bukkit.Instrument;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Skull;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Locale;

/**
 * Reflection/MethodHandle bridge to Paper's Mojang-mapped world and block-state internals.
 *
 * <p>Emits vanilla neighbour shape updates (for {@code ObserverBlock}) and redstone neighbour
 * updates (for quasi-connectivity / BUD pistons and droppers) from a note block without mutating
 * its {@code BlockData}, so the block permanently stays at {@code instrument=harp,note=0,powered=false}
 * and never enters any Nexo {@code custom_variation} block state.</p>
 */
final class NoteBlockPhysicsBridge {

    record ResolvedInstrument(String key, @Nullable String soundKey, boolean tunable, boolean worksAbove) {
        static final ResolvedInstrument HARP =
                new ResolvedInstrument("harp", "minecraft:block.note_block.harp", true, false);
    }

    private static final Handles HANDLES = Handles.resolve();

    private NoteBlockPhysicsBridge() {
    }

    static boolean notifyNeighbors(Block noteBlock) {
        if (HANDLES == null) {
            return false;
        }
        try {
            return HANDLES.notifyNeighbors(noteBlock);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static ResolvedInstrument resolveInstrument(Block noteBlock) {
        Block above = noteBlock.getRelative(BlockFace.UP);
        if (HANDLES != null) {
            try {
                ResolvedInstrument top = HANDLES.resolveAbove(above);
                if (top != null) {
                    return top;
                }
            } catch (Throwable ignored) {
            }
        } else {
            ResolvedInstrument topFallback = fallbackAbove(above);
            if (topFallback != null) {
                return topFallback;
            }
        }

        Block below = noteBlock.getRelative(BlockFace.DOWN);
        NoteBlockMechanic customBelow = NexoBlocks.noteBlockMechanic(below);
        if (customBelow != null && !customBelow.getInstrument().isBlank()) {
            String customSound = customBelow.getInstrument().toLowerCase(Locale.ROOT);
            return new ResolvedInstrument("nexo:" + customSound, customSound, true, false);
        }

        if (HANDLES != null) {
            try {
                ResolvedInstrument base = HANDLES.resolveBelow(below);
                if (base != null) {
                    return base;
                }
            } catch (Throwable ignored) {
            }
        }
        return fallbackBelow(below.getType());
    }

    @Nullable
    private static ResolvedInstrument fallbackAbove(Block above) {
        return switch (above.getType()) {
            case ZOMBIE_HEAD -> new ResolvedInstrument("zombie", "minecraft:block.note_block.imitate.zombie", false, true);
            case SKELETON_SKULL -> new ResolvedInstrument("skeleton", "minecraft:block.note_block.imitate.skeleton", false, true);
            case CREEPER_HEAD -> new ResolvedInstrument("creeper", "minecraft:block.note_block.imitate.creeper", false, true);
            case DRAGON_HEAD -> new ResolvedInstrument("dragon", "minecraft:block.note_block.imitate.ender_dragon", false, true);
            case WITHER_SKELETON_SKULL -> new ResolvedInstrument("wither_skeleton",
                    "minecraft:block.note_block.imitate.wither_skeleton", false, true);
            case PIGLIN_HEAD -> new ResolvedInstrument("piglin", "minecraft:block.note_block.imitate.piglin", false, true);
            case PLAYER_HEAD -> new ResolvedInstrument("custom_head", customSkullSound(above), false, true);
            default -> null;
        };
    }

    private static ResolvedInstrument fallbackBelow(Material type) {
        String name = type.name();
        if (name.contains("OBSERVER") || name.contains("STONE") || name.contains("QUARTZ")
                || name.contains("NETHERRACK") || name.contains("BEDROCK") || name.contains("OBSIDIAN")
                || name.contains("BRICK") || name.contains("CONCRETE") && !name.contains("POWDER")) {
            return new ResolvedInstrument("basedrum", "minecraft:block.note_block.basedrum", true, false);
        }
        if (name.contains("SAND") || name.contains("GRAVEL") || name.contains("CONCRETE_POWDER")) {
            return new ResolvedInstrument("snare", "minecraft:block.note_block.snare", true, false);
        }
        if (name.contains("GLASS") || type == Material.SEA_LANTERN || type == Material.BEACON) {
            return new ResolvedInstrument("hat", "minecraft:block.note_block.hat", true, false);
        }
        if (name.contains("PLANKS") || name.contains("LOG") || name.contains("WOOD")) {
            return new ResolvedInstrument("bass", "minecraft:block.note_block.bass", true, false);
        }
        return ResolvedInstrument.HARP;
    }

    @Nullable
    static String customSkullSound(Block skullBlock) {
        BlockState state = skullBlock.getState();
        if (state instanceof Skull skull) {
            NamespacedKey key = skull.getNoteBlockSound();
            return key != null ? key.asString() : null;
        }
        return null;
    }

    static Instrument bukkitInstrument(String serializedKey) {
        return switch (serializedKey) {
            case "basedrum" -> Instrument.BASS_DRUM;
            case "snare" -> Instrument.SNARE_DRUM;
            case "hat" -> Instrument.STICKS;
            case "bass" -> Instrument.BASS_GUITAR;
            case "flute" -> Instrument.FLUTE;
            case "bell" -> Instrument.BELL;
            case "guitar" -> Instrument.GUITAR;
            case "chime" -> Instrument.CHIME;
            case "xylophone" -> Instrument.XYLOPHONE;
            case "iron_xylophone" -> Instrument.IRON_XYLOPHONE;
            case "cow_bell" -> Instrument.COW_BELL;
            case "didgeridoo" -> Instrument.DIDGERIDOO;
            case "bit" -> Instrument.BIT;
            case "banjo" -> Instrument.BANJO;
            case "pling" -> Instrument.PLING;
            case "zombie" -> Instrument.ZOMBIE;
            case "skeleton" -> Instrument.SKELETON;
            case "creeper" -> Instrument.CREEPER;
            case "dragon" -> Instrument.DRAGON;
            case "wither_skeleton" -> Instrument.WITHER_SKELETON;
            case "piglin" -> Instrument.PIGLIN;
            case "custom_head" -> Instrument.CUSTOM_HEAD;
            default -> {
                try {
                    yield Instrument.valueOf(serializedKey.toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ignored) {
                    yield Instrument.PIANO;
                }
            }
        };
    }

    private record Handles(
            Class<?> craftBlockClass,
            MethodHandle getCraftWorld,
            MethodHandle getWorldHandle,
            MethodHandle getPosition,
            MethodHandle getBlockState,
            MethodHandle getBlock,
            MethodHandle updateNeighbourShapes,
            MethodHandle updateNeighborsAt,
            MethodHandle stateInstrument,
            MethodHandle serializedName,
            MethodHandle worksAbove,
            MethodHandle isTunable,
            MethodHandle hasCustomSound,
            MethodHandle getSoundEvent,
            MethodHandle holderValue,
            MethodHandle soundLocation
    ) {
        private static final int UPDATE_ALL = 3;

        @Nullable
        static Handles resolve() {
            try {
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                ClassLoader loader = NoteBlockPhysicsBridge.class.getClassLoader();
                Class<?> craftBlock = Class.forName("org.bukkit.craftbukkit.block.CraftBlock", false, loader);
                Class<?> craftWorld = Class.forName("org.bukkit.craftbukkit.CraftWorld", false, loader);
                Class<?> serverLevel = Class.forName("net.minecraft.server.level.ServerLevel", false, loader);
                Class<?> level = Class.forName("net.minecraft.world.level.Level", false, loader);
                Class<?> levelAccessor = Class.forName("net.minecraft.world.level.LevelAccessor", false, loader);
                Class<?> blockPos = Class.forName("net.minecraft.core.BlockPos", false, loader);
                Class<?> blockState = Class.forName("net.minecraft.world.level.block.state.BlockState", false, loader);
                Class<?> nmsBlock = Class.forName("net.minecraft.world.level.block.Block", false, loader);
                Class<?> instrument = Class.forName("net.minecraft.world.level.block.state.properties.NoteBlockInstrument", false, loader);
                Class<?> holder = Class.forName("net.minecraft.core.Holder", false, loader);
                Class<?> soundEvent = Class.forName("net.minecraft.sounds.SoundEvent", false, loader);

                return new Handles(
                        craftBlock,
                        lookup.findVirtual(craftBlock, "getCraftWorld", MethodType.methodType(craftWorld)),
                        lookup.findVirtual(craftWorld, "getHandle", MethodType.methodType(serverLevel)),
                        lookup.findVirtual(craftBlock, "getPosition", MethodType.methodType(blockPos)),
                        lookup.findVirtual(level, "getBlockState", MethodType.methodType(blockState, blockPos)),
                        lookup.findVirtual(blockState, "getBlock", MethodType.methodType(nmsBlock)),
                        lookup.findVirtual(blockState, "updateNeighbourShapes",
                                MethodType.methodType(void.class, levelAccessor, blockPos, int.class)),
                        lookup.findVirtual(levelAccessor, "updateNeighborsAt",
                                MethodType.methodType(void.class, blockPos, nmsBlock)),
                        lookup.findVirtual(blockState, "instrument", MethodType.methodType(instrument)),
                        lookup.findVirtual(instrument, "getSerializedName", MethodType.methodType(String.class)),
                        lookup.findVirtual(instrument, "worksAboveNoteBlock", MethodType.methodType(boolean.class)),
                        lookup.findVirtual(instrument, "isTunable", MethodType.methodType(boolean.class)),
                        lookup.findVirtual(instrument, "hasCustomSound", MethodType.methodType(boolean.class)),
                        lookup.findVirtual(instrument, "getSoundEvent", MethodType.methodType(holder)),
                        lookup.findVirtual(holder, "value", MethodType.methodType(Object.class)),
                        lookup.unreflect(soundEvent.getMethod("location"))
                );
            } catch (Throwable ignored) {
                return null;
            }
        }

        boolean notifyNeighbors(Block block) throws Throwable {
            if (!craftBlockClass.isInstance(block)) {
                return false;
            }
            Object craftWorld = getCraftWorld.invoke(block);
            Object level = getWorldHandle.invoke(craftWorld);
            Object pos = getPosition.invoke(block);
            Object state = getBlockState.invoke(level, pos);
            Object nmsBlock = getBlock.invoke(state);
            updateNeighbourShapes.invoke(state, level, pos, UPDATE_ALL);
            updateNeighborsAt.invoke(level, pos, nmsBlock);
            return true;
        }

        @Nullable
        ResolvedInstrument resolveAbove(Block above) throws Throwable {
            Object inst = instrumentOf(above);
            if (inst == null || !(boolean) worksAbove.invoke(inst)) {
                return null;
            }
            String key = (String) serializedName.invoke(inst);
            boolean custom = (boolean) hasCustomSound.invoke(inst);
            String sound = custom ? customSkullSound(above) : soundEventKey(inst);
            return new ResolvedInstrument(key, sound, (boolean) isTunable.invoke(inst), true);
        }

        @Nullable
        ResolvedInstrument resolveBelow(Block below) throws Throwable {
            Object inst = instrumentOf(below);
            if (inst == null) {
                return null;
            }
            if ((boolean) worksAbove.invoke(inst)) {
                return ResolvedInstrument.HARP;
            }
            String key = (String) serializedName.invoke(inst);
            return new ResolvedInstrument(key, soundEventKey(inst), (boolean) isTunable.invoke(inst), false);
        }

        @Nullable
        private Object instrumentOf(Block block) throws Throwable {
            if (!craftBlockClass.isInstance(block)) {
                return null;
            }
            Object craftWorld = getCraftWorld.invoke(block);
            Object level = getWorldHandle.invoke(craftWorld);
            Object pos = getPosition.invoke(block);
            Object state = getBlockState.invoke(level, pos);
            return stateInstrument.invoke(state);
        }

        private String soundEventKey(Object inst) throws Throwable {
            Object holder = getSoundEvent.invoke(inst);
            Object soundEvent = holderValue.invoke(holder);
            Object id = soundLocation.invoke(soundEvent);
            return id.toString();
        }
    }
}
