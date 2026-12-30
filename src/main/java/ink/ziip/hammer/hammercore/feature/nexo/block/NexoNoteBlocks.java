package ink.ziip.hammer.hammercore.feature.nexo.block;

import com.nexomc.customblockdata.CustomBlockData;
import com.nexomc.nexo.api.NexoBlocks;
import com.nexomc.nexo.nms.NMSHandlers;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameEvent;
import org.bukkit.GameMode;
import org.bukkit.Instrument;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Note;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.Statistic;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.NoteBlock;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.NotePlayEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.GenericGameEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredListener;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Keeps vanilla note blocks usable for redstone music, BUD pistons, observers and TNT duplicators
 * without ever entering Nexo's custom-block {@link NoteBlock} states.
 *
 * <p>When Paper's {@code block-updates.disable-noteblock-updates} is {@code true} (recommended),
 * every vanilla note block permanently stays at {@code instrument=harp,note=0,powered=false}.
 * Pitch ({@code 0..24}), power and effective instrument are tracked in Nexo's chunk
 * {@link CustomBlockData} container, while neighbour shape and redstone updates are emitted directly
 * so observers and TNT duplicator heads run at exact vanilla tick timing with zero visual flashing.</p>
 */
public final class NexoNoteBlocks implements AutoCloseable {
    private static final String PHYSICS_LISTENER =
            "com.nexomc.nexo.mechanics.custom_block.noteblock.NoteBlockMechanicPhysicsListener";
    private static final String REGULAR_LISTENER =
            "com.nexomc.nexo.mechanics.custom_block.noteblock.RegularNoteBlockListener";
    private static final float VANILLA_NOTE_VOLUME = 3.0f;
    private static final BlockFace[] SIDES = {BlockFace.DOWN, BlockFace.UP, BlockFace.NORTH,
            BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST};

    private final Plugin host;
    private final Plugin nexo;
    private final boolean isolatedMode;
    private final boolean automatic;
    private final Site[] sites;
    private final List<Hook> hooks = new ArrayList<>();
    private final Listener listener;
    private final Transitions transitions = new Transitions();
    private final Set<Site> updating = ConcurrentHashMap.newKeySet();

    private final NamespacedKey noteKey;
    private final NamespacedKey poweredKey;
    private final NamespacedKey instrumentKey;

    record StateOutcome(byte note, boolean playSound, boolean notifyNeighbors) {
    }

    // Shape and power changes can arrive as separate events in one tick when Paper updates are enabled.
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

        static Site of(Block block) {
            return new Site(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        }

        boolean matches(String name, int bx, int by, int bz, int verticalRange) {
            return x == bx && z == bz && Math.abs((long) y - by) <= verticalRange && world.equals(name);
        }
    }

    public static NexoNoteBlocks install(Plugin host, Plugin nexo, List<?> entries, boolean automatic, boolean enabled) {
        Site[] sites = entries.stream().map(Site::parse).distinct().toArray(Site[]::new);
        if (!enabled) {
            return null;
        }
        boolean updatesDisabled = NMSHandlers.handler().noteblockUpdatesDisabled();
        if (!updatesDisabled && !automatic && sites.length == 0) {
            return null;
        }
        return new NexoNoteBlocks(host, nexo, sites, automatic, updatesDisabled);
    }

