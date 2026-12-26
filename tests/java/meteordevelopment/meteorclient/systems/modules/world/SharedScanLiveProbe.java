/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.render.StorageESP;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.core.BlockPos;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.net.InetSocketAddress;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Compares a single scan with both modules active on a disposable local server. */
public final class SharedScanLiveProbe {
    private static final BlockPos CHEST = new BlockPos(0, 80, 1);
    private int phase, ticks;
    private ChunkInsights insights;
    private StorageESP storage;
    private boolean oldInsights, oldStorage;
    private final Map<String, String> previous = new LinkedHashMap<>();
    private String oldFallback;
    private Snapshot baseline;
    private record Snapshot(int score, int storage, int poi, boolean partial, Map<?, ?> evidence) {}

    public static void install() {
        var probe = new SharedScanLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
    }

    private void tick() {
        if (phase == 3) return;
        if (++ticks > 1600) throw new AssertionError("Shared scan fixture timed out in phase " + phase);
        var mc = MeteorClient.mc;
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;
        var address = mc.getConnection().getConnection().getRemoteAddress();
        check(address instanceof InetSocketAddress inet && inet.getAddress().isLoopbackAddress(), "fixture requires loopback");
        if (phase == 0) {
            if (!mc.player.onGround() || mc.gui.screen() != null || !mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)
                || Math.abs(mc.player.getX() - 0.5) > 0.1 || Math.abs(mc.player.getZ() - 0.5) > 0.1) return;
            insights = Modules.get().get(ChunkInsights.class);
            storage = Modules.get().get(StorageESP.class);
            oldInsights = insights.isActive();
            oldStorage = storage.isActive();
            insights.disable();
            storage.disable();
            for (String name : new String[]{"blocks-per-tick", "deepslate-tunnels", "prioritize-camera-scans", "save-clues-locally"})
                previous.put(name, insights.settings.get(name).get().toString());
            oldFallback = storage.settings.get("block-state-fallback").get().toString();
            setting(insights, "blocks-per-tick", "8192");
            setting(insights, "deepslate-tunnels", "false");
            setting(insights, "prioritize-camera-scans", "true");
            setting(insights, "save-clues-locally", "false");
            setting(storage, "block-state-fallback", "true");
            mc.getConnection().sendCommand("setblock 0 80 1 minecraft:chest");
            phase = 1;
            return;
        }
        if (phase == 1) {
            if (!mc.level.getBlockState(CHEST).is(Blocks.CHEST)) return;
            insights.enable();
            phase = 2;
            return;
        }
        if (baseline == null) {
            baseline = snapshot();
            if (baseline == null || baseline.storage() == 0 || baseline.partial()) { baseline = null; return; }
            insights.disable();
            insights.enable();
            storage.enable();
            return;
        }
        Snapshot shared = snapshot();
        if (shared == null || !storageContainsChest()) return;
        check(baseline.equals(shared), "shared scan must preserve chunk scores and evidence");
        insights.disable();
        storage.disable();
        previous.forEach((key, value) -> setting(insights, key, value));
        setting(storage, "block-state-fallback", oldFallback);
        if (oldInsights) insights.enable();
        if (oldStorage) storage.enable();
        phase = 3;
        MeteorClient.LOG.info("SHARED_SCAN_LIVE_PASS");
        mc.stop();
    }

    private Snapshot snapshot() {
        try {
            var field = ChunkInsights.class.getDeclaredField("results");
            field.setAccessible(true);
            Object result = ((Map<?, ?>) field.get(insights)).get(new ChunkPos(0, 0));
            if (result == null) return null;
            var type = result.getClass();
            var score = type.getDeclaredField("score"); var storageCount = type.getDeclaredField("storage");
            var poi = type.getDeclaredField("poi"); var partial = type.getDeclaredField("partial"); var evidence = type.getDeclaredField("evidence");
            for (var item : new java.lang.reflect.Field[]{score, storageCount, poi, partial, evidence}) item.setAccessible(true);
            return new Snapshot(score.getInt(result), storageCount.getInt(result), poi.getInt(result),
                partial.getBoolean(result), Map.copyOf((Map<?, ?>) evidence.get(result)));
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private boolean storageContainsChest() {
        try {
            LevelChunk chunk = MeteorClient.mc.level.getChunkSource().getChunk(0, 0, ChunkStatus.FULL, false);
            if (chunk == null) return false;
            var field = StorageESP.class.getDeclaredField("blockStates");
            field.setAccessible(true);
            Object index = field.get(storage);
            var method = index.getClass().getDeclaredMethod("positions", LevelChunk.class);
            method.setAccessible(true);
            return ((Set<?>) method.invoke(index, chunk)).contains(CHEST);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static void setting(meteordevelopment.meteorclient.systems.modules.Module module, String name, String value) {
        check(module.settings.get(name) != null && module.settings.get(name).parse(value), "could not set " + name);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
