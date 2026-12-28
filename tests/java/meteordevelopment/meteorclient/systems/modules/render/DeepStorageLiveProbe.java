/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.ChunkDataEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.mixin.ClientChunkCacheAccessor;
import meteordevelopment.meteorclient.mixin.ClientChunkMapAccessor;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.world.SpawnerFinder;
import meteordevelopment.orbit.EventPriority;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Verifies rendered storage and spawner outlines in a disposable integrated world. */
public final class DeepStorageLiveProbe {
    private static final int INDICES_PER_OUTLINE = 24;
    private static final int RELOAD_RUNS = 22;
    private record Stamp(long nanos, String thread) {
        static Stamp now() { return new Stamp(System.nanoTime(), Thread.currentThread().getName()); }
        @Override public String toString() { return nanos + "@" + thread; }
    }

    private record PacketStamp(int x, int z, Stamp stamp) {}
    private record ChunkStamp(LevelChunk chunk, Stamp stamp) {}
    private record CacheSample(Stamp stamp, LevelChunk slot, boolean targetPresent) {}
    private record ReloadTrace(Connection connection, ChunkPos target,
                               AtomicReference<PacketStamp> firstPacket, AtomicInteger matchedPackets) {}
    private int phase, ticks, idleTicks;
    private StorageESP storage;
    private SpawnerFinder spawners;
    private java.util.Set<?> spawnerQueue;
    private ChunkPos targetChunk, awayChunk;
    private int ringWidth, awayBlocks;
    private BlockPos normalSpawner, trialSpawner, returnPos;
    private List<BlockPos> deep, other;

    private int renderedChests, renderedSpawners;
    private int observedAtTick, unloadedAtTick = -1;
    private long observedAtNanos;
    private boolean chestTiming, spawnerTiming, outlinesCleared, timingActive;
    private int reloadRun;
    private volatile ReloadTrace trace;
    private LevelChunk beforeUnload;
    private CacheSample firstOutOfView, awayBeforeReturn;
    private ChunkStamp firstChunkEvent, normalStateSeen, trialStateSeen;
    private int matchedChunkEvents;