    private NexoNoteBlocks(Plugin host, Plugin nexo, Site[] sites, boolean automatic, boolean updatesDisabled) {
        this.host = host;
        this.nexo = nexo;
        this.sites = sites;
        this.automatic = automatic;
        this.isolatedMode = updatesDisabled;
        this.noteKey = new NamespacedKey(nexo, "note");
        this.poweredKey = new NamespacedKey(nexo, "powered");
        this.instrumentKey = new NamespacedKey(nexo, "instrument");

        try {
            if (updatesDisabled) {
                // Intercept Nexo's built-in RegularNoteBlockListener if enabled in mechanics.yml so
                // our complete engine handles observer/piston instrument updates without BARRIER swaps.
                addOptionalHook(nexo, REGULAR_LISTENER, NotePlayEvent.getHandlerList(), event -> true);
                addOptionalHook(nexo, REGULAR_LISTENER, BlockPhysicsEvent.getHandlerList(), event -> true);
                addOptionalHook(nexo, REGULAR_LISTENER, PlayerInteractEvent.getHandlerList(), event -> true);
                this.listener = new IsolatedNoteBlockListener();
            } else {
                hooks.add(Hook.findRequired(nexo, PHYSICS_LISTENER, BlockPhysicsEvent.getHandlerList(),
                        event -> skipPhysics(((BlockPhysicsEvent) event).getBlock())));
                hooks.add(Hook.findRequired(nexo, PHYSICS_LISTENER, GenericGameEvent.getHandlerList(), event -> {
                    GenericGameEvent game = (GenericGameEvent) event;
                    if (game.isAsynchronous() || game.getEvent() != GameEvent.NOTE_BLOCK_PLAY) return false;
                    var location = game.getLocation();
                    return location.isWorldLoaded() && location.getWorld().isChunkLoaded(
                            location.getBlockX() >> 4, location.getBlockZ() >> 4) && vanilla(location.getBlock());
                }));
                addOptionalHook(nexo, PHYSICS_LISTENER, BlockPistonExtendEvent.getHandlerList(),
                        event -> allNoteBlocksVanilla(((BlockPistonExtendEvent) event).getBlocks()));
                addOptionalHook(nexo, PHYSICS_LISTENER, BlockPistonRetractEvent.getHandlerList(),
                        event -> allNoteBlocksVanilla(((BlockPistonRetractEvent) event).getBlocks()));
                this.listener = new FallbackInteractGuardListener();
            }

            for (Hook hook : hooks) {
                hook.install();
            }
            Bukkit.getPluginManager().registerEvents(listener, host);
            if (updatesDisabled) {
                normalizeConfiguredSitesInLoadedChunks();
            }
        } catch (RuntimeException | LinkageError failure) {
            close();
            throw failure;
        }
    }

    public boolean isIsolatedMode() {
        return isolatedMode;
    }

    private void addOptionalHook(Plugin owner, String className, HandlerList handlers, Predicate<Event> skip) {
        Hook hook = Hook.findOptional(owner, className, handlers, skip);
        if (hook != null) {
            hooks.add(hook);
        }
    }

    /**
     * Restores a note block that previously drifted into an unregistered Nexo custom_variation
     * back to a clean vanilla {@code instrument=harp,note=0,powered=false} block while preserving
     * its pitch and power in {@link CustomBlockData}.
     */
    public static boolean restoreCorruptedNoteBlock(@Nullable Plugin nexo, @Nullable Block block) {
        if (nexo == null || block == null || block.getType() != Material.NOTE_BLOCK) {
            return false;
        }
        BlockData raw = block.getBlockData();
        if (!(raw instanceof NoteBlock current)) {
            return false;
        }
        PersistentDataContainer pdc = new CustomBlockData(block, nexo);
        NamespacedKey noteKey = new NamespacedKey(nexo, "note");
        NamespacedKey poweredKey = new NamespacedKey(nexo, "powered");
        NamespacedKey instrumentKey = new NamespacedKey(nexo, "instrument");
        NoteBlockPhysicsBridge.ResolvedInstrument resolved = NoteBlockPhysicsBridge.resolveInstrument(block);
        migrateBlockDataToPdc(pdc, noteKey, poweredKey, instrumentKey,
                current.getNote().getId(), current.isPowered(), resolved.key());
        resetToDefaultVanillaBlockData(block);
        return true;
    }

