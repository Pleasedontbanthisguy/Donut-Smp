/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.world.SpawnerFinder;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityTypes;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Opt-in fixture for a disposable Paper server bound to localhost:25577. */
public final class PaperAntiXrayProbe {
    private static final BlockPos CHEST = new BlockPos(3, -56, 4);
    private static final BlockPos SPAWNER = new BlockPos(6, -56, 4);
    private static final BlockPos TRIAL = new BlockPos(9, -56, 4);
    private static final BlockPos CONTROL = new BlockPos(12, -49, 4);
    private final AtomicBoolean chunkReceived = new AtomicBoolean();
    private final AtomicBoolean chestRecord = new AtomicBoolean();
    private final AtomicBoolean spawnerRecord = new AtomicBoolean();
    private final AtomicBoolean trialRecord = new AtomicBoolean();
    private final AtomicBoolean controlRecord = new AtomicBoolean();
    private int phase, ticks, stable;
    private StorageESP storage;
    private SpawnerFinder spawners;

    public static void install() {
        var probe = new PaperAntiXrayProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(PacketEvent.Receive.class, probe::packet));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, _ -> probe.tick()));
    }

    private void packet(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundLevelChunkWithLightPacket packet) || packet.x() != 0 || packet.z() != 0) return;
        packet.chunkData().forEachBlockEntityTag(0, 0, (pos, type, ignored) -> {
            if (pos.equals(CHEST) && type == BlockEntityTypes.CHEST) chestRecord.set(true);
            if (pos.equals(SPAWNER) && type == BlockEntityTypes.MOB_SPAWNER) spawnerRecord.set(true);
            if (pos.equals(TRIAL) && type == BlockEntityTypes.TRIAL_SPAWNER) trialRecord.set(true);
            if (pos.equals(CONTROL) && type == BlockEntityTypes.CHEST) controlRecord.set(true);
        });
        chunkReceived.set(true);
    }

    private void tick() {
        if (phase == 2) return;
        try {
            if (++ticks > 1600) throw new AssertionError("Paper fixture timed out");
            var mc = MeteorClient.mc;
            if (phase == 0) {
                if (mc.gui.screen() == null || mc.gui.overlay() != null) return;
                List.copyOf(Modules.get().getActive()).forEach(Module::disable);
                storage = Modules.get().get(StorageESP.class);
                spawners = Modules.get().get(SpawnerFinder.class);
                setting(storage, "packet-report-markers", "true");
                setting(storage, "storage-blocks", "minecraft:chest");
                setting(spawners, "server-events", "true");
                setting(spawners, "chunk-spawner-reports", "true");
                storage.enable();
                spawners.enable();
                var address = "127.0.0.1:25577";
                ConnectScreen.startConnecting(mc.gui.screen(), mc, ServerAddress.parseString(address),
                    new ServerData("Paper local fixture", address, ServerData.Type.OTHER), false, null);
                phase = 1;
                return;
            }
            if (mc.player == null || mc.level == null || !chunkReceived.get() || !mc.level.getChunkSource().hasChunk(0, 0)) return;
            if (++stable < 40) return;
            check(mc.level.getBlockState(CONTROL).is(Blocks.CHEST) && controlRecord.get(), "exposed control chest missing");
            check(!mc.level.getBlockState(CHEST).is(Blocks.CHEST), "buried chest was not masked");
            check(!mc.level.getBlockState(SPAWNER).is(Blocks.SPAWNER), "buried spawner was not masked");
            check(!mc.level.getBlockState(TRIAL).is(Blocks.TRIAL_SPAWNER), "buried trial spawner was not masked");
            var field = StorageESP.class.getDeclaredField("packetReports");
            field.setAccessible(true);
            var reports = (StoragePacketReports) field.get(storage);
            boolean storageReport = reports.reports().stream().anyMatch(report -> report.pos().equals(CHEST));
            check(storageReport == chestRecord.get(), "chest report does not match received record");
            check(hasSpawnerReport(SPAWNER) == spawnerRecord.get(), "spawner report does not match received record");
            check(hasSpawnerReport(TRIAL) == trialRecord.get(), "trial report does not match received record");
            MeteorClient.LOG.info("PAPER_ANTIXRAY_PASS: masked chest/spawners; packet records chest={} spawner={} trial={} control={}; report matches records",
                chestRecord.get(), spawnerRecord.get(), trialRecord.get(), controlRecord.get());
            phase = 2;
            mc.stop();
        } catch (Throwable error) {
            MeteorClient.LOG.error("PAPER_ANTIXRAY_FAIL: {}", error.toString());
            phase = 2;
            MeteorClient.mc.stop();
        }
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
