/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.misc.Troubleshooting;
import meteordevelopment.orbit.EventPriority;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Checks whether the existing troubleshooting report explains a filtered, received chest. */
public final class StorageDiagnosticLiveProbe {
    private final AtomicBoolean placed = new AtomicBoolean();
    private final AtomicReference<Throwable> serverFailure = new AtomicReference<>();
    private final AtomicReference<String> matchingPacket = new AtomicReference<>();
    private volatile BlockPos target;
    private volatile Connection connection;
    private StorageESP storage;
    private Troubleshooting troubleshooting;
    private int phase, ticks, frames, transitionFrame, rendered = -1, stableTicks, cycles, cutoff;
    private String hiddenPacketType;

    public static void install() {
        var probe = new StorageDiagnosticLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(PacketEvent.Receive.class, probe::packet));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(Render3DEvent.class, EventPriority.LOWEST, probe::frame));
    }

    private void tick() {
        if (phase == 5) return;
        try {
            runTick();
        } catch (Throwable failure) {
            MeteorClient.LOG.error("STORAGE_DIAGNOSTIC_FAIL: phase={} reason={}", phase, failure.toString());
            phase = 5;
            MeteorClient.mc.stop();
        }
    }

    private void runTick() throws ReflectiveOperationException {
        if (++ticks > 4000) throw new AssertionError("timed out in phase " + phase + ", outlines=" + rendered);
        if (serverFailure.get() != null) throw new AssertionError("server placement failed", serverFailure.get());
        var client = MeteorClient.mc;
        if (phase == 0) {
            if (client.gui.screen() == null || client.gui.overlay() != null) return;
            phase++;
            client.options.renderDistance().set(5);
            var settings = new LevelSettings("Storage diagnostic regression", GameType.CREATIVE,
                LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
            client.createWorldOpenFlows().createFreshLevel("storage-diagnostic-" + System.nanoTime(), settings,
                WorldOptions.testWorldWithRandomSeed(), WorldPresets::createTestWorldDimensions, client.gui.screen());
            return;
        }

        var server = client.getSingleplayerServer();
        if (client.player == null || client.level == null || server == null || client.gui.screen() != null) return;
        if (phase == 1) {
            check(!server.isPublished(), "fixture world must be private");
            target = new BlockPos(client.player.blockPosition().getX(), client.level.getMinY() + 8, client.player.blockPosition().getZ());
            if (loaded() == null) return;
            List.copyOf(Modules.get().getActive()).forEach(Module::disable);
            storage = Modules.get().get(StorageESP.class);
            troubleshooting = Modules.get().get(Troubleshooting.class);
            setting("mode", "Box");
            setting("shape-mode", "Lines");
            setting("fade-distance", "0");
            setting("highlight-range", "0");
            for (String name : List.of("tracers", "individual-beams", "group-beams", "packet-report-markers",
                "last-seen-storage", "received-item-finder", "hide-opened", "storage-vehicles", "shulker-items",
                "storage-displays", "shelves", "storage-groups")) setting(name, "false");
            setting("storage-blocks", "minecraft:chest");
            setting("block-state-fallback", "true");
            cutoff = target.getY() - 1;
            setting("max-storage-y", Integer.toString(cutoff));
            setting("deep-storage-only", "true");
            connection = client.getConnection().getConnection();
            storage.enable();
            troubleshooting.enable();
            phase++;
        } else if (phase == 2) {
            if (rendered != 0 || ++stableTicks < 5) return;
            server.execute(() -> {
                try {
                    server.overworld().setBlockAndUpdate(target, Blocks.CHEST.defaultBlockState());
                    check(server.overworld().getBlockState(target).is(Blocks.CHEST), "server chest placement");
                    placed.set(true);
                } catch (Throwable failure) {
                    serverFailure.set(failure);
                }
            });
            phase++;
        } else if (phase == 3) {
            LevelChunk chunk = loaded();
            if (!placed.get() || matchingPacket.get() == null || chunk == null
                || !chunk.getBlockState(target).is(Blocks.CHEST) || !chunk.getBlockEntities().containsKey(target)) return;
            if (transitionFrame == 0) { transitionFrame = frames; return; }
            if (frames <= transitionFrame || rendered != 0) return;
            String report = report();
            check(report.contains("storage Y: at or below " + cutoff), "report missing Y cutoff");
            check(report.contains("Last render count: 0"), "report missing zero render count");
            check(report.contains("- loaded storage type minecraft:chest: 1"), "report missing loaded chest count");
            check(report.matches("(?s).*\\| type enabled: [1-9][0-9]* \\| partial: false.*"), "report missing selected storage count");
            hiddenPacketType = matchingPacket.get();
            check(report.contains(hiddenPacketType + ": "), "report missing received packet type");
            setting("deep-storage-only", "false");
            transitionFrame = frames;
            phase++;
        } else if (phase == 4) {
            if (frames <= transitionFrame || rendered != 1) return;
            String report = report();
            check(report.contains("storage Y: all heights") && report.contains("Last render count: 1"), "restored outline not reflected in report");
            cycles++;
            MeteorClient.LOG.info("STORAGE_DIAGNOSTIC_CYCLE: run={} targetPacket={} loadedChest=1 hiddenOutlines=0 restoredOutlines=1", cycles, hiddenPacketType);
            if (cycles == 3) {
                phase = 5;
                MeteorClient.LOG.info("STORAGE_DIAGNOSTIC_PASS: three filter and restore cycles passed in one local world");
                troubleshooting.disable();
                storage.disable();
                client.stop();
            } else {
                setting("deep-storage-only", "true");
                transitionFrame = frames;
                phase = 3;
            }
        }
    }

    private void packet(PacketEvent.Receive event) {
        BlockPos position = target;
        if (position == null || event.connection != connection || matchingPacket.get() != null) return;
        if (event.packet instanceof ClientboundBlockUpdatePacket packet) {
            observe(position, packet.getPos(), packet.getBlockState(), packet.getClass().getSimpleName());
        } else if (event.packet instanceof ClientboundSectionBlocksUpdatePacket packet) {
            packet.runUpdates((pos, state) -> observe(position, pos, state, packet.getClass().getSimpleName()));
        }
    }

    private void observe(BlockPos targetPos, BlockPos pos, BlockState state, String type) {
        if (targetPos.equals(pos) && state.is(Blocks.CHEST)) matchingPacket.compareAndSet(null, type);
    }

    private void frame(Render3DEvent event) {
        if (storage == null || !storage.isActive() || phase < 2 || phase >= 5) return;
        rendered = Integer.parseInt(storage.getInfoString());
        if (event.renderer.lines.getIndicesCount() < rendered * 24) throw new AssertionError("missing storage outlines");
        frames++;
    }

    private String report() throws ReflectiveOperationException {
        Method method = Troubleshooting.class.getDeclaredMethod("report", String.class, String.class);
        method.setAccessible(true);
        return (String) method.invoke(troubleshooting, "fixture chest visible", "fixture chest hidden");
    }

    private LevelChunk loaded() {
        return MeteorClient.mc.level.getChunkSource().getChunk(target.getX() >> 4, target.getZ() >> 4, ChunkStatus.FULL, false);
    }

    private void setting(String name, String value) {
        check(storage.settings.get(name).parse(value), "could not set " + name);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
