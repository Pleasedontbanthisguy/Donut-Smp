/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Private integrated server sends standalone spawner data after masking block states. */
public final class SpawnerDataLiveProbe {
    private int phase, ticks, stable, expectedData;
    private BlockPos normal, trial;
    private volatile BlockPos far;
    private SpawnerFinder finder;
    private SpawnerSignals signals;
    private final AtomicInteger received = new AtomicInteger();
    private final AtomicInteger blockUpdates = new AtomicInteger();
    private final AtomicInteger farData = new AtomicInteger(), farUpdates = new AtomicInteger();
    private final AtomicReference<Throwable> failure = new AtomicReference<>();

    public static void install() {
        var probe = new SpawnerDataLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(PacketEvent.Receive.class, event -> {
            if (event.packet instanceof ClientboundBlockEntityDataPacket packet && probe.normal != null
                && (packet.getPos().equals(probe.normal) || packet.getPos().equals(probe.trial))) probe.received.incrementAndGet();
            if (event.packet instanceof ClientboundBlockUpdatePacket packet && probe.normal != null
                && (packet.getPos().equals(probe.normal) || packet.getPos().equals(probe.trial))) probe.blockUpdates.incrementAndGet();
            if (event.packet instanceof ClientboundBlockEntityDataPacket packet && packet.getPos().equals(probe.far)) probe.farData.incrementAndGet();
            if (event.packet instanceof ClientboundBlockUpdatePacket packet && packet.getPos().equals(probe.far)) probe.farUpdates.incrementAndGet();
        }));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, _ -> probe.tick()));
    }

    private void tick() {
        if (phase == 99) return;
        try { run(); }
        catch (Throwable error) {
            MeteorClient.LOG.error("SPAWNER_DATA_FAIL phase={} reason={}", phase, error.toString());
            phase = 99;
            MeteorClient.mc.stop();
        }
    }

    private void run() throws ReflectiveOperationException {
        if (++ticks > 1500) throw new AssertionError("fixture timed out");
        if (failure.get() != null) throw new AssertionError("server operation failed", failure.get());
        var mc = MeteorClient.mc;
        if (ticks % 200 == 0 && phase >= 3 && mc.level != null) {
            MeteorClient.LOG.info("SPAWNER_DATA_STATE phase={} received={} expected={} normal={} trial={} dataNormal={} dataTrial={}",
                phase, received.get(), expectedData, mc.level.getBlockState(normal).getBlock(), mc.level.getBlockState(trial).getBlock(),
                hasData(normal), hasData(trial));
        }
        if (phase == 0) {
            if (mc.gui.screen() == null || mc.gui.overlay() != null) return;
            var settings = new LevelSettings("Spawner data test", GameType.CREATIVE,
                LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
            mc.options.renderDistance().set(5);
            mc.createWorldOpenFlows().createFreshLevel("spawner-data-" + System.nanoTime(), settings,
                WorldOptions.testWorldWithRandomSeed(), WorldPresets::createTestWorldDimensions, mc.gui.screen());
            phase++;
            return;
        }
        var server = mc.getSingleplayerServer();
        if (mc.player == null || mc.level == null || server == null || mc.gui.screen() != null) return;
        if (phase == 1) {
            if (!mc.player.onGround()) return;
            check(!server.isPublished(), "private integrated world required");
            List.copyOf(Modules.get().getActive()).forEach(Module::disable);
            finder = Modules.get().get(SpawnerFinder.class);
            check(finder.settings.get("server-events").parse("true"), "events setting");
            check(finder.settings.get("chunk-spawner-reports").parse("false"), "chunk report setting");
            check(finder.settings.get("event-markers").parse("true"), "event markers setting");
            check(finder.settings.get("display-distance").parse("0"), "display distance setting");
            check(finder.settings.get("normal-spawners").parse("true") && finder.settings.get("trial-spawners").parse("true"),
                "spawner type settings");
            var dataSetting = finder.settings.get("spawner-data-reports");
            boolean expectMissing = Boolean.getBoolean("projectu.spawnerDataExpectMissing");
            check(expectMissing || dataSetting != null, "data setting missing");
            if (dataSetting != null) check(dataSetting.parse("true"), "data setting");
            finder.enable();
            var field = SpawnerFinder.class.getDeclaredField("signals");
            field.setAccessible(true);
            signals = (SpawnerSignals) field.get(finder);
            var chunk = ChunkPos.containing(mc.player.blockPosition());
            int y = Math.max(mc.level.getMinY() + 2, mc.player.blockPosition().getY() - 32);
            normal = new BlockPos(chunk.getMinBlockX() + 3, y, chunk.getMinBlockZ() + 3);
            trial = normal.offset(3, 0, 0);
            server.execute(() -> {
                try {
                    var world = server.overworld();
                    world.setBlockAndUpdate(normal, Blocks.SPAWNER.defaultBlockState());
                    world.setBlockAndUpdate(trial, Blocks.TRIAL_SPAWNER.defaultBlockState());
                } catch (Throwable error) { failure.set(error); }
            });
            phase = 2;
            return;
        }
        if (phase == 2 && mc.level.getBlockState(normal).is(Blocks.SPAWNER)
            && mc.level.getBlockState(trial).is(Blocks.TRIAL_SPAWNER)) {
            UUID id = mc.player.getUUID();
            server.execute(() -> {
                try {
                    var world = server.overworld();
                    var player = server.getPlayerList().getPlayer(id);
                    check(player != null, "player missing");
                    player.connection.send(new ClientboundBlockUpdatePacket(normal, Blocks.STONE.defaultBlockState()));
                    player.connection.send(new ClientboundBlockUpdatePacket(trial, Blocks.STONE.defaultBlockState()));
                    player.connection.send(ClientboundBlockEntityDataPacket.create(world.getBlockEntity(normal)));
                    player.connection.send(ClientboundBlockEntityDataPacket.create(world.getBlockEntity(trial)));
                } catch (Throwable error) { failure.set(error); }
            });
            phase = 3;
            return;
        }
        if (phase == 3 && received.get() >= 2 && mc.level.getBlockState(normal).is(Blocks.STONE)
            && mc.level.getBlockState(trial).is(Blocks.STONE)) {
            if (++stable < 10) return;
            boolean expectMissing = Boolean.getBoolean("projectu.spawnerDataExpectMissing");
            check(hasData(normal) != expectMissing && hasData(trial) != expectMissing, "unexpected spawner data reports");
            if (!expectMissing && (!renderable(normal) || !renderable(trial))) return;
            if (expectMissing) {
                MeteorClient.LOG.info("SPAWNER_DATA_REPRO: normal and trial data packets received but no reports");
                phase = 99;
                mc.stop();
                return;
            }
            UUID id = mc.player.getUUID();
            blockUpdates.set(0);
            stable = 0;
            server.execute(() -> {
                try {
                    var player = server.getPlayerList().getPlayer(id);
                    check(player != null, "player missing");
                    player.connection.send(new ClientboundBlockUpdatePacket(normal, Blocks.STONE.defaultBlockState()));
                    player.connection.send(new ClientboundBlockUpdatePacket(trial, Blocks.STONE.defaultBlockState()));
                } catch (Throwable error) { failure.set(error); }
            });
            phase = 4;
            return;
        }
        if (phase == 4 && blockUpdates.get() >= 2 && ++stable >= 10) {
            check(!hasData(normal) && !hasData(trial), "same-state block updates did not clear data reports");
            expectedData = received.get() + 2;
            sendData();
            phase = 5;
            return;
        }
        if (phase == 5 && received.get() >= expectedData && hasData(normal) && hasData(trial)) {
            check(finder.settings.get("spawner-data-reports").parse("false"), "disable data setting");
            check(!hasData(normal) && !hasData(trial), "disabling did not clear existing data reports");
            check(!renderable(normal) && !renderable(trial), "disabled data reports remain renderable");
            expectedData = received.get() + 2;
            sendData();
            stable = 0;
            phase = 6;
            return;
        }
        if (phase == 6 && received.get() >= expectedData && ++stable >= 10) {
            check(!hasData(normal) && !hasData(trial), "disabled setting accepted data reports");
            check(finder.settings.get("spawner-data-reports").parse("true"), "re-enable data setting");
            expectedData = received.get() + 2;
            sendData();
            phase = 7;
            return;
        }
        if (phase == 7 && received.get() >= expectedData && hasData(normal) && hasData(trial)) {
            UUID id = mc.player.getUUID();
            server.execute(() -> {
                try {
                    var world = server.overworld();
                    var player = server.getPlayerList().getPlayer(id);
                    check(player != null, "player missing");
                    player.connection.send(new ClientboundLevelChunkWithLightPacket(world.getChunkAt(normal),
                        world.getChunkSource().getLightEngine(), null, null));
                } catch (Throwable error) { failure.set(error); }
            });
            phase = 8;
            return;
        }
        if (phase == 8 && mc.level.getBlockState(normal).is(Blocks.SPAWNER)
            && mc.level.getBlockState(trial).is(Blocks.TRIAL_SPAWNER)) {
            check(!hasData(normal) && !hasData(trial), "full chunk did not clear earlier data reports");
            far = normal.offset(256, 0, 0);
            check(!mc.level.getChunkSource().hasChunk(far.getX() >> 4, far.getZ() >> 4), "far chunk already loaded");
            UUID id = mc.player.getUUID();
            server.execute(() -> {
                try {
                    var world = server.overworld();
                    world.setBlockAndUpdate(far, Blocks.SPAWNER.defaultBlockState());
                    var player = server.getPlayerList().getPlayer(id);
                    check(player != null, "player missing");
                    player.connection.send(ClientboundBlockEntityDataPacket.create(world.getBlockEntity(far)));
                } catch (Throwable error) { failure.set(error); }
            });
            phase = 9;
            return;
        }
        if (phase == 9 && farData.get() >= 1 && hasData(far) && renderable(far)) {
            check(!mc.level.getChunkSource().hasChunk(far.getX() >> 4, far.getZ() >> 4), "far chunk loaded unexpectedly");
            UUID id = mc.player.getUUID();
            server.execute(() -> {
                try {
                    var player = server.getPlayerList().getPlayer(id);
                    check(player != null, "player missing");
                    player.connection.send(new ClientboundBlockUpdatePacket(far, Blocks.STONE.defaultBlockState()));
                } catch (Throwable error) { failure.set(error); }
            });
            stable = 0;
            phase = 10;
            return;
        }
        if (phase == 10 && farUpdates.get() >= 1 && ++stable >= 10) {
            check(!hasData(far), "unloaded block update did not clear far report");
            MeteorClient.LOG.info("SPAWNER_DATA_PASS: masked and unloaded packets reported; updates, opt-out and full chunk clear them");
            phase = 99;
            mc.stop();
        }
    }

    private void sendData() {
        var mc = MeteorClient.mc;
        var server = mc.getSingleplayerServer();
        UUID id = mc.player.getUUID();
        server.execute(() -> {
            try {
                var world = server.overworld();
                var player = server.getPlayerList().getPlayer(id);
                check(player != null, "player missing");
                player.connection.send(ClientboundBlockEntityDataPacket.create(world.getBlockEntity(normal)));
                player.connection.send(ClientboundBlockEntityDataPacket.create(world.getBlockEntity(trial)));
            } catch (Throwable error) { failure.set(error); }
        });
    }

    private boolean hasData(BlockPos pos) {
        return signals.newestFirst().stream().anyMatch(report -> report.pos().equals(pos) && report.kind().name().startsWith("DATA_"));
    }

    @SuppressWarnings("unchecked")
    private boolean renderable(BlockPos pos) throws ReflectiveOperationException {
        var field = SpawnerFinder.class.getDeclaredField("renderEvents");
        field.setAccessible(true);
        var current = SpawnerFinder.class.getDeclaredMethod("currentEvent", SpawnerSignals.Report.class, long.class);
        current.setAccessible(true);
        for (var report : (List<SpawnerSignals.Report>) field.get(finder)) {
            if (report.pos().equals(pos) && report.kind().name().startsWith("DATA_")
                && (boolean) current.invoke(finder, report, System.nanoTime() / 1_000_000L)) return true;
        }
        return false;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