    static void migrateBlockDataToPdc(
            PersistentDataContainer pdc,
            NamespacedKey noteKey,
            NamespacedKey poweredKey,
            NamespacedKey instrumentKey,
            byte blockNote,
            boolean blockPowered,
            String effectiveInstrument
    ) {
        if (!pdc.has(noteKey, PersistentDataType.BYTE) && blockNote > 0 && blockNote < 25) {
            pdc.set(noteKey, PersistentDataType.BYTE, blockNote);
        }
        if (!pdc.has(poweredKey, PersistentDataType.BOOLEAN) && blockPowered) {
            pdc.set(poweredKey, PersistentDataType.BOOLEAN, true);
        }
        writeInstrument(pdc, instrumentKey, effectiveInstrument);
    }

    static byte readNote(PersistentDataContainer pdc, NamespacedKey noteKey) {
        byte note = pdc.getOrDefault(noteKey, PersistentDataType.BYTE, (byte) 0);
        return (note < 0 || note >= 25) ? 0 : note;
    }

    static void writeNote(PersistentDataContainer pdc, NamespacedKey noteKey, byte note) {
        if (note <= 0 || note >= 25) {
            pdc.remove(noteKey);
        } else {
            pdc.set(noteKey, PersistentDataType.BYTE, note);
        }
    }

    static boolean readPowered(PersistentDataContainer pdc, NamespacedKey poweredKey) {
        return Boolean.TRUE.equals(pdc.get(poweredKey, PersistentDataType.BOOLEAN));
    }

    static void writePowered(PersistentDataContainer pdc, NamespacedKey poweredKey, boolean powered) {
        if (powered) {
            pdc.set(poweredKey, PersistentDataType.BOOLEAN, true);
        } else {
            pdc.remove(poweredKey);
        }
    }

    static String readInstrument(PersistentDataContainer pdc, NamespacedKey instrumentKey) {
        String stored = pdc.get(instrumentKey, PersistentDataType.STRING);
        return (stored == null || stored.isBlank()) ? NoteBlockPhysicsBridge.ResolvedInstrument.HARP.key() : stored;
    }

    static void writeInstrument(PersistentDataContainer pdc, NamespacedKey instrumentKey, String instrument) {
        if (instrument == null || instrument.isBlank()
                || NoteBlockPhysicsBridge.ResolvedInstrument.HARP.key().equals(instrument)) {
            pdc.remove(instrumentKey);
        } else {
            pdc.set(instrumentKey, PersistentDataType.STRING, instrument);
        }
    }

    static StateOutcome applyRightClickTune(
            PersistentDataContainer pdc,
            NamespacedKey noteKey,
            NamespacedKey instrumentKey,
            String currentInstrument
    ) {
        byte next = (byte) ((readNote(pdc, noteKey) + 1) % 25);
        writeNote(pdc, noteKey, next);
        writeInstrument(pdc, instrumentKey, currentInstrument);
        return new StateOutcome(next, true, true);
    }

    static StateOutcome applyPhysicsUpdate(
            PersistentDataContainer pdc,
            NamespacedKey noteKey,
            NamespacedKey poweredKey,
            NamespacedKey instrumentKey,
            boolean nowPowered,
            String nowInstrument
    ) {
        boolean wasPowered = readPowered(pdc, poweredKey);
        String prevInstrument = readInstrument(pdc, instrumentKey);
        boolean powerChanged = nowPowered != wasPowered;
        boolean instrumentChanged = !prevInstrument.equals(nowInstrument);
        if (powerChanged) {
            writePowered(pdc, poweredKey, nowPowered);
        }
        if (instrumentChanged) {
            writeInstrument(pdc, instrumentKey, nowInstrument);
        }
        byte note = readNote(pdc, noteKey);
        return new StateOutcome(note, !wasPowered && nowPowered, powerChanged || instrumentChanged);
    }

