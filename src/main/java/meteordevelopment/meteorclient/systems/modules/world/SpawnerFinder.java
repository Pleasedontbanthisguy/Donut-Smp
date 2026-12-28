/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.ServerBlockActionEvent;
import meteordevelopment.meteorclient.events.packets.ServerBlockChangesEvent;
import meteordevelopment.meteorclient.events.packets.ServerSpawnerDataEvent;
import meteordevelopment.meteorclient.events.packets.ServerWorldEvent;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.BlockUpdateEvent;
import meteordevelopment.meteorclient.events.world.ChunkDataEvent;
import meteordevelopment.meteorclient.events.world.ChunkUnloadingEvent;
import meteordevelopment.meteorclient.events.world.ChunkViewChangingEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.render.WorldMarkerHudSpace;
import meteordevelopment.meteorclient.utils.render.WorldMarkerLabel;
import meteordevelopment.meteorclient.utils.render.WorldMarkerLabelLayout;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Finds loaded spawners and separately reports received spawner-related effects. */
public final class SpawnerFinder extends Module {
    private static final int MAX_FOUND = 4096;
    private static final int TERRAIN_WORK_PER_TICK = 8192;
    private static final int BLOCK_ENTITIES_PER_VISIT = 64;
    private enum MarkerOrder { Nearest, Farthest }
    private final SpawnerSignals signals = new SpawnerSignals();
    private final SettingGroup general = settings.getDefaultGroup();
    private final SettingGroup display = settings.createGroup("Display");
    private final Setting<Boolean> normal = general.add(new BoolSetting.Builder().name("normal-spawners")
        .description("Show normal spawners.").defaultValue(true).build());
    private final Setting<Boolean> trial = general.add(new BoolSetting.Builder().name("trial-spawners")
        .description("Show trial spawners and their received block state.").defaultValue(true).build());
    private final Setting<Boolean> terrain = general.add(new BoolSetting.Builder().name("scan-loaded-block-states")
        .description("Scan the full height of loaded chunks, including spawners without a loaded block entity.")
        .defaultValue(true).onChanged(_ -> { if (this.level != null) beginScan(); }).build());
    private final Setting<Boolean> prioritizeChunkSpawners = general.add(new BoolSetting.Builder().name("prioritize-chunk-spawners")
        .description("Check block entities in newly loaded chunks before continuing the terrain queue. Disable for timing comparisons.")
        .defaultValue(true).build());
    private final Setting<Boolean> events = general.add(new BoolSetting.Builder().name("server-events")
        .description("Record received spawner reset, spawn-effect and trial detection-effect events. Effects can have other causes.")
        .defaultValue(true).onChanged(enabled -> { if (!enabled) signals.clear(); }).build());
    private final Setting<Boolean> chunkEntityReports = general.add(new BoolSetting.Builder().name("chunk-spawner-reports")
        .description("Show unverified chunk block-entity reports when the received block state differs.")
        .defaultValue(false).visible(events::get).onChanged(enabled -> { if (!enabled) signals.clearChunkRecords(); }).build());
    private final Setting<Boolean> dataReports = general.add(new BoolSetting.Builder().name("spawner-data-reports")
        .description("Show unverified spawner data packets when the block is hidden or unloaded.")
        .defaultValue(false).visible(events::get).onChanged(enabled -> { if (!enabled) signals.clearDataRecords(); }).build());
    private final Setting<Integer> eventSeconds = general.add(new IntSetting.Builder().name("event-seconds")
        .description("How long to retain each received event position.").defaultValue(120)
        .range(1, 3600).sliderRange(10, 600).visible(events::get).build());
    private final Setting<Integer> chunksPerTick = general.add(new IntSetting.Builder().name("chunks-per-tick")
        .description("Maximum loaded chunks visited per tick. Block state reads also have a separate budget.")
        .defaultValue(8).range(1, 64).sliderRange(1, 32).build());
    private final Setting<Integer> distance = general.add(new IntSetting.Builder().name("display-distance")
        .description("Maximum distance to show; zero has no client distance filter.")
        .defaultValue(0).range(0, 30000).sliderRange(0, 1024).build());
    private final Setting<Boolean> markers = display.add(new BoolSetting.Builder().name("spawner-markers")
        .description("Outline loaded spawner blocks.").defaultValue(true).build());
    private final Setting<Boolean> eventMarkers = display.add(new BoolSetting.Builder().name("event-markers")
        .description("Mark reported event positions, which might not contain a spawner.")
        .defaultValue(true).visible(events::get).build());
    private final Setting<Boolean> labels = display.add(new BoolSetting.Builder().name("labels")
        .description("Label loaded spawners and received event positions.").defaultValue(true).build());
    private final Setting<Integer> markerLimit = display.add(new IntSetting.Builder().name("marker-limit")
        .description("Maximum spawner markers and event markers to draw in each category.")
        .defaultValue(32).range(1, 128).sliderRange(1, 64).build());
    private final Setting<MarkerOrder> markerOrder = display.add(new EnumSetting.Builder<MarkerOrder>().name("spawner-order")
        .description("Which loaded spawners are shown first in the markers and report.")
        .defaultValue(MarkerOrder.Nearest).onChanged(_ -> renderTicks = 0).build());
    private final Setting<SettingColor> spawnerColor = display.add(new ColorSetting.Builder().name("spawner-color")
        .description("Color for loaded spawner blocks.").defaultValue(new SettingColor(185, 120, 255, 230)).build());
    private final Setting<SettingColor> eventColor = display.add(new ColorSetting.Builder().name("event-color")
        .description("Color for received event positions.").defaultValue(new SettingColor(255, 185, 75, 230)).build());

