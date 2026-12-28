/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Test-only server code sends a false block state for a real chest in a private world. */
public final class StorageMaskedServerProbe {
    private int phase, ticks, stable;
    private StorageESP storage;
    private StoragePacketReports reports;
    private BlockPos target;
    private final AtomicBoolean sent = new AtomicBoolean();
    private final AtomicReference<Throwable> failure = new AtomicReference<>();

    public static void install() {
        var probe = new StorageMaskedServerProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, _ -> probe.tick()));
    }

    private void tick() {
        if (phase == 9) return;
        try {
            run();
        } catch (Throwable error) {
            MeteorClient.LOG.error("STORAGE_MASKED_FAIL phase={} reason={}", phase, error.toString());
            phase = 9;
            MeteorClient.mc.stop();
        }
    }

    private void run() throws ReflectiveOperationException {
        if (++ticks > 2000) throw new AssertionError("test timed out");
        if (failure.get() != null) throw new AssertionError("server operation failed", failure.get());
        var mc = MeteorClient.mc;
        if (phase == 0) {
            if (mc.gui.screen() == null || mc.gui.overlay() != null) return;
            var settings = new LevelSettings("Storage mask test", GameType.CREATIVE,
                LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
            mc.options.renderDistance().set(5);
            mc.createWorldOpenFlows().createFreshLevel("storage-mask-" + System.nanoTime(), settings,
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
            setting("mode", "Box");
            setting("shape-mode", "Lines");
            setting("fade-distance", "0");
            setting("highlight-range", "0");
            for (String name : List.of("tracers", "individual-beams", "group-beams", "storage-groups",
                "received-item-finder", "storage-vehicles", "shulker-items", "storage-displays", "shelves",
                "hide-opened", "deep-storage-only")) setting(name, "false");
            setting("packet-report-markers", "true");
            setting("unloaded-storage-updates", "false");
            setting("storage-blocks", "minecraft:chest");
            setting("block-state-fallback", "true");
            setting("last-seen-storage", "false");
            storage.enable();
            var field = StorageESP.class.getDeclaredField("packetReports");
            field.setAccessible(true);
            reports = (StoragePacketReports) field.get(storage);
            target = mc.player.blockPosition().offset(2, 0, 0);
            UUID playerId = mc.player.getUUID();
            server.execute(() -> {
                try {
                    server.overworld().setBlockAndUpdate(target, Blocks.CHEST.defaultBlockState());
                    check(server.overworld().getBlockState(target).is(Blocks.CHEST), "server chest not placed");
                    var player = server.getPlayerList().getPlayer(playerId);
                    check(player != null, "test player missing");
                    player.connection.send(new ClientboundBlockEventPacket(target, Blocks.CHEST, 1, 1));
                    sent.set(true);
                } catch (Throwable error) { failure.set(error); }
            });
            phase++;
            return;
        }
        if (phase == 2) {
            if (!sent.get() || !mc.level.getBlockState(target).is(Blocks.CHEST) || !hasReport()
                || !storage.getInfoString().equals("1")) return;
            UUID playerId = mc.player.getUUID();
            sent.set(false);
            server.execute(() -> {
                try {
                    check(server.overworld().getBlockState(target).is(Blocks.CHEST), "server must retain the actual chest");
                    var player = server.getPlayerList().getPlayer(playerId);
                    check(player != null, "test player missing");
                    player.connection.send(new ClientboundBlockUpdatePacket(target, Blocks.STONE.defaultBlockState()));
                    check(server.overworld().getBlockState(target).is(Blocks.CHEST), "mask changed the server block");
                    sent.set(true);
                } catch (Throwable error) { failure.set(error); }
            });
            phase++;
            return;
        }
        if (phase == 3 && sent.get() && mc.level.getBlockState(target).is(Blocks.STONE)) {
            if (++stable < 5) return;
            check(storage.getInfoString().equals("0"), "hidden chest should not have a live storage outline");
            boolean expectedStale = Boolean.getBoolean("projectu.storageMaskedExpectStale");
            check(hasReport() == expectedStale, "packet marker state after stone update");
            MeteorClient.LOG.info(expectedStale ? "STORAGE_MASKED_REPRO: server chest=1 client stone=1 live outline=0 stale report=1"
                : "STORAGE_MASKED_PASS: server chest=1 client stone=1 live outline=0 stale report=0");
            storage.disable();
            phase = 9;
            mc.stop();
        }
    }

    private boolean hasReport() {
        return reports.reports().stream().anyMatch(report -> report.pos().equals(target));
    }

    private void setting(String name, String value) {
        var setting = storage.settings.get(name);
        check(setting != null && setting.parse(value), "invalid setting: " + name);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