    static boolean shouldBypassRightClickTune(
            boolean sneaking,
            @Nullable ItemStack mainHand,
            @Nullable ItemStack offHand,
            BlockFace clickedFace
    ) {
        boolean mainEmpty = mainHand == null || mainHand.isEmpty();
        boolean offEmpty = offHand == null || offHand.isEmpty();
        return shouldBypassRightClickTune(
                sneaking,
                mainEmpty,
                mainEmpty ? null : mainHand.getType(),
                offEmpty,
                offEmpty ? null : offHand.getType(),
                clickedFace
        );
    }

    static boolean shouldBypassRightClickTune(
            boolean sneaking,
            boolean mainEmpty,
            @Nullable Material mainType,
            boolean offEmpty,
            @Nullable Material offType,
            BlockFace clickedFace
    ) {
        if (sneaking && (!mainEmpty || !offEmpty)) {
            return true;
        }
        if (clickedFace == BlockFace.UP) {
            Material active = !mainEmpty ? mainType : (!offEmpty ? offType : null);
            return active != null && isTopInstrumentSkull(active);
        }
        return false;
    }

    static boolean isTopInstrumentSkull(@Nullable Material type) {
        if (type == null || isAirMaterial(type)) {
            return false;
        }
        if (Bukkit.getServer() != null) {
            try {
                Tag<Material> topInstruments = Bukkit.getTag(
                        Tag.REGISTRY_ITEMS,
                        NamespacedKey.minecraft("note_block_top_instruments"),
                        Material.class
                );
                if (topInstruments != null && topInstruments.isTagged(type)) {
                    return true;
                }
            } catch (RuntimeException | LinkageError ignored) {
                // Fall back to explicit skull materials if tag registry is unavailable.
            }
        }
        return switch (type) {
            case SKELETON_SKULL, WITHER_SKELETON_SKULL, ZOMBIE_HEAD, PLAYER_HEAD,
                 CREEPER_HEAD, DRAGON_HEAD, PIGLIN_HEAD -> true;
            default -> false;
        };
    }

    private static boolean isAirMaterial(@Nullable Material type) {
        return type == null || type == Material.AIR || type == Material.CAVE_AIR || type == Material.VOID_AIR;
    }

    static float pitchForNote(byte note) {
        return (float) Math.pow(2.0, (note - 12.0) / 12.0);
    }

    private static void resetToDefaultVanillaBlockData(Block block) {
        NoteBlock clean = (NoteBlock) Material.NOTE_BLOCK.createBlockData();
        clean.setInstrument(Instrument.PIANO);
        clean.setNote(new Note(0));
        clean.setPowered(false);
        block.setBlockData(clean, false);
    }

    private void normalizeVanillaBlockIfNeeded(Block block, PersistentDataContainer pdc, String effectiveInstrument) {
        if (!(block.getBlockData() instanceof NoteBlock data)) {
            return;
        }
        if (data.getInstrument() != Instrument.PIANO || data.getNote().getId() != 0 || data.isPowered()) {
            migrateBlockDataToPdc(pdc, noteKey, poweredKey, instrumentKey,
                    data.getNote().getId(), data.isPowered(), effectiveInstrument);
            resetToDefaultVanillaBlockData(block);
        }
    }

    private void normalizeConfiguredSitesInLoadedChunks() {
        for (Site site : sites) {
            World world = Bukkit.getWorld(site.world);
            if (world == null || !world.isChunkLoaded(site.x >> 4, site.z >> 4)) {
                continue;
            }
            Block block = world.getBlockAt(site.x, site.y, site.z);
            if (block.getType() == Material.NOTE_BLOCK && !NexoBlocks.isNexoNoteBlock(block)) {
                PersistentDataContainer pdc = new CustomBlockData(block, nexo);
                NoteBlockPhysicsBridge.ResolvedInstrument resolved = NoteBlockPhysicsBridge.resolveInstrument(block);
                normalizeVanillaBlockIfNeeded(block, pdc, resolved.key());
            }
        }
    }

    private void emitUpdatesSafely(Block block) {
        Site key = Site.of(block);
        if (!updating.add(key)) {
            return;
        }
        try {
            NoteBlockPhysicsBridge.notifyNeighbors(block);
        } finally {
            updating.remove(key);
        }
    }