    public static void install() {
        var probe = new DeepStorageLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(Render3DEvent.class, EventPriority.LOWEST, probe::observeFrame));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(PacketEvent.Receive.class, probe::observePacket));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(ChunkDataEvent.class, probe::observeChunkEvent));
    }

    private void tick() {
        if (phase == 9) return;
        if (++ticks > 12000) throw new AssertionError("Fixture timed out in phase " + phase + " with " + renderedChests
            + " chest outlines and " + renderedSpawners + " spawner outlines: " + report());
        var client = MeteorClient.mc;
        if (phase == 0) {
            if (client.gui.screen() == null || client.gui.overlay() != null) return;
            phase++;
            client.options.renderDistance().set(5);
            var settings = new LevelSettings("Deep storage regression", GameType.CREATIVE,
                LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
            client.createWorldOpenFlows().createFreshLevel("deep-storage-" + System.nanoTime(), settings,
                WorldOptions.testWorldWithRandomSeed(), WorldPresets::createTestWorldDimensions, client.gui.screen());
            return;
        }

        var server = client.getSingleplayerServer();
        if (client.player == null || client.level == null || server == null || client.gui.screen() != null) return;
        if (phase == 1) {
            check(!server.isPublished(), "fixture must not use a shared world");
            var modules = Modules.get();
            List.copyOf(modules.getActive()).forEach(Module::disable);
            storage = modules.get(StorageESP.class);
            spawners = modules.get(SpawnerFinder.class);
            spawnerQueue = spawnerQueue(spawners);
            returnPos = client.player.blockPosition();
            targetChunk = ChunkPos.containing(returnPos);
            int y = client.level.getMinY() + 8;
            var anchor = new BlockPos(targetChunk.getMinBlockX() + 2, y, targetChunk.getMinBlockZ() + 2);
            deep = List.of(anchor, anchor.offset(2, 0, 0), anchor.offset(4, 0, 0));
            other = List.of(anchor.above(), anchor.atY(80), anchor.offset(2, 80 - y, 0), anchor.offset(4, 80 - y, 0));
            normalSpawner = anchor.offset(1, 0, 4);
            trialSpawner = anchor.offset(4, 0, 4);
            setting("mode", "Box");
            setting("shape-mode", "Lines");
            setting("fade-distance", "0");
            setting("highlight-range", "0");
            for (String name : List.of("tracers", "individual-beams", "group-beams", "packet-report-markers",
                "last-seen-storage", "received-item-finder", "hide-opened")) setting(name, "false");
            check(spawners.settings.get("server-events", Boolean.class).set(false), "only confirmed spawner blocks");
            check(spawners.settings.get("scan-loaded-block-states", Boolean.class).set(true), "use the terrain scanner");
            check(spawners.settings.get("spawner-markers", Boolean.class).set(true), "draw spawner outlines");
            setting("storage-blocks", "minecraft:chest");
            setting("storage-vehicles", "false");
            setting("shulker-items", "false");
            setting("storage-displays", "false");
            setting("shelves", "false");
            setting("storage-groups", "true");
            setting("block-state-fallback", "true");
            setting("deep-storage-only", "false");
            setting("max-storage-y", Integer.toString(y));
            storage.enable();
            spawners.enable();
            server.execute(() -> {
                server.getPlayerList().setViewDistance(5);
                var level = server.overworld();
                for (BlockPos pos : deep) level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
                for (BlockPos pos : other) level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
                level.setBlockAndUpdate(normalSpawner, Blocks.SPAWNER.defaultBlockState());
                level.setBlockAndUpdate(trialSpawner, Blocks.TRIAL_SPAWNER.defaultBlockState());
            });
            phase++;
        } else if (phase == 2) {
            if (!shows(7, 2) || !chestTiming || !spawnerTiming) return;
            // Remove the client's block entity at one deep position; the received chest block stays.
            var pos = deep.getFirst();
            var chunk = client.level.getChunkAt(pos);
            if (chunk.getBlockEntities().get(pos) == null) return;
            chunk.removeBlockEntity(pos);
            setting("deep-storage-only", "true");
            phase++;
        } else if (phase == 3) {
            if (!shows(3, 1)) return;
            var pos = deep.getFirst();
            check(!client.level.getChunkAt(pos).getBlockEntities().containsKey(pos), "one rendered chest must come from the block state index");
            setting("deep-storage-only", "false");
            phase++;
        } else if (phase == 4) {
            if (!shows(7, 2)) return;
            if (!timingActive) {
                check(Boolean.TRUE.equals(timingAction("startTiming")), "start marker timing");
                timingActive = true;
            }
            idleTicks = spawnerQueue.isEmpty() ? idleTicks + 1 : 0;
            if (idleTicks < 50) return;
            MeteorClient.LOG.info("SPAWNER_IDLE_PASS: no chunk scans queued for 50 consecutive client ticks.");
            server.execute(() -> server.overworld().setBlockAndUpdate(normalSpawner, Blocks.STONE.defaultBlockState()));
            phase++;
        } else if (phase == 5) {
            if (!client.level.getBlockState(normalSpawner).is(Blocks.STONE) || renderedSpawners != 1) return;
            server.execute(() -> server.overworld().setBlockAndUpdate(normalSpawner, Blocks.SPAWNER.defaultBlockState()));
            phase++;
        } else if (phase == 6) {
            if (renderedChests != 7 || renderedSpawners != 2) return;
            MeteorClient.LOG.info("SPAWNER_UPDATE_PASS: an outline cleared on replacement with stone and returned when the spawner was restored.");
            check(spawners.settings.get("prioritize-chunk-spawners", Boolean.class).set(priorityReload()), "select reload scheduling mode");
            check(spawners.settings.get("chunks-per-tick", Integer.class).set(2), "exercise both modes under the same small budget");
            beforeUnload = client.level.getChunkSource().getChunk(targetChunk.x(), targetChunk.z(), ChunkStatus.FULL, false);
            check(beforeUnload != null, "the original chunk must be loaded before we leave");
            var before = cacheSample(client.level.getChunkSource());
            check(before.targetPresent() && before.slot() == beforeUnload, "the target should occupy its cache slot before we leave");
            firstOutOfView = awayBeforeReturn = null;
            // Deliberately choose an away chunk that uses the same ring slot.
            ringWidth = cacheWidth(cacheStorage(client.level.getChunkSource()));
            int stride = SectionPos.sectionToBlockCoord(ringWidth);
            awayBlocks = Math.ceilDiv(1024, stride) * stride;
            awayChunk = new ChunkPos(targetChunk.x() + SectionPos.blockToSectionCoord(awayBlocks), targetChunk.z());
            client.getConnection().sendCommand("tp @s " + (returnPos.getX() + awayBlocks) + " " + returnPos.getY() + " " + returnPos.getZ());
            phase++;
        } else if (phase == 7) {
            if (!outlinesCleared || !report().contains("Group results: 0 |")) return;
            var source = client.level.getChunkSource();
            check(cacheWidth(cacheStorage(source)) == ringWidth, "cache width changed during the eviction run");
            var away = cacheSample(source);
            if (away.targetPresent() || away.slot() == null || !awayChunk.equals(away.slot().getPos())) return;
            awayBeforeReturn = away;
            MeteorClient.LOG.info("DEEP_STORAGE_GROUPS: empty {} client ticks after the first out-of-view frame, by the away checkpoint.",
                ticks - unloadedAtTick);
            observedAtNanos = 0;
            chestTiming = spawnerTiming = false;
            idleTicks = 0;
            firstChunkEvent = normalStateSeen = trialStateSeen = null;
            matchedChunkEvents = 0;
            trace = new ReloadTrace(client.getConnection().getConnection(), targetChunk, new AtomicReference<>(), new AtomicInteger());
            client.getConnection().sendCommand("tp @s " + (returnPos.getX() + 32) + " " + returnPos.getY() + " " + returnPos.getZ());
            phase++;
        } else if (chestTiming && spawnerTiming && renderedChests == 7 && renderedSpawners == 2) {
            idleTicks = spawnerQueue.isEmpty() ? idleTicks + 1 : 0;
            if (idleTicks < (reloadRun < 2 ? 50 : 3)) return;
            var timings = (String) timingAction("stopTiming");
            check(!timings.contains("target chunk loads=0") && timings.contains("(target)") && timings.contains("chunk to first outline=")
                && !timings.contains("not observed") && timings.contains("FrameInterval:") && timings.contains("pending=0"),
                "reload and frame timings must be recorded and queue must drain in both modes");
            var received = trace.firstPacket().get();
            check(received != null && firstChunkEvent != null && normalStateSeen != null && trialStateSeen != null,
                "network receipt, chunk event and both independently observed states must be timed");
            MeteorClient.LOG.info("SPAWNER_COMPARISON: run={} priority={} warmup={} packetReceived={} {}",
                reloadRun + 1, priorityReload(), reloadRun < 2, received.stamp(), timings.lines().reduce((first, last) -> last).orElseThrow());
            MeteorClient.LOG.info("SPAWNER_STATES: run={} {} blockStateSeen={} | {} blockStateSeen={}",
                reloadRun + 1, normalSpawner.toShortString(), normalStateSeen.stamp(), trialSpawner.toShortString(), trialStateSeen.stamp());
            check(firstOutOfView != null && awayBeforeReturn != null && !awayBeforeReturn.targetPresent(),
                "the target must have left storage before return");
            check(firstChunkEvent.chunk() != beforeUnload && normalStateSeen.chunk() == firstChunkEvent.chunk()
                && trialStateSeen.chunk() == firstChunkEvent.chunk(), "both observed states must be from the newly installed chunk");
            check(normalStateSeen.stamp().nanos() >= received.stamp().nanos()
                && trialStateSeen.stamp().nanos() >= received.stamp().nanos(), "fresh state samples must follow the matched packet");
            MeteorClient.LOG.info("SPAWNER_CAPTURE: run={} packetChunk=({}, {}) packetReceived={} matchedPackets={} "
                    + "firstChunkEvent={} matchedChunkEvents={} beforeUnload={} eventChunk={} eventNew={} "
                    + "outOfView={} outOfViewTargetPresent={} outOfViewSlot={} awayBeforeReturn={} awayTargetPresent={} awaySlot={} "
                    + "cacheWidthChunks={} awayOffsetBlocks={} awayChunk=({}, {}) normal={} trial={}",
                reloadRun + 1, received.x(), received.z(), received.stamp(), trace.matchedPackets().get(),
                firstChunkEvent.stamp(), matchedChunkEvents, chunkId(beforeUnload), chunkId(firstChunkEvent.chunk()),
                firstChunkEvent.chunk() != beforeUnload, firstOutOfView.stamp(), firstOutOfView.targetPresent(), slotId(firstOutOfView.slot()),
                awayBeforeReturn.stamp(), awayBeforeReturn.targetPresent(), slotId(awayBeforeReturn.slot()),
                ringWidth, awayBlocks, awayChunk.x(), awayChunk.z(), stateCapture(normalStateSeen), stateCapture(trialStateSeen));
            trace = null;
            if (++reloadRun < RELOAD_RUNS) {
                timingActive = outlinesCleared = false;
                idleTicks = 0;
                phase = 6;
                check(Boolean.TRUE.equals(timingAction("startTiming")), "start next reload timing");
                timingActive = true;
                return;
            }
            phase++;
            storage.disable();
            spawners.disable();
            MeteorClient.LOG.info("DEEP_STORAGE_LIVE_PASS: 7 chest outlines/2 groups, 3 deep chest outlines/1 group, 0 when unloaded, and all seven chests after reloading; both spawners returned.");
            client.stop();
        }
    }

    private void observeFrame(Render3DEvent event) {
        if (phase < 2 || phase >= 9) return;
        var level = MeteorClient.mc.level;
        if (level == null) return;
        var chunk = level.getChunkSource().getChunk(targetChunk.x(), targetChunk.z(), ChunkStatus.FULL, false);
        renderedChests = Integer.parseInt(storage.getInfoString());
        int indices = event.renderer.lines.getIndicesCount();
        check(indices % INDICES_PER_OUTLINE == 0 && indices >= renderedChests * INDICES_PER_OUTLINE,
            "isolated render should contain only complete chest and spawner outlines");
        renderedSpawners = indices / INDICES_PER_OUTLINE - renderedChests;

        if (phase == 7 && chunk == null) {
            if (!outlinesCleared) {
                unloadedAtTick = ticks;
                check(renderedChests == 0 && renderedSpawners == 0, "no live outline may survive the first rendered frame out of view");
                firstOutOfView = cacheSample(level.getChunkSource());
                outlinesCleared = true;
                MeteorClient.LOG.info("DEEP_STORAGE_UNLOAD: no chest or spawner outlines on the first out-of-view frame.");
            }
        }

        if ((phase != 2 && phase != 8) || chunk == null) return;
        if (phase == 8) {
            if (normalStateSeen == null && chunk.getBlockState(normalSpawner).is(Blocks.SPAWNER)) normalStateSeen = new ChunkStamp(chunk, Stamp.now());
            if (trialStateSeen == null && chunk.getBlockState(trialSpawner).is(Blocks.TRIAL_SPAWNER)) trialStateSeen = new ChunkStamp(chunk, Stamp.now());
        }
        if (observedAtNanos == 0) {
            if (!chunk.getBlockState(normalSpawner).is(Blocks.SPAWNER)
                || !chunk.getBlockState(trialSpawner).is(Blocks.TRIAL_SPAWNER)
                || !deep.stream().allMatch(pos -> chunk.getBlockState(pos).is(Blocks.CHEST))
                || !other.stream().allMatch(pos -> chunk.getBlockState(pos).is(Blocks.CHEST))) return;
            observedAtTick = ticks;
            observedAtNanos = System.nanoTime();
        }
        if (!chestTiming && renderedChests == 7) {
            timing("all chest outlines");
            chestTiming = true;
        }
        if (!spawnerTiming && renderedSpawners == 2) {
            timing("both spawner outlines");
            if (phase == 2) check(ticks - observedAtTick <= 2, "newly received spawners must not wait for a complete sweep");
            spawnerTiming = true;
        }
    }

    private static ClientChunkMapAccessor cacheStorage(ClientChunkCache source) {
        return (ClientChunkMapAccessor) (Object) ((ClientChunkCacheAccessor) source).meteor$getStorage();
    }

    private static int cacheWidth(ClientChunkMapAccessor storage) {
        return 2 * storage.meteor$getChunkRadius() + 1;
    }

    private CacheSample cacheSample(ClientChunkCache source) {
        var storage = cacheStorage(source);
        var chunks = storage.meteor$getChunks();
        int width = cacheWidth(storage);
        check(chunks.length() == width * width, "unexpected client cache layout");
        int index = Math.floorMod(targetChunk.z(), width) * width + Math.floorMod(targetChunk.x(), width);
        LevelChunk slot = chunks.get(index);
        return new CacheSample(Stamp.now(), slot, slot != null && targetChunk.equals(slot.getPos()));
    }

    private static String slotId(LevelChunk chunk) {
        return chunk == null ? "empty" : chunk.getPos().x() + "," + chunk.getPos().z() + "#" + chunkId(chunk);
    }

    private boolean priorityReload() { return reloadRun % 2 == 1; }

    private void observePacket(PacketEvent.Receive event) {
        var current = trace;
        // Decode is Minecraft's responsibility. Observe only the fixture's ordinary chunk packet.
        if (current == null || current.connection() != event.connection
            || !(event.packet instanceof ClientboundLevelChunkWithLightPacket packet)
            || current.target().x() != packet.x() || current.target().z() != packet.z()) return;
        var stamp = Stamp.now();
        current.matchedPackets().incrementAndGet();
        current.firstPacket().compareAndSet(null, new PacketStamp(packet.x(), packet.z(), stamp));
    }

    private void observeChunkEvent(ChunkDataEvent event) {
        if (trace == null || !trace.target().equals(event.chunk().getPos())) return;
        matchedChunkEvents++;
        if (firstChunkEvent == null) firstChunkEvent = new ChunkStamp(event.chunk(), Stamp.now());
    }

    private String stateCapture(ChunkStamp state) {
        return state.stamp() + " chunk=" + chunkId(state.chunk()) + " sameAsBeforeUnload=" + (state.chunk() == beforeUnload)
            + " sameAsFirstEvent=" + (state.chunk() == firstChunkEvent.chunk());
    }

    private static String chunkId(LevelChunk chunk) {
        return Integer.toHexString(System.identityHashCode(chunk));
    }

    private void timing(String type) {
        MeteorClient.LOG.info("DEEP_STORAGE_TIMING: {} {} after {} client ticks ({} ms) from the first frame with all fixture blocks received.",
            phase == 2 ? "initial" : "reload", type, ticks - observedAtTick,
            TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - observedAtNanos));
    }

    private Object timingAction(String name) {
        try {
            boolean start = name.equals("startTiming");
            var method = start ? SpawnerFinder.class.getDeclaredMethod(name, ChunkPos.class) : SpawnerFinder.class.getDeclaredMethod(name);
            method.setAccessible(true);
            return start ? method.invoke(spawners, targetChunk) : method.invoke(spawners);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("Could not invoke Spawner Finder timing", error);
        }
    }

    private static java.util.Set<?> spawnerQueue(SpawnerFinder module) {
        try {
            var field = SpawnerFinder.class.getDeclaredField("pending");
            field.setAccessible(true);
            return (java.util.Set<?>) field.get(module);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("Could not observe spawner scan queue", error);
        }
    }

    private boolean shows(int blocks, int groups) {
        return renderedChests == blocks && renderedSpawners == 2 && report().contains("Group results: " + groups + " |");
    }

    private String report() {
        StringBuilder text = new StringBuilder();
        if (storage != null) storage.appendTroubleshootingReport(text);
        return text.toString();
    }

    private void setting(String name, String value) {
        check(storage.settings.get(name).parse(value), "could not set " + name);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
