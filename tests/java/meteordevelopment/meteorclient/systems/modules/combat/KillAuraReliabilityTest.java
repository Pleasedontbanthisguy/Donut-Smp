/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

import java.util.Random;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class KillAuraReliabilityTest {
    public static void main(String[] args) {
        gradualTurns();
        wrappingAndInvalidInput();
        hitboxAlignment();
        exposedSides();
        earlyHitboxAlignment();
        randomizedConvergence();
        easedTurns();
        cooldownAndTimeUpdates();
    }

    private static void exposedSides() {
        AABB box = new AABB(-0.3, 0, 3, 0.3, 2, 3.6);
        int[] checks = {0};
        Vec3 side = KillAuraAim.visibleSide(box, point -> {
            checks[0]++;
            return point.x > 0.2;
        });
        check(side != null && side.x > 0.2 && side.x < box.maxX && side.y == 1 && side.z == 3.3,
            "an exposed side yields a point inside the observed hitbox");
        check(checks[0] == 2, "the search stops when it finds a visible side");
        checks[0] = 0;
        check(KillAuraAim.visibleSide(box, point -> { checks[0]++; return false; }) == null && checks[0] == 4,
            "a fully hidden target has no side aim and uses a bounded search");
        check(KillAuraAim.visibleSide(new AABB(0, 0, 0, 0, 1, 1), point -> true) == null,
            "degenerate hitboxes cannot produce an aim point");
    }

    private static void hitboxAlignment() {
        Vec3 eye = new Vec3(0, 1, 0);
        AABB box = new AABB(-0.3, 0, 3, 0.3, 2, 3.6);
        check(KillAuraAim.hitsBox(0, 0, eye, box), "centered rotation intersects the observed hitbox");
        check(KillAuraAim.hitsBox(-4, 0, eye, box), "a rotation can intersect without aiming at the center");
        AABB moved = box.move(0.2, 0, 0);
        double movedYaw = Math.toDegrees(Math.atan2(moved.getCenter().x - eye.x, moved.getCenter().z - eye.z));
        check(movedYaw > 2 && KillAuraAim.hitsBox(0, 0, eye, moved),
            "center can move more than two degrees while the queued ray still crosses the hitbox");
        check(!KillAuraAim.hitsBox(0, 0, eye, box.move(1, 0, 0)), "a target moving off the queued ray cancels the hit");
        check(!KillAuraAim.hitsBox(180, 0, eye, box), "a hitbox behind the player cannot be hit");
        check(KillAuraAim.hitsBox(180, 0, eye, new AABB(-1, 0, -1, 1, 2, 1)), "an eye inside the hitbox is accepted");
        check(!KillAuraAim.hitsBox(2, 0, eye, new AABB(-0.05, 0.9, 4, 0.05, 1.1, 4.1)),
            "a small angular error can still miss a narrow hitbox");
        check(!KillAuraAim.hitsBox(Float.NaN, 0, eye, box), "invalid rotations cannot be used to attack");
        check(!KillAuraAim.hitsBox(0, 0, new Vec3(Double.NaN, 1, 0), box), "invalid eye positions cannot be used to attack");
    }

    private static void earlyHitboxAlignment() {
        Vec3 eye = new Vec3(0, 1, 0);
        AABB box = new AABB(-0.3, 0, 3, 0.3, 2, 3.6);
        var edge = new KillAuraAim.Step(-4, 0, false);
        check(!KillAuraAim.canAttack(edge, false, eye, box), "existing smooth mode waits for the center");
        check(KillAuraAim.canAttack(edge, true, eye, box), "optional hitbox aim can attack while the ray intersects");
        check(!KillAuraAim.canAttack(edge, true, eye, box.move(1, 0, 0)), "a missed hitbox cannot trigger an attack");
        check(KillAuraAim.canAttack(new KillAuraAim.Step(0, 0, true), false, eye, box), "center alignment still works");
        check(!KillAuraAim.canAttack(null, true, eye, box), "unavailable aim cannot trigger an attack");
        check(!KillAuraAim.canAttack(edge, true, new Vec3(Double.NaN, 0, 0), box), "invalid eye cannot trigger early aim");
    }

    private static void gradualTurns() {
        var first = KillAuraAim.step(0, 0, 80, -30, 25);
        check(first != null && first.yaw() == 25 && first.pitch() == -25 && !first.aligned(),
            "large turns advance on each axis without attacking immediately");
        var second = KillAuraAim.step(first.yaw(), first.pitch(), 80, -30, 25);
        check(second.yaw() == 50 && second.pitch() == -30 && !second.aligned(), "pitch stops at its target");
        var third = KillAuraAim.step(second.yaw(), second.pitch(), 80, -30, 25);
        var fourth = KillAuraAim.step(third.yaw(), third.pitch(), 80, -30, 25);
        check(fourth.aligned() && fourth.yaw() == 80 && fourth.pitch() == -30, "final step reaches the target");
        check(KillAuraAim.step(80, -30, 81.5f, -31, 2).aligned(), "small target movement fits in the next step");
        check(!KillAuraAim.step(80, -30, 83, -30, 2).aligned(), "larger target movement requires another turn");
    }

    private static void wrappingAndInvalidInput() {
        var across = KillAuraAim.step(179, 0, -179, 0, 5);
        check(across != null && across.aligned() && across.yaw() == 181, "turns across the shortest side of the yaw seam");
        check(KillAuraAim.step(181, 0, -179, 0, 1).aligned(), "equivalent wrapped rotations align");
        var pitch = KillAuraAim.step(0, 100, 0, -100, 30);
        check(pitch != null && pitch.pitch() == 60, "pitch is clamped before stepping");
        check(KillAuraAim.step(Float.NaN, 0, 0, 0, 5) == null, "rejects non-finite yaw");
        check(KillAuraAim.step(0, 0, 0, 0, 0) == null, "rejects zero turn rate");
        check(KillAuraAim.step(-Float.MAX_VALUE, 0, Float.MAX_VALUE, 0, 5) == null, "rejects overflowed rotation differences");
        check(KillAuraAim.step(0, 0, Float.POSITIVE_INFINITY, 0, 2) == null, "invalid target cannot be tracked");
    }

    private static void randomizedConvergence() {
        var random = new Random(41);
        for (int i = 0; i < 2000; i++) {
            float yaw = random.nextInt(720) - 360, pitch = random.nextInt(181) - 90;
            float targetYaw = random.nextInt(720) - 360, targetPitch = random.nextInt(181) - 90;
            float limit = random.nextInt(30) + 1;
            boolean reached = false;
            for (int tick = 0; tick < 400; tick++) {
                var step = KillAuraAim.step(yaw, pitch, targetYaw, targetPitch, limit);
                check(step != null && Math.abs(step.yaw() - yaw) <= limit + 0.001f
                    && Math.abs(step.pitch() - pitch) <= limit + 0.001f, "each axis respects its limit");
                yaw = step.yaw();
                pitch = step.pitch();
                if (step.aligned()) {
                    check(KillAuraAim.step(yaw, pitch, targetYaw, targetPitch, 0.01f).aligned(), "completed turns reach the target");
                    reached = true;
                    break;
                }
            }
            check(reached, "a stationary target is reached in bounded time");
        }
    }

    private static void easedTurns() {
        var original = KillAuraAim.step(0, 0, 20, 10, 35);
        var full = KillAuraAim.step(0, 0, 20, 10, 35, 1);
        var eased = KillAuraAim.step(0, 0, 20, 10, 35, 0.4f);
        check(original.equals(full) && original.aligned(), "100 percent easing preserves the original step");
        check(eased != null && !eased.aligned() && eased.yaw() == 8 && eased.pitch() == 4,
            "lower easing slows each axis near the target");
        var wrap = KillAuraAim.step(179, 0, -179, 0, 35, 0.4f);
        check(wrap != null && wrap.yaw() > 179 && wrap.yaw() < 181, "easing follows the short turn across the yaw seam");
        check(KillAuraAim.step(0, 0, 0, 0, 5, Float.NaN) == null, "non-finite easing is rejected");
        check(KillAuraAim.step(0, 0, 0, 0, 5, 0) == null, "zero easing cannot stall the aim");
        check(KillAuraAim.step(0, 0, 0, 0, 5, 1.1f) == null, "easing above the supported range is rejected");
        float yaw = 0;
        float pitch = 0;
        boolean aligned = false;
        for (int tick = 0; tick < 100; tick++) {
            var step = KillAuraAim.step(yaw, pitch, 87, -32, 12, 0.1f);
            check(step != null && Math.abs(step.yaw() - yaw) <= 12.001f
                && Math.abs(step.pitch() - pitch) <= 12.001f, "eased turns respect the speed limit");
            yaw = step.yaw();
            pitch = step.pitch();
            if (step.aligned()) {
                aligned = true;
                break;
            }
        }
        check(aligned && Math.abs(yaw - 87) < 0.001f && Math.abs(pitch + 32) < 0.001f,
            "the minimum step lets easing converge exactly rather than stalling");
    }

    private static void cooldownAndTimeUpdates() {
        check(KillAuraTiming.tickScale(true, 20) == 1 && KillAuraTiming.tickScale(true, 10) == 2,
            "slow server ticks lengthen custom cooldowns");
        check(KillAuraTiming.tickScale(false, 10) == 1, "disabled sync preserves normal timing");
        check(KillAuraTiming.tickScale(true, Float.NaN) == 1 && KillAuraTiming.tickScale(true, 0) == 1,
            "missing tick estimates do not prevent attacks");
        float normal = KillAuraTiming.chargeOffset(true, 20, 12);
        float slow = KillAuraTiming.chargeOffset(true, 10, 12);
        check((11 + normal) / 12 < 1 && (12 + normal) / 12 >= 1, "normal attack period is unchanged");
        check((23 + slow) / 12 < 1 && (24 + slow) / 12 >= 1, "half-speed server needs twice as many client ticks");
        check(KillAuraTiming.chargeOffset(true, Float.NaN, 12) == 0.5f, "unknown server rate uses vanilla timing");
        check(!KillAuraTiming.waitingForTimeUpdate(true, 1.2f, 2.5), "ordinary packet intervals do not pause");
        check(KillAuraTiming.waitingForTimeUpdate(true, 2.5f, 2.5), "stalled updates pause at the configured boundary");
        check(!KillAuraTiming.waitingForTimeUpdate(false, 10, 2.5), "disabled lag pause stays disabled");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