    private void playVanillaNote(
            Block block,
            @Nullable Player source,
            byte note,
            NoteBlockPhysicsBridge.ResolvedInstrument resolved,
            boolean emitGameEvent
    ) {
        Block above = block.getRelative(BlockFace.UP);
        if (!resolved.worksAbove() && !isAirMaterial(above.getType())) {
            return;
        }
        if (emitGameEvent) {
            Location center = block.getLocation().add(0.5, 0.5, 0.5);
            block.getWorld().sendGameEvent(source, GameEvent.NOTE_BLOCK_PLAY, center.toVector());
        }
        String soundKey = resolved.soundKey();
        if (soundKey == null || soundKey.isBlank()) {
            return;
        }
        Location center = block.getLocation().add(0.5, 0.5, 0.5);
        float pitch = resolved.tunable() ? pitchForNote(note) : 1.0f;
        block.getWorld().playSound(center, soundKey, SoundCategory.RECORDS, VANILLA_NOTE_VOLUME, pitch);
        if (resolved.tunable()) {
            block.getWorld().spawnParticle(
                    Particle.NOTE,
                    center.getX(),
                    block.getY() + 1.2,
                    center.getZ(),
                    0,
                    note / 24.0,
                    0.0,
                    0.0,
                    1.0
            );
        }
    }

    private final class IsolatedNoteBlockListener implements Listener {

        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void onPlace(BlockPlaceEvent event) {
            Block block = event.getBlockPlaced();
            if (block.getType() != Material.NOTE_BLOCK || NexoBlocks.isCustomBlock(event.getItemInHand())) {
                return;
            }
            resetToDefaultVanillaBlockData(block);
            PersistentDataContainer pdc = new CustomBlockData(block, nexo);
            NoteBlockPhysicsBridge.ResolvedInstrument resolved = NoteBlockPhysicsBridge.resolveInstrument(block);
            writeNote(pdc, noteKey, (byte) 0);
            writePowered(pdc, poweredKey, block.isBlockIndirectlyPowered());
            writeInstrument(pdc, instrumentKey, resolved.key());
        }

        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void onInteract(PlayerInteractEvent event) {
            Block block = event.getClickedBlock();
            if (block == null || block.getType() != Material.NOTE_BLOCK || NexoBlocks.isNexoNoteBlock(block)) {
                return;
            }
            Action action = event.getAction();
            Player player = event.getPlayer();
            if (action == Action.LEFT_CLICK_BLOCK) {
                if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) {
                    return;
                }
                // When a mob head sits above a vanilla note block whose BlockData is harp/0/false,
                // vanilla NoteBlock#attack sees non-air above HARP and skips NotePlayEvent; play it here.
                NoteBlockPhysicsBridge.ResolvedInstrument resolved = NoteBlockPhysicsBridge.resolveInstrument(block);
                if (resolved.worksAbove()) {
                    PersistentDataContainer pdc = new CustomBlockData(block, nexo);
                    normalizeVanillaBlockIfNeeded(block, pdc, resolved.key());
                    byte note = readNote(pdc, noteKey);
                    playVanillaNote(block, player, note, resolved, true);
                    player.incrementStatistic(Statistic.NOTEBLOCK_PLAYED);
                }
                return;
            }

            if (action != Action.RIGHT_CLICK_BLOCK || event.useInteractedBlock() == Event.Result.DENY) {
                return;
            }
            PlayerInventory inv = player.getInventory();
            if (shouldBypassRightClickTune(player.isSneaking(), inv.getItemInMainHand(), inv.getItemInOffHand(), event.getBlockFace())) {
                return;
            }

            // Cancel both block & item use so off-hand does not double-tune and held blocks are not placed.
            event.setCancelled(true);
            if (event.getHand() != null && event.getHand() != EquipmentSlot.HAND) {
                return;
            }