    record Found(BlockPos pos, boolean trial) { Found { pos = pos.immutable(); } }
    private record Live(BlockState state, boolean hasBlockEntity) {}
    private final WorldMarkerLabelLayout labelLayout = new WorldMarkerLabelLayout();
    private final Vector3d labelPosition = new Vector3d();
    private ClientLevel level;
    private ClientPacketListener connection;
    private final Map<ChunkPos, Map<BlockPos, Found>> found = new HashMap<>();
    private final LinkedHashSet<ChunkPos> pending = new LinkedHashSet<>();
    private final LinkedHashSet<ChunkPos> priority = new LinkedHashSet<>();
    private final Set<ChunkPos> publishedBlockEntities = new HashSet<>();
    private List<Found> renderFound = List.of();
    private List<SpawnerSignals.Report> renderEvents = List.of();
    private LevelChunk scanChunk;
    private SpawnerTerrainScan terrainScan;
    private boolean seedNeeded, indexLimited, priorityTurn = true;
    private int foundCount, renderTicks;
    private SpawnerTiming timing;

    public SpawnerFinder() {
        super(Categories.World, "spawner-finder", "Finds loaded spawners and records received spawner-related events.");
    }

    @Override public void onActivate() { clear(); }
    @Override public void onDeactivate() { clear(); }
    @EventHandler private void onLeave(GameLeftEvent event) { clear(); }

    private void clear() {
        signals.clear();
        timing = null;
        clearIndex();
        seedNeeded = true;
        priorityTurn = true;
        renderEvents = List.of();
        level = null;
        connection = null;
        labelLayout.clear();
    }

    private boolean syncWorld() {
        if (mc.level == null || mc.player == null || mc.getConnection() == null) {
            clear();
            return false;
        }
        if (level != mc.level || connection != mc.getConnection()) {
            clear();
            level = mc.level;
            connection = mc.getConnection();
        }
        return true;
    }

