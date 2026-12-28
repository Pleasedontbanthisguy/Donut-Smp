/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.events.world.ChunkDataEvent;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.world.SpawnerFinder;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Test-only server sends an older full chunk snapshot to a private local player. */
public final class StorageChunkMaskProbe {
    private int phase, ticks, stable;
    private boolean mixedChunkReceived;
    private StorageESP storage;
    private SpawnerFinder spawners;
    private StoragePacketReports reports;
    private BlockPos hiddenChest, controlChest, normalSpawner, trialSpawner;
    private final AtomicBoolean sent = new AtomicBoolean();
    private final AtomicReference<Throwable> failure = new AtomicReference<>();
    private ClientboundLevelChunkWithLightPacket maskedSnapshot;
    private ClientboundLevelChunkWithLightPacket mixedSnapshot;
    private Block normalUpdate, trialUpdate;

    public static void install() {
        var probe = new StorageChunkMaskProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, _ -> probe.tick()));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(ChunkDataEvent.class, event -> {
            if (probe.phase >= 4 && probe.phase <= 6 && probe.hiddenChest != null
                && event.chunk().getPos().equals(ChunkPos.containing(probe.hiddenChest))) probe.mixedChunkReceived = true;
        }));
    }

    private void tick() {
        if (phase == 9) return;
        try { run(); }
        catch (Throwable error) {
            MeteorClient.LOG.error("STORAGE_CHUNK_MASK_FAIL phase={} reason={}", phase, error.toString());
            phase = 9;
            MeteorClient.mc.stop();
        }
    }

    private void run() throws ReflectiveOperationException {
        if (++ticks > 1800) throw new AssertionError("test timed out");
        if (failure.get() != null) throw new AssertionError("server operation failed", failure.get());
        var mc = MeteorClient.mc;
        if (phase == 0) {
            if (mc.gui.screen() == null || mc.gui.overlay() != null) return;
            var settings = new LevelSettings("Storage chunk mask test", GameType.CREATIVE,
                LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
            mc.options.renderDistance().set(5);
            mc.createWorldOpenFlows().createFreshLevel("storage-chunk-mask-" + System.nanoTime(), settings,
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
            storage = Modules.get().get(StorageESP.class);
            spawners = Modules.get().get(SpawnerFinder.class);
            for (String name : List.of("tracers", "individual-beams", "group-beams", "storage-groups",
                "received-item-finder", "storage-vehicles", "shulker-items", "storage-displays", "shelves",
                "hide-opened", "deep-storage-only", "last-seen-storage", "unloaded-storage-updates",
                "block-state-fallback")) setting(storage, name, "false");
            setting(storage, "mode", "Box");
            setting(storage, "shape-mode", "Lines");
            setting(storage, "fade-distance", "0");
            setting(storage, "highlight-range", "0");
            setting(storage, "packet-report-markers", "true");
            setting(storage, "storage-blocks", "minecraft:chest");
            boolean entityTest = Boolean.getBoolean("projectu.chunkEntityReportsRegression");
            setting(spawners, "server-events", Boolean.toString(entityTest));
            if (entityTest) setting(spawners, "chunk-spawner-reports", "true");
            storage.enable();
            spawners.enable();
            var field = StorageESP.class.getDeclaredField("packetReports");
            field.setAccessible(true);
            reports = (StoragePacketReports) field.get(storage);
            var pos = ChunkPos.containing(mc.player.blockPosition());
            int y = mc.player.blockPosition().getY();
            controlChest = new BlockPos(pos.getMinBlockX() + 2, y, pos.getMinBlockZ() + 2);
            hiddenChest = controlChest.offset(3, 0, 0);
            normalSpawner = controlChest.offset(6, 0, 0);
            trialSpawner = controlChest.offset(9, 0, 0);
            UUID id = mc.player.getUUID();
            server.execute(() -> {
                try {
                    var world = server.overworld();
                    world.setBlockAndUpdate(controlChest, Blocks.CHEST.defaultBlockState());
                    check(!world.getBlockState(hiddenChest).is(Blocks.CHEST), "hidden chest position occupied");
                    check(!world.getBlockState(normalSpawner).is(Blocks.SPAWNER), "normal spawner position occupied");
                    check(!world.getBlockState(trialSpawner).is(Blocks.TRIAL_SPAWNER), "trial spawner position occupied");
                    maskedSnapshot = new ClientboundLevelChunkWithLightPacket(world.getChunkAt(controlChest),
                        world.getChunkSource().getLightEngine(), null, null);
                    world.setBlockAndUpdate(hiddenChest, Blocks.CHEST.defaultBlockState());
                    world.setBlockAndUpdate(normalSpawner, Blocks.SPAWNER.defaultBlockState());
                    world.setBlockAndUpdate(trialSpawner, Blocks.TRIAL_SPAWNER.defaultBlockState());
                    var player = server.getPlayerList().getPlayer(id);
                    check(player != null, "test player missing");
                    player.connection.send(new ClientboundBlockEventPacket(hiddenChest, Blocks.CHEST, 1, 1));
                    player.connection.send(new ClientboundBlockEventPacket(controlChest, Blocks.CHEST, 1, 1));
                    sent.set(true);
                } catch (Throwable error) { failure.set(error); }
            });
            phase++;
            return;
        }
        if (phase == 2) {
            if (!sent.get() || !mc.level.getBlockState(hiddenChest).is(Blocks.CHEST)
                || !mc.level.getBlockState(normalSpawner).is(Blocks.SPAWNER)
                || !mc.level.getBlockState(trialSpawner).is(Blocks.TRIAL_SPAWNER)
                || !hasReport(hiddenChest) || !hasReport(controlChest)
                || !storage.getInfoString().equals("2") || !spawners.getInfoString().equals("2 scanned")) return;
            UUID id = mc.player.getUUID();
            sent.set(false);
            server.execute(() -> {
                try {
                    var world = server.overworld();
                    check(world.getBlockState(hiddenChest).is(Blocks.CHEST), "server chest lost");
                    check(world.getBlockState(normalSpawner).is(Blocks.SPAWNER), "server normal spawner lost");
                    check(world.getBlockState(trialSpawner).is(Blocks.TRIAL_SPAWNER), "server trial spawner lost");
                    var player = server.getPlayerList().getPlayer(id);
                    check(player != null, "test player missing");
                    player.connection.send(maskedSnapshot);
                    sent.set(true);
                } catch (Throwable error) { failure.set(error); }
            });
            phase++;
            return;
        }
        if (phase == 3 && sent.get() && !mc.level.getBlockState(hiddenChest).is(Blocks.CHEST)
            && !mc.level.getBlockState(normalSpawner).is(Blocks.SPAWNER)
            && !mc.level.getBlockState(trialSpawner).is(Blocks.TRIAL_SPAWNER)) {
            if (++stable < 5 || !spawners.getInfoString().equals("0 scanned")) return;
            check(mc.level.getBlockState(controlChest).is(Blocks.CHEST), "control chest lost");
            check(storage.getInfoString().equals("1"), "only the control chest should remain live");
            check(hasReport(controlChest), "matching control report should remain");
            boolean expectStale = Boolean.getBoolean("projectu.storageChunkMaskExpectStale");
            check(hasReport(hiddenChest) == expectStale, "hidden chest report after full chunk refresh");
            MeteorClient.LOG.info(expectStale
                ? "STORAGE_CHUNK_MASK_REPRO: server 2 chests 2 spawners; client 1 chest 0 spawners; stale report remains"
                : "STORAGE_CHUNK_MASK_PASS: server 2 chests 2 spawners; client 1 chest 0 spawners; stale report cleared");
            if (Boolean.getBoolean("projectu.chunkEntityReportsRegression")) {
                UUID id = mc.player.getUUID();
                sent.set(false);
                phase = 4;
                server.execute(() -> {
                    try {
                        var world = server.overworld();
                        var genuine = new ClientboundLevelChunkWithLightPacket(world.getChunkAt(controlChest),
                            world.getChunkSource().getLightEngine(), null, null);
                        var combined = combine(maskedSnapshot.chunkData(), genuine.chunkData());
                        var included = new AtomicBoolean();
                        combined.forEachBlockEntityTag(maskedSnapshot.x(), maskedSnapshot.z(), (pos, type, ignored) -> {
                            if (pos.equals(hiddenChest) && type == BlockEntityTypes.CHEST) included.set(true);
                        });
                        check(included.get(), "mixed packet must include a chest block-entity record");
                        mixedSnapshot = new ClientboundLevelChunkWithLightPacket(maskedSnapshot.x(), maskedSnapshot.z(),
                            combined, maskedSnapshot.lightData());
                        var player = server.getPlayerList().getPlayer(id);
                        check(player != null && world.getBlockState(hiddenChest).is(Blocks.CHEST), "server chest missing");
                        player.connection.send(mixedSnapshot);
                        sent.set(true);
                    } catch (Throwable error) { failure.set(error); }
                });
                return;
            }
            phase = 9;
            storage.disable();
            spawners.disable();
            mc.stop();
        }
        if (phase == 4 && sent.get() && mixedChunkReceived) {
            boolean expectMissing = Boolean.getBoolean("projectu.chunkEntityExpectMissing");
            check(!mc.level.getBlockState(hiddenChest).is(Blocks.CHEST), "masked block must remain absent");
            check(storage.getInfoString().equals("1"), "only control chest should be a live outline");
            check(hasReport(hiddenChest) != expectMissing, "unexpected chunk block entity report");
            if (!expectMissing) {
                var report = reports.reports().stream().filter(item -> item.pos().equals(hiddenChest)).findFirst().orElseThrow();
                check(report.label().contains("differs"), "report must describe the mismatch");
                check(hasSpawnerReport(normalSpawner) && hasSpawnerReport(trialSpawner), "both spawner reports should appear");
            }
            MeteorClient.LOG.info(expectMissing ? "CHUNK_ENTITY_REPORT_REPRO: real chest report present in packet but no marker"
                : "CHUNK_ENTITY_REPORT_PASS: packet reports chest with mismatched block state");
            if (!expectMissing) {
                normalUpdate = mc.level.getBlockState(normalSpawner).is(Blocks.STONE) ? Blocks.DIRT : Blocks.STONE;
                trialUpdate = mc.level.getBlockState(trialSpawner).is(Blocks.STONE) ? Blocks.DIRT : Blocks.STONE;
                UUID id = mc.player.getUUID();
                sent.set(false);
                phase = 7;
                server.execute(() -> {
                    try {
                        var player = server.getPlayerList().getPlayer(id);
                        check(player != null, "test player missing");
                        player.connection.send(new ClientboundBlockUpdatePacket(normalSpawner, normalUpdate.defaultBlockState()));
                        player.connection.send(new ClientboundBlockUpdatePacket(trialSpawner, trialUpdate.defaultBlockState()));
                        sent.set(true);
                    } catch (Throwable error) { failure.set(error); }
                });
                return;
            }
            phase = 9;
            storage.disable();
            spawners.disable();
            mc.stop();
        }
        if (phase == 7 && sent.get() && mc.level.getBlockState(normalSpawner).is(normalUpdate)
            && mc.level.getBlockState(trialSpawner).is(trialUpdate)) {
            check(!hasSpawnerReport(normalSpawner) && !hasSpawnerReport(trialSpawner), "block changes must clear the spawner records");
            check(hasReport(hiddenChest), "spawner changes must not clear the chest report");
            MeteorClient.LOG.info("CHUNK_SPAWNER_UPDATE_PASS: later block updates clear mismatched spawner reports");
            mixedChunkReceived = false;
            phase = 5;
            sendSnapshot(maskedSnapshot);
            return;
        }
        if (phase == 5 && mixedChunkReceived) {
            check(!hasReport(hiddenChest) && hasReport(controlChest), "subsequent mask must clear mismatch and keep matching control");
            check(!hasSpawnerReport(normalSpawner) && !hasSpawnerReport(trialSpawner), "later chunk must clear the spawner records");
            setting(storage, "packet-report-markers", "false");
            setting(spawners, "chunk-spawner-reports", "false");
            mixedChunkReceived = false;
            phase = 6;
            sendSnapshot(mixedSnapshot);
            return;
        }
        if (phase == 6 && mixedChunkReceived) {
            check(!hasReport(hiddenChest) && reports.reports().isEmpty(), "disabled packet reports must stay empty");
            check(!hasSpawnerReport(normalSpawner) && !hasSpawnerReport(trialSpawner), "disabled spawner reports must stay empty");
            MeteorClient.LOG.info("CHUNK_ENTITY_CLEANUP_PASS: later chunk clears report and opt-out blocks capture");
            phase = 9;
            storage.disable();
            spawners.disable();
            mc.stop();
        }
    }

    private void sendSnapshot(ClientboundLevelChunkWithLightPacket packet) {
        var mc = MeteorClient.mc;
        UUID id = mc.player.getUUID();
        var server = mc.getSingleplayerServer();
        server.execute(() -> {
            try {
                var player = server.getPlayerList().getPlayer(id);
                check(player != null, "test player missing");
                player.connection.send(packet);
            } catch (Throwable error) { failure.set(error); }
        });
    }

    private static ClientboundLevelChunkPacketData combine(ClientboundLevelChunkPacketData masked,
                                                            ClientboundLevelChunkPacketData genuine) throws ReflectiveOperationException {
        var heightmaps = ClientboundLevelChunkPacketData.class.getDeclaredField("heightmaps");
        var buffer = ClientboundLevelChunkPacketData.class.getDeclaredField("buffer");
        var entities = ClientboundLevelChunkPacketData.class.getDeclaredField("blockEntitiesData");
        heightmaps.setAccessible(true);
        buffer.setAccessible(true);
        entities.setAccessible(true);
        var ctor = ClientboundLevelChunkPacketData.class.getDeclaredConstructor(java.util.Map.class, byte[].class, java.util.List.class);
        ctor.setAccessible(true);
        return ctor.newInstance(heightmaps.get(masked), buffer.get(masked), entities.get(genuine));
    }

    private boolean hasReport(BlockPos pos) {
        return reports.reports().stream().anyMatch(report -> report.pos().equals(pos));
    }

    private boolean hasSpawnerReport(BlockPos pos) throws ReflectiveOperationException {
        var field = SpawnerFinder.class.getDeclaredField("signals");
        field.setAccessible(true);
        Object signals = field.get(spawners);
        var method = signals.getClass().getDeclaredMethod("newestFirst");
        method.setAccessible(true);
        for (Object report : (List<?>) method.invoke(signals)) {
            var position = report.getClass().getDeclaredMethod("pos");
            var kind = report.getClass().getDeclaredMethod("kind");
            position.setAccessible(true);
            kind.setAccessible(true);
            if (pos.equals(position.invoke(report)) && kind.invoke(report).toString().startsWith("CHUNK_")) return true;
        }
        return false;
    }

    private static void setting(Module module, String name, String value) {
        var setting = module.settings.get(name);
        check(setting != null && setting.parse(value), "invalid setting: " + name);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
