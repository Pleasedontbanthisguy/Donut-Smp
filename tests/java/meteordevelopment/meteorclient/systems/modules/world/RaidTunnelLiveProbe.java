/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.render.Freecam;
import meteordevelopment.meteorclient.systems.modules.render.RaidView;
import meteordevelopment.meteorclient.systems.modules.render.StorageESP;
import meteordevelopment.orbit.EventPriority;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Opt-in integration test in a private disposable world. */
public final class RaidTunnelLiveProbe {
    private int phase, ticks, pauseChecks, noScreenTicks;
    private BlockPos origin, chest;
    private AutoTunneler tunneler;
    private RaidView raid;
    private Freecam camera;
    private BlockHitResult click;
    private Vec3 offset;
    private final AtomicBoolean terrainReady = new AtomicBoolean();
    private final AtomicReference<Throwable> terrainFailure = new AtomicReference<>();

    public static void install() {
        var probe = new RaidTunnelLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Pre.class, EventPriority.LOWEST, event -> probe.pre()));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.post()));
    }

    private void pre() {
        if (phase == 7) {
            MeteorClient.mc.hitResult = click;
            return;
        }
        if (phase != 3) return;
        try {
            var mc = MeteorClient.mc;
            if (mc.gui.screen() instanceof ContainerScreen) return;
            check(!mc.options.keyUse.isDown(), "fixture must release use before the deferred click");
            check("Paused: using item".equals(tunneler.getInfoString()), "tunneler resumed before the click completed; status="
                + tunneler.getInfoString() + ", pending=" + (field("pendingRaidUse") != null) + ", screen=" + mc.gui.screen());
            check(field("mineAt") == null && field("walkTo") == null, "mining and movement must stay paused");
            mc.hitResult = click;
            pauseChecks++;
        } catch (Throwable error) { fail(error); }
    }

    private void post() {
        if (phase == 99) return;
        try { runPost(); } catch (Throwable error) { fail(error); }
    }

    private void runPost() throws ReflectiveOperationException {
        if (++ticks > 2400) throw new AssertionError("fixture timed out in phase " + phase);
        if (terrainFailure.get() != null) throw new AssertionError("terrain setup", terrainFailure.get());
        var mc = MeteorClient.mc;
        if (phase == 0) {
            if (mc.gui.screen() == null || mc.gui.overlay() != null) return;
            var settings = new LevelSettings("Raid tunnel integration", GameType.CREATIVE,
                LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("raid-tunnel-" + System.nanoTime(), settings,
                WorldOptions.testWorldWithRandomSeed(), WorldPresets::createTestWorldDimensions, mc.gui.screen());
            phase++;
            return;
        }
        var server = mc.getSingleplayerServer();
        if (mc.player == null || mc.level == null || server == null) return;
        if (phase == 1) {
            if (mc.gui.screen() != null || !mc.player.onGround()) return;
            check(!server.isPublished(), "requires a private integrated world");
            List.copyOf(Modules.get().getActive()).forEach(Module::disable);
            origin = mc.player.blockPosition();
            chest = origin.offset(2, 0, 0);
            server.execute(() -> {
                try {
                    var world = server.overworld();
                    for (int z = 1; z <= 3; z++) {
                        BlockPos column = origin.offset(0, 0, z);
                        world.setBlockAndUpdate(column, Blocks.DIRT.defaultBlockState());
                        world.setBlockAndUpdate(column.above(), Blocks.DIRT.defaultBlockState());
                    }
                    world.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
                    terrainReady.set(true);
                } catch (Throwable error) { terrainFailure.set(error); }
            });
            phase++;
            return;
        }
        if (phase == 2) {
            if (!terrainReady.get() || !mc.level.getBlockState(chest).is(Blocks.CHEST)
                || !mc.level.getBlockState(origin.offset(0, 1, 1)).is(Blocks.DIRT)) return;
            raid = Modules.get().get(RaidView.class);
            camera = Modules.get().get(Freecam.class);
            tunneler = Modules.get().get(AutoTunneler.class);
            setting(raid, "follow-player", "true");
            setting(raid, "enable-freecam", "true");
            setting(raid, "scan-cleared-areas", "false");
            setting(raid, "hide-terrain-clues", "false");
            setting(tunneler, "length", "6");
            setting(tunneler, "detour-width", "0");
            setting(tunneler, "preview-only", "false");
            mc.player.setYRot(0);
            mc.player.setXRot(0);
            raid.enable();
            tunneler.enable();
            phase = 4;
            return;
        }
        if (phase == 4) {
            check(raid.isActive() && camera.isActive() && tunneler.isActive(), "raid and tunneler must stay active");
            if (mc.player.input == null || !mc.player.input.keyPresses.shift() || field("origin") == null) return;
            offset = new Vec3(camera.pos.x - mc.player.getX(), camera.pos.y - mc.player.getY(), camera.pos.z - mc.player.getZ());
            click = new BlockHitResult(Vec3.atCenterOf(chest).add(-0.5, 0, 0), Direction.WEST, chest, false);
            mc.hitResult = click;
            check(tunneler.yieldToRaidUse(), "sneaking block use should be deferred");
            check(!mc.options.keyUse.isDown(), "quick click should already be released");
            phase = 3;
            return;
        }
        if (phase == 3) {
            if (mc.gui.screen() == null) return;
            check(mc.gui.screen() instanceof ContainerScreen, "the deferred use must open the chest");
            check(pauseChecks >= 1 && tunneler.isActive(), "deferred click must pause active tunneling");
            mc.player.closeContainer();
            mc.gui.setScreen(null);
            phase = 6;
            return;
        }
        if (phase == 6) {
            check(tunneler.isActive() && mc.gui.screen() == null, "tunnel should resume after closing the chest");
            if (mc.player.input == null || !mc.player.input.keyPresses.shift()) return;
            BlockPos floor = mc.player.blockPosition().below();
            click = new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false);
            mc.hitResult = click;
            check(tunneler.yieldToRaidUse(), "ordinary block use should be deferred while sneaking");
            phase = 7;
            return;
        }
        if (phase == 7) {
            check(mc.gui.screen() == null && tunneler.isActive(), "ordinary block use should not open a screen or stop tunneling");
            check(++noScreenTicks <= 20, "a use without a screen must not pause indefinitely");
            if (field("pendingRaidUse") != null || (int) field("raidUseSettleTicks") != 0
                || "Paused: using item".equals(tunneler.getInfoString())) return;
            check(noScreenTicks >= 2, "ordinary block use should release sneak before resuming");
            MeteorClient.LOG.info("RAID_TUNNEL_NO_SCREEN_PASS: brief use resumes without a screen");
            phase = 5;
            return;
        }
        if (phase == 5) {
            check(tunneler.isActive() || mc.player.getZ() >= origin.getZ() + 2, "tunneler stopped before advancing");
            if (mc.player.getZ() < origin.getZ() + 1.5) return;
            var current = new Vec3(camera.pos.x - mc.player.getX(), camera.pos.y - mc.player.getY(), camera.pos.z - mc.player.getZ());
            check(current.distanceTo(offset) < 0.2, "raid camera must follow body movement while retaining its offset");
            check(mc.level.getBlockState(origin.offset(0, 1, 1)).isAir(), "the tunnel face must be mined");
            MeteorClient.LOG.info("RAID_TUNNEL_LIVE_PASS: quick use paused and resumed; camera followed mined tunnel");
            tunneler.disable();
            raid.disable();
            checkHiddenTerrainClues();
            phase = 99;
            mc.stop();
        }
    }

    private void checkHiddenTerrainClues() {
        var modules = Modules.get();
        var storage = modules.get(StorageESP.class);
        var insights = modules.get(ChunkInsights.class);
        var cleared = modules.get(ClearedAreas.class);
        storage.enable();
        insights.enable();
        cleared.enable();
        setting(insights, "base-leads", "false");
        setting(raid, "hide-terrain-clues", "true");
        raid.enable();
        check(raid.isActive() && camera.isActive() && storage.isActive(), "hiding terrain clues should keep Freecam and Storage ESP active");
        check(!cleared.isActive() && !insights.isActive(), "previously enabled terrain clues should be suppressed");
        check(!insights.settings.get("base-leads", Boolean.class).get(), "the base leads setting should be unchanged");
        raid.disable();
        check(!camera.isActive() && storage.isActive() && cleared.isActive() && insights.isActive(),
            "closing Raid View should restore the previous module states");
        storage.disable();
        insights.disable();
        cleared.disable();
        setting(raid, "hide-terrain-clues", "false");
        MeteorClient.LOG.info("RAID_HIDE_TERRAIN_PASS: terrain clues suppressed; storage stays on; previous module states restored");
    }

    private Object field(String name) throws ReflectiveOperationException {
        var field = AutoTunneler.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(tunneler);
    }

    private static void setting(Module module, String name, String value) {
        var setting = module.settings.get(name);
        check(setting != null && setting.parse(value), "invalid setting " + name);
    }

    private void fail(Throwable error) {
        MeteorClient.LOG.error("RAID_TUNNEL_LIVE_FAIL phase={} reason={}", phase, error.toString());
        phase = 99;
        MeteorClient.mc.stop();
    }

    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