    private static long now() { return System.nanoTime() / 1_000_000L; }
    public boolean wantsSpawnerEvents() { return isActive() && events.get(); }
    public boolean wantsChunkSpawnerReports() { return wantsSpawnerEvents() && chunkEntityReports.get(); }
    public boolean watchesSpawnerBlockUpdates() {
        return wantsSpawnerEvents() && (chunkEntityReports.get() || dataReports.get()) && signals.size() > 0;
    }
    public boolean wantsSpawnerData(ClientboundBlockEntityDataPacket packet) {
        if (!wantsSpawnerEvents() || !dataReports.get() || packet == null) return false;
        var kind = SpawnerSignals.classifyData(packet.getType());
        return kind == SpawnerSignals.Kind.DATA_NORMAL && normal.get() || kind == SpawnerSignals.Kind.DATA_TRIAL && trial.get();
    }
    public void observeChunkSpawners(ClientboundLevelChunkWithLightPacket packet, LevelChunk chunk) {
        if (!wantsChunkSpawnerReports() || !syncWorld() || packet.x() != chunk.getPos().x()
            || packet.z() != chunk.getPos().z() || loadedChunk(chunk.getPos()) != chunk) return;
        long time = now();
        signals.expire(time, eventSeconds.get() * 1000L);
        int[] added = { 0 };
        packet.chunkData().forEachBlockEntityTag(packet.x(), packet.z(), (pos, type, ignored) -> {
            if (added[0] >= SpawnerSignals.CAPACITY || type == null || pos.getY() < level.getMinY()
                || pos.getY() > level.getMaxY() || type.isValid(chunk.getBlockState(pos))) return;
            SpawnerSignals.Kind kind = type == BlockEntityTypes.MOB_SPAWNER && normal.get() ? SpawnerSignals.Kind.CHUNK_NORMAL
                : type == BlockEntityTypes.TRIAL_SPAWNER && trial.get() ? SpawnerSignals.Kind.CHUNK_TRIAL : null;
            if (kind == null) return;
            signals.record(kind, pos, 0, time);
            added[0]++;
        });
        if (added[0] > 0) renderTicks = 0;
    }
    public boolean wantsBlockEvent(ClientboundBlockEventPacket packet) {
        return wantsSpawnerEvents() && SpawnerSignals.classify(packet) != null;
    }
    public boolean wantsWorldEvent(ClientboundLevelEventPacket packet) {
        return wantsSpawnerEvents() && SpawnerSignals.classify(packet) != null;
    }

    @EventHandler private void onSpawnerData(ServerSpawnerDataEvent event) {
        var packet = event.packet();
        if (!wantsSpawnerData(packet) || !syncWorld()) return;
        BlockPos pos = packet.getPos();
        if (pos.getY() < level.getMinY() || pos.getY() > level.getMaxY()) return;
        var chunk = loadedChunk(ChunkPos.containing(pos));
        if (chunk != null && packet.getType().isValid(chunk.getBlockState(pos))) {
            signals.clearDataRecordsAt(pos);
            return;
        }
        long time = now();
        signals.expire(time, eventSeconds.get() * 1000L);
        signals.record(SpawnerSignals.classifyData(packet.getType()), pos, 0, time);
        renderTicks = 0;
    }

    @EventHandler private void onServerBlockChanges(ServerBlockChangesEvent event) {
        if (!watchesSpawnerBlockUpdates() || !syncWorld()) return;
        switch (event.packet()) {
            case ClientboundBlockUpdatePacket packet -> clearReportedPosition(packet.getPos());
            case ClientboundSectionBlocksUpdatePacket packet -> packet.runUpdates((pos, state) -> clearReportedPosition(pos));
            default -> { }
        }
    }

    private void clearReportedPosition(BlockPos pos) {
        if (chunkEntityReports.get()) signals.clearChunkRecordsAt(pos);
        if (dataReports.get()) signals.clearDataRecordsAt(pos);
    }

    @EventHandler private void onBlockAction(ServerBlockActionEvent event) {
        if (!wantsSpawnerEvents()) return;
        var packet = event.packet();
        SpawnerSignals.Kind kind = SpawnerSignals.classify(packet);
        if (kind == null || !syncWorld()) return;
        long time = now();
        signals.expire(time, eventSeconds.get() * 1000L);
        signals.record(kind, packet.getPos(), packet.getB1(), time);
    }

    @EventHandler private void onWorldEvent(ServerWorldEvent event) {
        if (!wantsSpawnerEvents()) return;
        var packet = event.packet();
        SpawnerSignals.Kind kind = SpawnerSignals.classify(packet);
        if (kind == null || !syncWorld()) return;
        long time = now();
        signals.expire(time, eventSeconds.get() * 1000L);
        signals.record(kind, packet.getPos(), packet.getData(), time);
    }

