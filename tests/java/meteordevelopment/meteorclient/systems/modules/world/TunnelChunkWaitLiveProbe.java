/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.core.BlockPos;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;

/** Simulates missing client chunks on a disposable loopback server. */
public final class TunnelChunkWaitLiveProbe {
    private static volatile int hiddenChunkZ = Integer.MIN_VALUE;
    private int phase;
    private int ticks;
    private int phaseTicks;
    private AutoTunneler tunneler;

    public static boolean hideChunk(int x, int z) {
        return Boolean.getBoolean("projectu.tunnelChunkWaitLiveRegression") && x == 0 && z == hiddenChunkZ;
    }

    public static void install() {
        var probe = new TunnelChunkWaitLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
    }

    private void tick() {
        if (phase == 8) return;
        if (++ticks > 1600) throw new AssertionError("Chunk wait fixture timed out in phase " + phase);
        var mc = MeteorClient.mc;
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;
        var address = mc.getConnection().getConnection().getRemoteAddress();
        check(address instanceof InetSocketAddress inet && inet.getAddress().isLoopbackAddress(), "requires loopback");
        if (phase == 0) {
            if (!mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER) || !mc.player.onGround()
                || mc.gui.screen() != null || !mc.player.getMainHandItem().is(Items.DIAMOND_PICKAXE)
                || Math.abs(mc.player.getZ() - 14.5) > 0.2
                || mc.level.getChunkSource().getChunk(0, 1, ChunkStatus.FULL, false) == null) return;
            tunneler = Modules.get().get(AutoTunneler.class);
            tunneler.disable();
            setting("allow-multiplayer", "true");
            setting("detour-width", "0");
            setting("length", "2");
            settingIfPresent("chunk-wait-seconds", "1");
            mc.player.setYRot(0);
            hiddenChunkZ = 1;
            tunneler.enable();
            phase = 1;
            phaseTicks = 0;
        } else if (phase == 1) {
            if (++phaseTicks < 25) return;
            check(!tunneler.isActive(), "missing chunk should eventually time out");
            check(mc.player.getZ() < 14.7 && mc.level.getBlockState(new BlockPos(8, 80, 15)).is(Blocks.STONE),
                "timeout must not move or mine into unknown terrain");
            settingIfPresent("chunk-wait-seconds", "0");
            tunneler.enable();
            phase = 2;
            phaseTicks = 0;
            MeteorClient.LOG.info("TUNNEL_CHUNK_TIMEOUT_PASS");
        } else if (phase == 2) {
            if (++phaseTicks < 35) return;
            check(tunneler.isActive() && tunneler.getInfoString() != null && tunneler.getInfoString().contains("Waiting for chunk"),
                "unlimited chunk wait must remain active and explain the pause");
            check(mc.player.getZ() < 14.7 && mc.level.getBlockState(new BlockPos(8, 80, 15)).is(Blocks.STONE),
                "waiting must not move or mine");
            hiddenChunkZ = Integer.MIN_VALUE;
            phase = 3;
            phaseTicks = 0;
            MeteorClient.LOG.info("TUNNEL_CHUNK_WAIT_PASS");
        } else if (phase == 3) {
            if (tunneler.isActive()) return;
            check(mc.player.getZ() > 16.2 && mc.level.getBlockState(new BlockPos(8, 80, 15)).isAir()
                && mc.level.getBlockState(new BlockPos(8, 81, 16)).isAir(), "loaded safe terrain should resume mining");
            phase = 4;
            MeteorClient.LOG.info("TUNNEL_CHUNK_RESUMED");
        } else if (phase == 4) {
            if (!Files.exists(Path.of("/tmp/tunnel-chunk-wait-live/hazard-ready")) || !mc.player.onGround()
                || Math.abs(mc.player.getZ() - 30.5) > 0.2
                || mc.level.getChunkSource().getChunk(0, 2, ChunkStatus.FULL, false) == null) return;
            mc.player.setYRot(0);
            hiddenChunkZ = 2;
            tunneler.enable();
            phase = 5;
            phaseTicks = 0;
        } else if (phase == 5) {
            if (++phaseTicks < 30) return;
            check(tunneler.isActive() && tunneler.getInfoString() != null && tunneler.getInfoString().contains("Waiting for chunk"),
                "the second unavailable chunk should pause");
            check(mc.player.getZ() < 30.7, "player must wait before the hidden terrain");
            hiddenChunkZ = Integer.MIN_VALUE;
            phase = 6;
            phaseTicks = 0;
        } else if (phase == 6) {
            if (++phaseTicks < 5 || tunneler.isActive()) return;
            check(mc.player.getZ() < 30.7 && mc.player.getHealth() >= 20
                && mc.level.getBlockState(new BlockPos(8, 81, 32)).is(Blocks.LAVA)
                && mc.level.getBlockState(new BlockPos(8, 81, 31)).is(Blocks.STONE),
                "newly loaded lava must stop the tunnel before mining");
            hiddenChunkZ = 1;
            tunneler.enable();
            phase = 7;
            phaseTicks = 0;
            MeteorClient.LOG.info("TUNNEL_CHUNK_LAVA_PASS");
        } else if (phase == 7) {
            if (++phaseTicks < 5 || tunneler.isActive()) return;
            check(mc.player.getZ() < 30.7, "losing the current floor must stop rather than advance");
            hiddenChunkZ = Integer.MIN_VALUE;
            phase = 8;
            MeteorClient.LOG.info("TUNNEL_CHUNK_FLOOR_STOP_PASS");
            MeteorClient.LOG.info("TUNNEL_CHUNK_LIVE_PASS");
            mc.stop();
        }
    }

    private void settingIfPresent(String name, String value) {
        if (tunneler.settings.get(name) != null) setting(name, value);
    }

    private void setting(String name, String value) {
        check(tunneler.settings.get(name) != null && tunneler.settings.get(name).parse(value), "could not set " + name);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
