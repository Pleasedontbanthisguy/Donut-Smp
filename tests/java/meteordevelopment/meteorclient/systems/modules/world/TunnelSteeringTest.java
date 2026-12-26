package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.player.Input;

public final class TunnelSteeringTest {
    public static void main(String[] args) {
        check(TunnelSteering.yawStep(179, -179, 12) == 181, "turn across the yaw wrap by two degrees");
        check(TunnelSteering.yawStep(0, 90, 12) == 12, "yaw turns are bounded");
        check(TunnelSteering.yawStep(0, -90, 12) == -12, "negative yaw turns are bounded");
        check(TunnelSteering.pitchStep(0, 60, 12) == 12, "pitch turns are bounded");
        check(TunnelSteering.pitchStep(89, 100, 12) == 90, "pitch stays in the valid range");
        check(TunnelSteering.yawAligned(181, -179, 0.5f), "equivalent wrapped angles are aligned");
        check(!TunnelSteering.yawAligned(0, 6, 5), "walking waits for a large turn");

        Input cameraSprint = new Input(false, false, false, false, false, false, true);
        check(!AutoTunneler.movementInterrupts(cameraSprint, true), "raid camera sprint does not stop the body");
        check(AutoTunneler.movementInterrupts(cameraSprint, false), "body sprint still interrupts tunneling");
        check(AutoTunneler.movementInterrupts(new Input(true, false, false, false, false, false, true), true),
            "actual body movement still interrupts tunneling in raid view");

        Vec3 eye = new Vec3(0.5, 81.62, 0.5);
        Vec3 head = TunnelSteering.aimPoint(new BlockPos(0, 81, 1), eye);
        Vec3 foot = TunnelSteering.aimPoint(new BlockPos(0, 80, 1), eye);
        check(Math.abs(head.y - eye.y) < 1e-9, "head target stays at eye height");
        check(Math.abs(foot.y - 80.9) < 1e-9, "foot target stays inside the top of the block");
        check(foot.x == 0.5 && foot.z == 1.5, "the aim remains inside the intended block");
        waitingAimSafety();
    }

    private static void waitingAimSafety() {
        var face = new BlockPos(0, 80, 1);
        var pendingHead = face.above();
        check(face.equals(TunnelSteering.waitingTarget(pendingHead, face, TunnelSafety.Check.MineFeet, false, false)),
            "while waiting on the head, pre-aim can select the remaining foot block");
        check(pendingHead.equals(TunnelSteering.waitingTarget(face, face, TunnelSafety.Check.MineHead, false, false)),
            "a replacement head can be selected while waiting on the foot block");
        check(TunnelSteering.waitingTarget(pendingHead, face, TunnelSafety.Check.MineHead, false, false) == null,
            "the unconfirmed block is never selected again");
        check(TunnelSteering.waitingTarget(face.east(), face, TunnelSafety.Check.MineFeet, false, false) == null,
            "a side-wall break cannot steer toward an unrelated face");
        check(TunnelSteering.waitingTarget(pendingHead, face, TunnelSafety.Check.MineFeet, true, false) == null,
            "recovery retains control of its own target");
        check(TunnelSteering.waitingTarget(pendingHead, face, TunnelSafety.Check.MineFeet, false, true) == null,
            "a diamond pause avoids pre-aiming");
        for (var unsafe : new TunnelSafety.Check[] {TunnelSafety.Check.Clear, TunnelSafety.Check.Unknown, TunnelSafety.Check.Unloaded,
            TunnelSafety.Check.Fluid, TunnelSafety.Check.NoFloor, TunnelSafety.Check.FallingBlocks, TunnelSafety.Check.Obstructed}) {
            check(TunnelSteering.waitingTarget(pendingHead, face, unsafe, false, false) == null,
                "no pending aim for " + unsafe);
        }
        check(TunnelSteering.waitingTarget(null, face, TunnelSafety.Check.MineFeet, false, false) == null
            && TunnelSteering.waitingTarget(pendingHead, null, TunnelSafety.Check.MineFeet, false, false) == null,
            "missing targets cannot be pre-aimed");

        var confirmation = new TunnelBreakConfirmation(20);
        confirmation.begin(pendingHead);
        confirmation.predictedAir();
        float preparedPitch = 0;
        Vec3 eye = new Vec3(0.5, 81.62, 0.5);
        Vec3 delta = TunnelSteering.aimPoint(face, eye).subtract(eye);
        float targetPitch = (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()));
        for (int tick = 0; tick < 8; tick++) {
            check(confirmation.tick(true) == TunnelBreakConfirmation.Result.Waiting,
                "pre-aim must not turn a local prediction into server confirmation");
            check(face.equals(TunnelSteering.waitingTarget(pendingHead, face, TunnelSafety.Check.MineFeet, false, false)),
                "the other block remains the safe prospective target");
            preparedPitch = TunnelSteering.pitchStep(preparedPitch, targetPitch, 12);
        }
        check(Math.abs(preparedPitch - targetPitch) <= 0.5f && Math.abs(targetPitch) > 12,
            "waiting time can cover a turn that otherwise takes several ticks");
        confirmation.observe(pendingHead, true);
        check(confirmation.tick(true) == TunnelBreakConfirmation.Result.Confirmed,
            "only the matching server report permits progress");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
