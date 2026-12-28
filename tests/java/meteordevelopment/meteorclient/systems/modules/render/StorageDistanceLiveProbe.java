/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.EventPriority;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Compares loaded storage outlines with a chest outside the client's chunk view. */
public final class StorageDistanceLiveProbe {
    private static final int[] OFFSETS = {0, 2, 4, 12};
    private static final int INDICES_PER_OUTLINE = 24;
    private final AtomicBoolean placed = new AtomicBoolean();
    private final AtomicReference<Throwable> serverFailure = new AtomicReference<>();
    private final BlockPos[] positions = new BlockPos[OFFSETS.length];
    private StorageESP storage;
    private ChunkPos origin;
    private StorageBlockStates index;
    private StorageSightings sightings;
    private StorageMarkerReceipt receipt;
    private Vec3 stationaryPosition;
    private long stateSeenAt, indexedAt, drawnAt, reindexStarted;
    private final AtomicBoolean removedOnServer = new AtomicBoolean();
    private int lineIndices;
    private int phase, ticks, frames, rendered = -1, baselineFrames, readyTicks, removedFrame;

    public static void install() {
        var probe = new StorageDistanceLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(Render3DEvent.class, EventPriority.LOWEST, probe::frame));
    }

    private void tick() {
        if (phase == 9) return;
        if (++ticks > 6000) throw new AssertionError("Storage distance fixture timed out in phase " + phase + ", outlines=" + rendered);
        if (serverFailure.get() != null) throw new AssertionError("Server fixture failed", serverFailure.get());
        var client = MeteorClient.mc;
        if (phase == 0) {
            if (client.gui.screen() == null || client.gui.overlay() != null) return;
            phase++;
            client.options.renderDistance().set(5);
            var settings = new LevelSettings("Storage distance regression", GameType.CREATIVE,
                LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
            client.createWorldOpenFlows().createFreshLevel("storage-distance-" + System.nanoTime(), settings,
                WorldOptions.testWorldWithRandomSeed(), WorldPresets::createTestWorldDimensions, client.gui.screen());
            return;
        }

        var server = client.getSingleplayerServer();
        if (client.player == null || client.level == null || server == null || client.gui.screen() != null) return;
        if (phase == 1) {
            check(!server.isPublished(), "fixture must use a private local world");
            List.copyOf(Modules.get().getActive()).forEach(Module::disable);
            storage = Modules.get().get(StorageESP.class);
            index = field("blockStates", StorageBlockStates.class);
            sightings = field("sightings", StorageSightings.class);
            receipt = field("receipt", StorageMarkerReceipt.class);
            origin = ChunkPos.containing(client.player.blockPosition());
            int y = client.level.getMinY() + 8;
            for (int i = 0; i < OFFSETS.length; i++) {
                var chunk = new ChunkPos(origin.x() + OFFSETS[i], origin.z());
                positions[i] = new BlockPos(chunk.getMinBlockX() + 2, y, chunk.getMinBlockZ() + 2);
            }
            setting("mode", "Box");
            setting("shape-mode", "Lines");
            setting("fade-distance", "0");
            setting("highlight-range", "0");
            for (String name : List.of("tracers", "individual-beams", "group-beams", "packet-report-markers",
                "last-seen-storage", "received-item-finder", "hide-opened", "storage-vehicles", "shulker-items",
                "storage-displays", "shelves", "storage-groups", "deep-storage-only")) setting(name, "false");
            setting("storage-blocks", "minecraft:chest");
            setting("block-state-fallback", "true");
            setting("live-storage-labels", "true");
            storage.enable();
            phase++;
        } else if (phase == 2) {
            if (rendered != 0) {
                baselineFrames = 0;
                return;
            }
            if (++baselineFrames < 5) return;
            stationaryPosition = client.player.position();
            server.execute(() -> {
                try {
                    server.getPlayerList().setViewDistance(5);
                    for (BlockPos pos : positions) server.overworld().setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
                    for (BlockPos pos : positions) check(server.overworld().getBlockState(pos).is(Blocks.CHEST), "server chest placement");
                    placed.set(true);
                } catch (Throwable failure) {
                    serverFailure.set(failure);
                }
            });
            phase++;
        } else if (phase == 3) {
            if (!placed.get() || !receivedNear() || loaded(positions[3]) != null || rendered != 3) {
                readyTicks = 0;
                return;
            }
            if (++readyTicks < 40) return;
            check(stateSeenAt != 0 && indexedAt != 0 && drawnAt != 0, "sample the edge chest before moving");
            check(client.player.position().distanceToSqr(stationaryPosition) < 0.01, "player moved during arrival measurement");
            MeteorClient.LOG.info("STORAGE_EDGE_TIMING: offset=4 stateToIndexUs={} stateToOutlineUs={}",
                (indexedAt - stateSeenAt) / 1000, (drawnAt - stateSeenAt) / 1000);
            var chunk = loaded(positions[2]);
            check(chunk != null && chunk.getBlockEntities().containsKey(positions[2]), "loaded distant chest needs a block entity first");
            checkFallbackCount(0);
            receipt.select(positions[2]);
            setting("deep-storage-only", "true");
            setting("max-storage-y", Integer.toString(positions[2].getY() - 1));
            checkReceipt("Storage above height limit");
            setting("deep-storage-only", "false");
            setting("highlight-range", "1");
            checkReceipt("Storage outside highlight range");
            setting("highlight-range", "0");
            setting("block-state-fallback", "false");
            chunk.removeBlockEntity(positions[2]);
            removedFrame = frames;
            phase++;
        } else if (phase == 4) {
            if (frames <= removedFrame) return;
            check(receivedNear() && !loaded(positions[2]).getBlockEntities().containsKey(positions[2]), "chest state must survive removal");
            check(rendered == 2, "chest without a block entity should be hidden with fallback off");
            checkFallbackCount(0);
            checkReceipt("Block state scan is off");
            setting("block-state-fallback", "true");
            reindexStarted = System.nanoTime();
            indexedAt = 0;
            drawnAt = 0;
            removedFrame = frames;
            phase++;
        } else if (phase == 5) {
            var chunk = loaded(positions[2]);
            if (frames <= removedFrame || chunk == null || chunk.getBlockEntities().containsKey(positions[2]) || rendered != 3) return;
            check(receivedNear() && loaded(positions[3]) == null, "original coverage must still hold");
            checkFallbackCount(1);
            checkReceipt("Storage confirmed");
            check(indexedAt >= reindexStarted && drawnAt >= indexedAt, "record fallback index and outline frames");
            MeteorClient.LOG.info("STORAGE_EDGE_FALLBACK_TIMING: rescanToIndexUs={} indexToOutlineUs={}",
                (indexedAt - reindexStarted) / 1000, (drawnAt - indexedAt) / 1000);
            MeteorClient.LOG.info("STORAGE_FALLBACK_PASS: removing one client block entity hid its outline with fallback off; fallback restored it using the loaded block state and the report counted one recovered outline.");
            MeteorClient.LOG.info("STORAGE_DISTANCE_ORIGIN: received chest chunks at offsets 0, 2 and 4; three outlines including one without a block entity. Server has a fourth chest at offset 12, which is not loaded by the client.");
            var target = new ChunkPos(origin.x() + OFFSETS[3], origin.z());
            setting("last-seen-storage", "true");
            client.getConnection().sendCommand("tp @s " + (target.getMinBlockX() + 8) + " "
                + client.player.blockPosition().getY() + " " + (target.getMinBlockZ() + 8));
            phase++;
        } else if (phase == 6) {
            var target = new ChunkPos(origin.x() + OFFSETS[3], origin.z());
            if (!ChunkPos.containing(client.player.blockPosition()).equals(target)) return;
            if (loaded(positions[0]) != null || loaded(positions[1]) != null || loaded(positions[2]) != null) return;
            var chunk = loaded(positions[3]);
            if (chunk == null || !chunk.getBlockState(positions[3]).is(Blocks.CHEST) || rendered != 1) return;
            checkFallbackCount(0);
            if (sightings.get(positions[0]) == null || lineIndices <= INDICES_PER_OUTLINE) return;
            MeteorClient.LOG.info("STORAGE_DISTANCE_PASS: after moving to offset 12, the formerly unloaded chest arrived and Storage ESP drew one outline.");
            server.execute(() -> {
                try {
                    server.overworld().setBlockAndUpdate(positions[0], Blocks.AIR.defaultBlockState());
                    check(server.overworld().getBlockState(positions[0]).isAir(), "remove origin chest");
                    removedOnServer.set(true);
                } catch (Throwable failure) {
                    serverFailure.set(failure);
                }
            });
            phase++;
        } else if (phase == 7) {
            if (!removedOnServer.get()) return;
            check(loaded(positions[0]) == null && sightings.get(positions[0]) != null, "unloaded chest should remain a sighting until refreshed");
            client.getConnection().sendCommand("tp @s " + stationaryPosition.x + " " + stationaryPosition.y + " " + stationaryPosition.z);
            phase++;
        } else if (phase == 8) {
            var chunk = loaded(positions[0]);
            if (chunk == null || !chunk.getBlockState(positions[0]).isAir() || rendered != 2) return;
            check(sightings.get(positions[0]) == null, "removed chest should not survive chunk refresh in Last Seen");
            phase++;
            MeteorClient.LOG.info("STORAGE_EDGE_PASS: height, range and fallback receipts passed; Last Seen was drawn after leaving and cleared for the removed chest on return.");
            storage.disable();
            client.stop();
        }
    }

    private void frame(Render3DEvent event) {
        if (storage == null || !storage.isActive() || phase < 2 || phase >= 9) return;
        rendered = Integer.parseInt(storage.getInfoString());
        int indices = event.renderer.lines.getIndicesCount();
        lineIndices = indices;
        // Last Seen uses corner marks, so its geometry need not be a multiple of a complete outline.
        check((phase >= 6 || indices % INDICES_PER_OUTLINE == 0) && indices >= rendered * INDICES_PER_OUTLINE,
            "storage markers must produce complete outlines");
        frames++;
        if (phase == 3 || phase == 5) {
            var chunk = loaded(positions[2]);
            if (chunk == null || !chunk.getBlockState(positions[2]).is(Blocks.CHEST)) return;
            long now = System.nanoTime();
            if (stateSeenAt == 0) stateSeenAt = now;
            if (indexedAt == 0 && index.positions(chunk).contains(positions[2])) indexedAt = now;
            if (rendered == 3 && drawnAt == 0) drawnAt = now;
        }
    }

    private boolean receivedNear() {
        for (int i = 0; i < 3; i++) {
            var chunk = loaded(positions[i]);
            if (chunk == null || !chunk.getBlockState(positions[i]).is(Blocks.CHEST)) return false;
        }
        return true;
    }

    private void checkFallbackCount(int expected) {
        var report = new StringBuilder();
        storage.appendTroubleshootingReport(report);
        check(report.toString().contains("Last render from block states without block entities: " + expected + "\n"),
            "report should show " + expected + " fallback outlines");
    }

    private void checkReceipt(String expected) {
        try {
            var update = StorageESP.class.getDeclaredMethod("updateReceipt");
            update.setAccessible(true);
            update.invoke(storage);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
        var report = new StringBuilder();
        storage.appendTroubleshootingReport(report);
        check(report.toString().contains("Pinned marker: " + expected + "\n"), "expected pinned marker: " + expected);
    }

    private <T> T field(String name, Class<T> type) {
        try {
            var field = StorageESP.class.getDeclaredField(name);
            field.setAccessible(true);
            return type.cast(field.get(storage));
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static LevelChunk loaded(BlockPos pos) {
        return MeteorClient.mc.level.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, false);
    }

    private void setting(String name, String value) {
        check(storage.settings.get(name).parse(value), "could not set " + name);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
