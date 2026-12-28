/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.PlayerUtils;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Exercises side visibility against collision shapes in a disposable integrated world. */
public final class KillAuraSideAimProbe {
    private int phase, ticks, wait;
    private BlockPos base;
    private LivingEntity target;
    private KillAura aura;
    private KillAuraDiagnostics diagnostics;
    private long sent;

    public static void install() {
        var probe = new KillAuraSideAimProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
    }

    private void tick() {
        if (phase == 99) return;
        try {
            runTick();
        } catch (Throwable error) {
            MeteorClient.LOG.error("KILL_AURA_SIDE_FAIL phase={} reason={}", phase, error.toString());
            phase = 99;
            MeteorClient.mc.stop();
        }
    }

    private void runTick() throws ReflectiveOperationException {
        if (++ticks > 2000) throw new AssertionError("fixture timeout");
        var mc = MeteorClient.mc;
        if (phase == 0) {
            if (mc.gui.screen() == null || mc.gui.overlay() != null) return;
            var settings = new LevelSettings("Kill Aura side aim", GameType.CREATIVE,
                LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("aura-side-" + System.nanoTime(), settings,
                WorldOptions.testWorldWithRandomSeed(), WorldPresets::createTestWorldDimensions, mc.gui.screen());
            phase++;
            return;
        }
        var server = mc.getSingleplayerServer();
        if (mc.player == null || mc.level == null || server == null || mc.gui.screen() != null) return;
        if (phase == 1) {
            check(!server.isPublished(), "private integrated server required");
            if (!mc.player.onGround()) return;
            List.copyOf(Modules.get().getActive()).forEach(Module::disable);
            aura = Modules.get().get(KillAura.class);
            base = mc.player.blockPosition();
            command("tp @s " + (base.getX() + 0.5) + " " + base.getY() + " " + (base.getZ() + 0.5));
            phase++;
            return;
        }
        if (phase == 2) {
            if (Math.abs(mc.player.getX() - (base.getX() + 0.5)) > 0.01
                || Math.abs(mc.player.getZ() - (base.getZ() + 0.5)) > 0.01) return;
            setting("entities", "minecraft:cow");
            setting("range", "6");
            setting("walls-range", "0");
            setting("attack-when-holding", "All");
            setting("auto-switch", "false");
            setting("require-clear-crosshair", "false");
            setting("rotate", "Always");
            setting("only-on-click", "false");
            setting("only-on-look", "false");
            setting("pause-on-use", "false");
            setting("pause-on-lag", "false");
            setting("pause-on-CA", "false");
            setting("TPS-sync", "false");
            setting("custom-delay", "true");
            setting("hit-delay", "2");
            setting("natural-pacing", "false");
            command("setblock " + pos(base.offset(0, 0, 2)) + " minecraft:oak_fence");
            command("setblock " + pos(base.offset(0, 1, 2)) + " minecraft:oak_fence");
            command("summon minecraft:cow " + (base.getX() + 0.5) + " " + base.getY() + " "
                + (base.getZ() + 3.5) + " {NoAI:1b,Tags:[\"aura_side\"]}");
            var field = KillAura.class.getDeclaredField("diagnostics");
            field.setAccessible(true);
            diagnostics = (KillAuraDiagnostics) field.get(aura);
            phase++;
            return;
        }
        if (phase == 3) {
            if (!mc.level.getBlockState(base.offset(0, 0, 2)).is(Blocks.OAK_FENCE)
                || !mc.level.getBlockState(base.offset(0, 1, 2)).is(Blocks.OAK_FENCE)) return;
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (entity.getType() == EntityTypes.COW && entity instanceof LivingEntity living
                    && Math.abs(entity.getZ() - (base.getZ() + 3.5)) < 0.1) target = living;
            }
            if (target == null) return;
            var body = target.getBoundingBox().getCenter();
            check(!PlayerUtils.canSeeEntity(target) && !clear(body), "center, eye and feet must be blocked");
            var eligible = KillAura.class.getDeclaredMethod("entityCheck", Entity.class);
            eligible.setAccessible(true);
            check((boolean) eligible.invoke(aura, target), "visible side must be an eligible target");
            var aim = KillAura.class.getDeclaredMethod("attackAimPoint", Entity.class);
            aim.setAccessible(true);
            Vec3 point = (Vec3) aim.invoke(aura, target);
            check(target.getBoundingBox().contains(point) && clear(point) && Math.abs(point.x - body.x) > 0.1,
                "aim must be on the visible side of the hitbox");
            aura.enable();
            phase++;
            return;
        }
        if (phase == 4) {
            if (diagnostics.sent() == 0 || target.getHealth() >= target.getMaxHealth()) return;
            command("setblock " + pos(base.offset(0, 0, 2)) + " minecraft:stone");
            command("setblock " + pos(base.offset(0, 1, 2)) + " minecraft:stone");
            phase++;
            return;
        }
        if (phase == 5) {
            if (!mc.level.getBlockState(base.offset(0, 0, 2)).is(Blocks.STONE)
                || !mc.level.getBlockState(base.offset(0, 1, 2)).is(Blocks.STONE)) return;
            if (++wait == 1) sent = diagnostics.sent();
            if (wait < 8) return;
            check(diagnostics.sent() == sent && aura.getTarget() == null, "fully blocked target must remain excluded");
            MeteorClient.LOG.info("KILL_AURA_SIDE_PASS: visible side damaged; fully blocked target excluded");
            aura.disable();
            phase = 99;
            mc.stop();
        }
    }

    private boolean clear(Vec3 point) {
        var mc = MeteorClient.mc;
        return mc.level.clip(new ClipContext(mc.player.getEyePosition(), point, ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.MISS;
    }

    private void setting(String name, String value) {
        var setting = aura.settings.get(name);
        check(setting != null && setting.parse(value), "invalid setting " + name);
    }

    private void command(String value) { MeteorClient.mc.getConnection().sendCommand(value); }
    private static String pos(BlockPos p) { return p.getX() + " " + p.getY() + " " + p.getZ(); }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