            PersistentDataContainer pdc = new CustomBlockData(block, nexo);
            NoteBlockPhysicsBridge.ResolvedInstrument resolved = NoteBlockPhysicsBridge.resolveInstrument(block);
            normalizeVanillaBlockIfNeeded(block, pdc, resolved.key());
            StateOutcome outcome = applyRightClickTune(pdc, noteKey, instrumentKey, resolved.key());
            player.swingMainHand();
            player.incrementStatistic(Statistic.NOTEBLOCK_TUNED);
            if (outcome.playSound()) {
                playVanillaNote(block, player, outcome.note(), resolved, true);
            }
            if (outcome.notifyNeighbors()) {
                emitUpdatesSafely(block);
            }
        }

        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void onNotePlay(NotePlayEvent event) {
            Block block = event.getBlock();
            if (block.getType() != Material.NOTE_BLOCK || NexoBlocks.isNexoNoteBlock(block)) {
                return;
            }
            // Cancel vanilla's default harp/0 playback and play the PDC-backed note & instrument instead.
            // Vanilla NoteBlock#playNote already emitted GameEvent.NOTE_BLOCK_PLAY before triggerEvent.
            event.setCancelled(true);
            PersistentDataContainer pdc = new CustomBlockData(block, nexo);
            NoteBlockPhysicsBridge.ResolvedInstrument resolved = NoteBlockPhysicsBridge.resolveInstrument(block);
            normalizeVanillaBlockIfNeeded(block, pdc, resolved.key());
            byte note = readNote(pdc, noteKey);
            playVanillaNote(block, null, note, resolved, false);
        }

        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void onPhysics(BlockPhysicsEvent event) {
            Block block = event.getBlock();
            if (block.getType() != Material.NOTE_BLOCK) {
                return;
            }
            Site site = Site.of(block);
            if (updating.contains(site) || NexoBlocks.isNexoNoteBlock(block)) {
                return;
            }
            PersistentDataContainer pdc = new CustomBlockData(block, nexo);
            NoteBlockPhysicsBridge.ResolvedInstrument resolved = NoteBlockPhysicsBridge.resolveInstrument(block);
            normalizeVanillaBlockIfNeeded(block, pdc, resolved.key());
            StateOutcome outcome = applyPhysicsUpdate(
                    pdc, noteKey, poweredKey, instrumentKey,
                    block.isBlockIndirectlyPowered(), resolved.key()
            );
            if (outcome.playSound()) {
                playVanillaNote(block, null, outcome.note(), resolved, true);
            }
            if (outcome.notifyNeighbors()) {
                emitUpdatesSafely(block);
            }
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onChunkLoad(ChunkLoadEvent event) {
            if (sites.length == 0) {
                return;
            }
            Chunk chunk = event.getChunk();
            String worldName = chunk.getWorld().getName();
            int cx = chunk.getX(), cz = chunk.getZ();
            for (Site site : sites) {
                if ((site.x >> 4) == cx && (site.z >> 4) == cz && site.world.equals(worldName)) {
                    Block block = chunk.getWorld().getBlockAt(site.x, site.y, site.z);
                    if (block.getType() == Material.NOTE_BLOCK && !NexoBlocks.isNexoNoteBlock(block)) {
                        PersistentDataContainer pdc = new CustomBlockData(block, nexo);
                        NoteBlockPhysicsBridge.ResolvedInstrument resolved = NoteBlockPhysicsBridge.resolveInstrument(block);
                        normalizeVanillaBlockIfNeeded(block, pdc, resolved.key());
                    }
                }
            }
        }
    }