    @EventHandler private void onChunkData(ChunkDataEvent event) {
        long start = startSample();
        if (!syncWorld()) return;
        ChunkPos pos = event.chunk().getPos();
        if (loadedChunk(pos) != event.chunk()) return;
        signals.clearChunkRecords(pos);
        if (dataReports.get()) signals.clearDataRecords(pos);
        forgetChunk(pos);
        int ahead = pending.size();
        pending.add(pos);
        if (timing != null) timing.queued(pos, ahead, start, System.nanoTime());
        if (prioritizeChunkSpawners.get() && !event.chunk().getBlockEntities().isEmpty()) priority.add(pos);
        sample(SpawnerTiming.Part.ChunkLoad, start);
    }

    @EventHandler private void onChunkUnloading(ChunkUnloadingEvent event) {
        if (level != mc.level) return;
        signals.clearChunkRecords(event.chunk().getPos());
        long start = startSample();
        forgetChunk(event.chunk().getPos());
        sample(SpawnerTiming.Part.ChunkRemoval, start);
    }

    @EventHandler private void onChunkViewChanging(ChunkViewChangingEvent event) {
        if (level != mc.level) return;
        long start = startSample();
        pending.removeIf(pos -> outsideView(pos, event));
        priority.removeIf(pos -> outsideView(pos, event));
        publishedBlockEntities.removeIf(pos -> outsideView(pos, event));
        if (scanChunk != null && outsideView(scanChunk.getPos(), event)) finishChunk();
        var entries = found.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            if (!outsideView(entry.getKey(), event)) continue;
            foundCount -= entry.getValue().size();
            entries.remove();
            renderTicks = 0;
        }
        sample(SpawnerTiming.Part.ChunkRemoval, start);
    }

    private static boolean outsideView(ChunkPos pos, ChunkViewChangingEvent event) {
        return Math.abs(pos.x() - event.centerX()) > event.radius() || Math.abs(pos.z() - event.centerZ()) > event.radius();
    }

    @EventHandler private void onBlockUpdate(BlockUpdateEvent event) {
        if ((wantsChunkSpawnerReports() || wantsSpawnerEvents() && dataReports.get()) && syncWorld()) {
            clearReportedPosition(event.pos);
        }
        if (event.oldState == null || event.oldState.getBlock() == event.newState.getBlock()
            || !(SpawnerTerrainScan.isSpawner(event.oldState) || SpawnerTerrainScan.isSpawner(event.newState)) || !syncWorld()) return;
        long start = startSample();
        updateSpawner(event.pos);
        sample(SpawnerTiming.Part.BlockUpdate, start);
    }

    private void updateSpawner(BlockPos pos) {
        ChunkPos chunkPos = ChunkPos.containing(pos);
        LevelChunk chunk = loadedChunk(chunkPos);
        if (chunk == null) return;
        BlockState state = chunk.getBlockState(pos);
        if (SpawnerTerrainScan.isSpawner(state)) {
            Found spawner = terrain.get() ? new Found(pos, state.is(Blocks.TRIAL_SPAWNER))
                : classify(chunk.getBlockEntities().get(pos), state);
            if (spawner != null) {
                recordSpawner(chunkPos, spawner);
                return;
            }
            // Vanilla may finish installing a block entity after the block state changes.
            pending.add(chunkPos);
        }

        var entries = found.get(chunkPos);
        if (entries != null && entries.remove(pos) != null) {
            if (entries.isEmpty()) found.remove(chunkPos);
            foundCount--;
            renderTicks = 0;
        }
    }

    @EventHandler private void onTick(TickEvent.Post event) {
        if (!syncWorld()) return;
        signals.expire(now(), eventSeconds.get() * 1000L);
        if (seedNeeded) {
            seedNeeded = false;
            queueLoadedChunks();
        }

        if (timing != null) timing.tick(pending.size());
        if (!pending.isEmpty()) {
            long start = startSample();
            scanPending();
            sample(SpawnerTiming.Part.Scan, start);
        }
        if (renderTicks-- <= 0) {
            renderFound = currentFound();
            renderEvents = currentEvents();
            renderTicks = 9;
        }
    }

    private void scanPending() {
        int chunks = chunksPerTick.get();
        if (prioritizeChunkSpawners.get() && !priority.isEmpty()) {
            // Reserve at least half the visits for terrain. A one-visit budget alternates lanes.
            int quickBudget = chunks == 1 ? (priorityTurn ? 1 : 0) : chunks / 2;
            priorityTurn = !priorityTurn;
            ChunkPos playerChunk = ChunkPos.containing(mc.player.blockPosition());
            while (quickBudget-- > 0 && !priority.isEmpty()) {
                ChunkPos pos = priority.remove(playerChunk) ? playerChunk : priority.removeFirst();
                LevelChunk chunk = loadedChunk(pos);
                if (chunk != null) {
                    long start = startSample();
                    if (timing != null) timing.service(pos, start);
                    scanBlockEntities(pos, chunk);
                    if (timing != null) timing.work(pos, System.nanoTime() - start);
                    publishedBlockEntities.add(pos);
                }
                chunks--;
            }
        }

        int terrainBudget = TERRAIN_WORK_PER_TICK;
        while (chunks-- > 0 && terrainBudget > 0 && !pending.isEmpty()) {
            ChunkPos pos = pending.getFirst();
            long start = startSample();
            LevelChunk chunk = loadedChunk(pos);
            if (chunk != null) {
                if (chunk != scanChunk) {
                    if (timing != null) timing.service(pos, start);
                    scanChunk = chunk;
                    priority.remove(pos);
                    if (!publishedBlockEntities.remove(pos)) scanBlockEntities(pos, chunk);
                    // Dense chunks that exceed the block entity visit cap also use the bounded walker.
                    boolean includeStateOnly = terrain.get();
                    terrainScan = includeStateOnly || chunk.getBlockEntities().size() > BLOCK_ENTITIES_PER_VISIT
                        ? new SpawnerTerrainScan(pos, chunk.getMinSectionY(), spawner -> {
                            if (includeStateOnly || matchesEntity(chunk.getBlockEntities().get(spawner.pos()), spawner.trial())) {
                                recordSpawner(pos, spawner);
                            }
                        }) : null;
                }
                if (terrainScan != null) {
                    var sections = chunk.getSections();
                    terrainBudget -= terrainScan.advance(sections, terrainBudget);
                    if (!terrainScan.done(sections.length)) {
                        if (timing != null) timing.work(pos, System.nanoTime() - start);
                        break;
                    }
                }
                if (timing != null) {
                    long end = System.nanoTime();
                    timing.work(pos, end - start);
                    timing.finish(pos, end);
                }
            }
            pending.removeFirst();
            priority.remove(pos);
            publishedBlockEntities.remove(pos);
            finishChunk();
        }
    }

    private void scanBlockEntities(ChunkPos pos, LevelChunk chunk) {
        int left = BLOCK_ENTITIES_PER_VISIT;
        for (var entity : chunk.getBlockEntities().values()) {
            if (left-- == 0) break;
            if (!(entity instanceof SpawnerBlockEntity || entity instanceof TrialSpawnerBlockEntity)) continue;
            Found spawner = classify(entity, chunk.getBlockState(entity.getBlockPos()));
            if (spawner != null) recordSpawner(pos, spawner);
        }
    }

    private LevelChunk loadedChunk(ChunkPos pos) {
        return level.getChunkSource().getChunk(pos.x(), pos.z(), ChunkStatus.FULL, false);
    }

    private void finishChunk() {
        scanChunk = null;
        terrainScan = null;
    }

    private void clearIndex() {
        found.clear();
        pending.clear();
        priority.clear();
        publishedBlockEntities.clear();
        finishChunk();
        indexLimited = false;
        foundCount = renderTicks = 0;
        renderFound = List.of();
    }

    private void forgetChunk(ChunkPos pos) {
        if (scanChunk != null && scanChunk.getPos().equals(pos)) finishChunk();
        pending.remove(pos);
        priority.remove(pos);
        publishedBlockEntities.remove(pos);
        var previous = found.remove(pos);
        if (previous != null) {
            foundCount -= previous.size();
            renderTicks = 0;
        }
    }

    private void beginScan() {
        clearIndex();
        seedNeeded = false;
        queueLoadedChunks();
    }

    private void queueLoadedChunks() {
        List<ChunkPos> chunks = new ArrayList<>();
        for (var chunk : Utils.chunks()) if (chunk instanceof LevelChunk loaded) chunks.add(loaded.getPos());
        double x = mc.player.getX(), z = mc.player.getZ();
        Comparator<ChunkPos> byDistance = Comparator.comparingDouble(pos -> {
            double dx = pos.getMiddleBlockX() - x, dz = pos.getMiddleBlockZ() - z;
            return dx * dx + dz * dz;
        });
        if (markerOrder.get() == MarkerOrder.Farthest) byDistance = byDistance.reversed();
        chunks.sort(byDistance.thenComparingInt(ChunkPos::x).thenComparingInt(ChunkPos::z));
        pending.addAll(chunks);
    }

    private void recordSpawner(ChunkPos chunk, Found spawner) {
        var entries = found.get(chunk);
        Found previous = entries == null ? null : entries.get(spawner.pos());
        if (spawner.equals(previous)) return;
        if (previous == null && foundCount == MAX_FOUND) {
            indexLimited = true;
            return;
        }
        if (entries == null) entries = found.computeIfAbsent(chunk, _ -> new HashMap<>());
        entries.put(spawner.pos(), spawner);
        if (previous == null) foundCount++;
        renderTicks = 0;
    }

    private static boolean matchesEntity(BlockEntity entity, boolean trial) {
        return entity != null && !entity.isRemoved()
            && (trial ? entity instanceof TrialSpawnerBlockEntity : entity instanceof SpawnerBlockEntity);
    }

    static Found classify(BlockEntity entity, BlockState state) {
        if (state == null) return null;
        boolean trial = state.is(Blocks.TRIAL_SPAWNER);
        return SpawnerTerrainScan.matches(state, trial) && matchesEntity(entity, trial)
            ? new Found(entity.getBlockPos(), trial) : null;
    }

    private boolean withinDistance(BlockPos pos) {
        if (mc.player == null) return false;
        return distance.get() == 0 || ActivityRegions.distanceSquared(pos, mc.player.getX(), mc.player.getY(), mc.player.getZ())
            <= (double) distance.get() * distance.get();
    }

    private Live currentSpawner(Found spawner) {
        if (level == null || level != mc.level || mc.player == null || !withinDistance(spawner.pos())
            || (spawner.trial() ? !trial.get() : !normal.get())) return null;
        BlockPos pos = spawner.pos();
        LevelChunk chunk = level.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, false);
        if (chunk == null) return null;
        BlockState state = chunk.getBlockState(pos);
        if (!SpawnerTerrainScan.matches(state, spawner.trial())) return null;
        boolean hasEntity = matchesEntity(chunk.getBlockEntities().get(pos), spawner.trial());
        return hasEntity || terrain.get() ? new Live(state, hasEntity) : null;
    }

    private List<Found> currentFound() {
        if (mc.player == null || level == null || level != mc.level) return List.of();
        List<Found> results = new ArrayList<>();
        for (var chunk : found.values()) {
            for (Found spawner : chunk.values()) if (currentSpawner(spawner) != null) results.add(spawner);
        }
        double x = mc.player.getX(), y = mc.player.getY(), z = mc.player.getZ();
        Comparator<Found> byDistance = Comparator.comparingDouble(item -> ActivityRegions.distanceSquared(item.pos(), x, y, z));
        if (markerOrder.get() == MarkerOrder.Farthest) byDistance = byDistance.reversed();
        results.sort(byDistance.thenComparingLong(item -> item.pos().asLong()));
        return results;
    }

    private List<SpawnerSignals.Report> currentEvents() {
        if (!events.get() || level == null || level != mc.level || mc.player == null) return List.of();
        signals.expire(now(), eventSeconds.get() * 1000L);
        return signals.newestFirst().stream().filter(report -> withinDistance(report.pos())).toList();
    }

    private String spawnerLabel(Found spawner) {
        Live live = currentSpawner(spawner);
        if (live == null) return null;
        String label = spawner.trial() ? TrialChamberInfo.label(live.state(), true) : "Spawner";
        return live.hasBlockEntity() ? label : label + " · block state";
    }

    private boolean currentEvent(SpawnerSignals.Report report, long time) {
        long elapsed = time - report.time();
        return events.get() && elapsed >= 0 && elapsed < eventSeconds.get() * 1000L
            && (report.kind() != SpawnerSignals.Kind.CHUNK_NORMAL && report.kind() != SpawnerSignals.Kind.DATA_NORMAL || normal.get())
            && (report.kind() != SpawnerSignals.Kind.CHUNK_TRIAL && report.kind() != SpawnerSignals.Kind.DATA_TRIAL || trial.get())
            && signals.contains(report) && withinDistance(report.pos());
    }

    private static String eventDetail(SpawnerSignals.Report report) {
        return switch (report.kind()) {
            case TRIAL_DETECTION_EFFECT, OMINOUS_DETECTION_EFFECT -> " · detection data " + report.data();
            default -> "";
        };
    }

    @EventHandler private void onRender3D(Render3DEvent event) {
        if (level == null || level != mc.level || mc.player == null) return;
        long start = startSample();
        if (timing != null) timing.frame(start);
        if (markers.get()) {
            int count = 0;
            for (Found item : renderFound) {
                if (currentSpawner(item) == null) continue;
                event.renderer.box(item.pos(), spawnerColor.get(), spawnerColor.get(), ShapeMode.Lines, 0);
                if (timing != null) timing.outline(item.pos(), System.nanoTime());
                if (++count >= markerLimit.get()) break;
            }
        }
        if (eventMarkers.get() && events.get()) {
            int count = 0;
            long time = now();
            for (var report : renderEvents) {
                if (!currentEvent(report, time)) continue;
                BlockPos pos = report.pos();
                double x = pos.getX() + 0.5, y = pos.getY() + 0.5, z = pos.getZ() + 0.5;
                event.renderer.line(x - 0.4, y, z, x + 0.4, y, z, eventColor.get());
                event.renderer.line(x, y, z - 0.4, x, y, z + 0.4, eventColor.get());
                if (++count >= markerLimit.get()) break;
            }
        }
        sample(SpawnerTiming.Part.Outline, start);
    }

    @EventHandler private void onRender2D(Render2DEvent event) {
        if (!labels.get() || level == null || level != mc.level || mc.player == null) return;
        labelLayout.clear();
        WorldMarkerHudSpace.reserve(labelLayout, event.graphics);
        if (markers.get()) {
            int count = 0;
            for (Found item : renderFound) {
                String label = spawnerLabel(item);
                if (label == null) continue;
                BlockPos pos = item.pos();
                labelPosition.set(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5);
                WorldMarkerLabel.drawCondensed(event.graphics, labelPosition, label, spawnerColor.get(), labelLayout);
                if (++count >= markerLimit.get()) break;
            }
        }
        if (eventMarkers.get() && events.get()) {
            int count = 0;
            long time = now();
            for (var report : renderEvents) {
                if (!currentEvent(report, time)) continue;
                BlockPos pos = report.pos();
                labelPosition.set(pos.getX() + 0.5, pos.getY() + 1.4, pos.getZ() + 0.5);
                WorldMarkerLabel.drawCondensed(event.graphics, labelPosition, report.kind().label + eventDetail(report) + " · "
                    + ActivityRegions.age(time, report.time()) + " ago", eventColor.get(), labelLayout);
                if (++count >= markerLimit.get()) break;
            }
        }
    }

    private long startSample() { return timing == null ? 0 : System.nanoTime(); }

    private void sample(SpawnerTiming.Part part, long start) {
        if (timing != null) timing.record(part, System.nanoTime() - start);
    }

    boolean startTiming(ChunkPos target) {
        if (!isActive() || !syncWorld()) return false;
        timing = new SpawnerTiming(target == null ? ChunkPos.containing(mc.player.blockPosition()) : target);
        return true;
    }

    String stopTiming() {
        if (timing == null) return "";
        var completed = timing;
        timing = null;
        return completed.log(pending.size(), prioritizeChunkSpawners.get());
    }

    @Override public WWidget getWidget(GuiTheme theme) {
        var list = theme.verticalList();
        list.add(theme.label("Loaded spawners and server event positions are separate observations."));
        list.add(theme.label("Trial detection effects may include you; events do not identify a player."));
        list.add(theme.label("Detection data is the registered count in vanilla, not a current player count."));
        WTable table = list.add(theme.table()).widget();
        var controls = list.add(theme.horizontalList()).widget();
        controls.add(theme.button("Refresh list")).widget().action = () -> fillReport(theme, table);
        controls.add(theme.button("Rescan loaded chunks")).widget().action = () -> {
            if (isActive() && syncWorld()) beginScan();
            fillReport(theme, table);
        };
        controls.add(theme.button("Clear events")).widget().action = () -> {
            signals.clear();
            fillReport(theme, table);
        };
        var profiler = list.add(theme.horizontalList()).widget();
        profiler.add(theme.button("Start timing")).widget().action = () -> {
            if (startTiming(null)) info("Timing started for your current chunk. Leave and return to time a reload.");
            else warning("Enable Spawner Finder in a world first.");
        };
        profiler.add(theme.button("Stop and log timings")).widget().action = () -> {
            if (stopTiming().isEmpty()) warning("Start a timing session first.");
            else info("Spawner Finder timings written to the game log.");
        };
        fillReport(theme, table);
        return list;
    }

    private void fillReport(GuiTheme theme, WTable table) {
        table.clear();
        if (!isActive() || !syncWorld()) {
            table.add(theme.label("Enable Spawner Finder in a world."));
            return;
        }
        List<Found> visible = currentFound();
        table.add(theme.label(visible.size() + " loaded spawners" + (pending.isEmpty() ? "" : " · chunks left to scan: " + pending.size())
            + (indexLimited ? " · index full; additional spawners omitted" : "")));
        table.row();
        ClientLevel menuLevel = level;
        ClientPacketListener menuConnection = connection;
        for (int i = 0; i < Math.min(8, visible.size()); i++) {
            Found item = visible.get(i);
            table.add(theme.label(spawnerLabel(item) + " · " + item.pos().toShortString()));
            table.row();
            table.add(theme.button("Copy spawner")).widget().action = () -> copySpawner(menuLevel, menuConnection, item);
            table.row();
        }
        if (visible.size() > 8) {
            table.add(theme.label(markerOrder.get() == MarkerOrder.Farthest ? "Showing the 8 farthest loaded spawners."
                : "Showing the 8 nearest loaded spawners."));
            table.row();
        }
        List<SpawnerSignals.Report> reports = currentEvents();
        table.add(theme.label(reports.size() + " recent event positions · evicted " + signals.evicted()));
        table.row();
        long time = now();
        for (int i = 0; i < Math.min(8, reports.size()); i++) {
            var report = reports.get(i);
            table.add(theme.label(report.kind().label + eventDetail(report) + " · " + report.pos().toShortString() + " · "
                + ActivityRegions.age(time, report.time()) + " ago · received " + report.count()));
            table.row();
            table.add(theme.button("Copy event position")).widget().action = () -> copyEvent(menuLevel, menuConnection, report);
            table.row();
        }
        if (reports.size() > 8) { table.add(theme.label("Showing the 8 most recent event positions.")); table.row(); }
        table.add(theme.label("Only loaded terrain is scanned. Server events may be absent or synthetic."));
    }

    private boolean currentSession(ClientLevel menuLevel, ClientPacketListener menuConnection) {
        return isActive() && menuLevel != null && menuLevel == level && menuLevel == mc.level
            && menuConnection != null && menuConnection == connection && menuConnection == mc.getConnection() && mc.player != null;
    }

    private void copySpawner(ClientLevel menuLevel, ClientPacketListener menuConnection, Found spawner) {
        if (!currentSession(menuLevel, menuConnection) || currentSpawner(spawner) == null) {
            warning("That spawner is no longer visible; refresh the list.");
            return;
        }
        copyPosition(menuLevel, spawner.pos(), "loaded spawner");
    }

    private void copyEvent(ClientLevel menuLevel, ClientPacketListener menuConnection, SpawnerSignals.Report report) {
        if (!currentSession(menuLevel, menuConnection) || !currentEvents().contains(report) || !signals.contains(report)) {
            warning("That event changed or expired; refresh the list.");
            return;
        }
        copyPosition(menuLevel, report.pos(), "server event position");
    }

    private void copyPosition(ClientLevel menuLevel, BlockPos pos, String source) {
        mc.keyboardHandler.setClipboard("X " + pos.getX() + " Y " + pos.getY() + " Z " + pos.getZ()
            + " (" + menuLevel.dimension().identifier() + ") - " + source);
        info("Copied the %s coordinates.", source);
    }

    @Override public String getInfoString() { return foundCount + " scanned"; }
}