    /**
     * Defense-in-depth guard used only when Paper's {@code disable-noteblock-updates} is left {@code false}:
     * prevents player right-clicks on a vanilla note block from ever cycling onto a mapped Nexo variation.
     */
    private final class FallbackInteractGuardListener implements Listener {
        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void onInteract(PlayerInteractEvent event) {
            if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.useInteractedBlock() == Event.Result.DENY) {
                return;
            }
            Block block = event.getClickedBlock();
            if (block == null || block.getType() != Material.NOTE_BLOCK || NexoBlocks.isNexoNoteBlock(block)) {
                return;
            }
            Player player = event.getPlayer();
            PlayerInventory inv = player.getInventory();
            if (shouldBypassRightClickTune(player.isSneaking(), inv.getItemInMainHand(), inv.getItemInOffHand(), event.getBlockFace())) {
                return;
            }
            if (!(block.getBlockData() instanceof NoteBlock current)) {
                return;
            }
            NoteBlock candidate = (NoteBlock) current.clone();
            int start = current.getNote().getId();
            int chosen = -1;
            for (int step = 1; step <= 25; step++) {
                int next = (start + step) % 25;
                candidate.setNote(new Note(next));
                if (NexoBlocks.noteBlockMechanic(candidate) == null) {
                    chosen = next;
                    break;
                }
            }
            if (chosen == (start + 1) % 25) {
                return;
            }
            event.setCancelled(true);
            if (event.getHand() != null && event.getHand() != EquipmentSlot.HAND) {
                return;
            }
            if (chosen < 0) {
                // Entire instrument row is occupied by Nexo; fall back to PIANO so it stays vanilla.
                candidate.setInstrument(Instrument.PIANO);
                chosen = (start + 1) % 25;
                candidate.setNote(new Note(chosen));
            }
            block.setBlockData(candidate, true);
            player.swingMainHand();
            player.incrementStatistic(Statistic.NOTEBLOCK_TUNED);
            NoteBlockPhysicsBridge.ResolvedInstrument resolved = NoteBlockPhysicsBridge.resolveInstrument(block);
            playVanillaNote(block, player, (byte) chosen, resolved, true);
        }
    }

    private boolean allNoteBlocksVanilla(List<Block> moved) {
        boolean sawNoteBlock = false;
        for (Block block : moved) {
            if (block.getType() == Material.NOTE_BLOCK) {
                sawNoteBlock = true;
                if (NexoBlocks.isNexoNoteBlock(block)) {
                    return false;
                }
            }
        }
        return sawNoteBlock;
    }

    // Nexo 1.30 inspects just this vertical column when disable-noteblock-updates is false.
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
        NoteBlock note = (NoteBlock) block.getBlockData();
        boolean mapped = NexoBlocks.noteBlockMechanic(note) != null;
        var site = Site.of(block);
        if (transitions.vanilla(Bukkit.getCurrentTick(), site, note.getNote().getId(), mapped)) return true;
        return note.getInstrument() == Instrument.BASS_DRUM && isDuplicator(block);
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

    @Override
    public void close() {
        if (listener != null) {
            HandlerList.unregisterAll(listener);
        }
        for (int i = hooks.size() - 1; i >= 0; i--) {
            hooks.get(i).restore();
        }
        hooks.clear();
        updating.clear();
    }

    private record Hook(HandlerList handlers, RegisteredListener original, RegisteredListener filtered) {
        @Nullable
        static Hook findOptional(Plugin nexo, String className, HandlerList handlers, Predicate<Event> skip) {
            var found = Arrays.stream(handlers.getRegisteredListeners())
                    .filter(r -> r.getPlugin() == nexo && className.equals(r.getListener().getClass().getName()))
                    .toList();
            if (found.size() != 1) {
                return null;
            }
            return wrap(nexo, handlers, found.getFirst(), skip);
        }

        static Hook findRequired(Plugin nexo, String className, HandlerList handlers, Predicate<Event> skip) {
            Hook hook = findOptional(nexo, className, handlers, skip);
            if (hook == null) {
                throw new IllegalStateException("Expected one Nexo listener " + className
                        + ". Check disable-noteblock-updates and Nexo mechanics.");
            }
            return hook;
        }

        private static Hook wrap(Plugin nexo, HandlerList handlers, RegisteredListener original, Predicate<Event> skip) {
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
