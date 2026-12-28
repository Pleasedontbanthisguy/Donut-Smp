/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.movement;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class ScaffoldNaturalAimTest {
    public static void main(String[] args) {
        check(ScaffoldNaturalAim.yawStep(179, -179, 12) == 181, "yaw takes the short path across the wrap");
        check(ScaffoldNaturalAim.yawStep(0, 90, 12) == 12, "yaw turn is bounded");
        check(ScaffoldNaturalAim.yawStep(0, -90, 12) == -12, "negative yaw turn is bounded");
        check(ScaffoldNaturalAim.steeringYaw(180, 0, 12, true) == 180, "preview cannot redirect held movement keys");
        check(ScaffoldNaturalAim.steeringYaw(180, 0, 12, false) == ScaffoldNaturalAim.yawStep(180, 0, 12), "normal aiming retains bounded yaw turns");
        check(ScaffoldNaturalAim.pitchStep(0, 60, 12) == 12, "pitch turn is bounded");
        check(ScaffoldNaturalAim.pitchStep(89, 100, 12) == 90, "pitch stays within Minecraft's range");

        BlockPos support = new BlockPos(-1, 70, 16);
        BlockPos target = support.south();
        Vec3 point = new Vec3(-0.5, 70.5, 17);
        var hit = new BlockHitResult(point, Direction.SOUTH, support, false);
        check(ScaffoldNaturalAim.matches(target, hit), "the hit face must place into the selected target");
        check(!ScaffoldNaturalAim.matches(support.east(), hit), "a hit placing elsewhere must be rejected");
        check(!ScaffoldNaturalAim.matches(target, BlockHitResult.miss(point, Direction.SOUTH, support)), "a missed ray cannot place");
        check(!ScaffoldNaturalAim.matches(target, null), "a missing hit cannot place");

        var top = new BlockHitResult(new Vec3(-0.5, 71, 16.5), Direction.UP, support, false);
        check(ScaffoldNaturalAim.canAim(target, support, Direction.SOUTH, support, top), "the visible top of the current support can be used for early aiming");
        check(!ScaffoldNaturalAim.matches(target, top), "early aiming at the top must never count as a valid placement hit");
        check(!ScaffoldNaturalAim.canAim(target, support, Direction.SOUTH, null, top), "ordinary targeting still requires the exact placement face");
        check(!ScaffoldNaturalAim.canAim(target, support, Direction.SOUTH, support.east(), top), "other supports cannot permit early aiming");
        check(!ScaffoldNaturalAim.canAim(support.below(), support, Direction.DOWN, support, top), "early aiming cannot select a vertical support face");
        check(!ScaffoldNaturalAim.canAim(target, support, Direction.SOUTH, support, BlockHitResult.miss(point, Direction.UP, support)), "a missed ray cannot enable early aiming");
        check(ScaffoldNaturalAim.canAim(target, support, Direction.SOUTH, null, hit), "a genuine matching face remains valid without preview");

        visibleFaceSamples();

        Vec3 origin = new Vec3(-0.5, 80, 0.5);
        Vec3 forward = ScaffoldNaturalAim.lookahead(origin, Vec3.ZERO, 0, 1, 0.65);
        close(forward.z, 1.15, "stationary start predicts forward input");
        close(forward.x, origin.x, "forward preview does not drift sideways");
        Vec3 diagonal = ScaffoldNaturalAim.lookahead(origin, Vec3.ZERO, 1, 1, 1);
        close(Math.hypot(diagonal.x - origin.x, diagonal.z - origin.z), 1, "diagonal preview is normalized");
        Vec3 reversal = ScaffoldNaturalAim.lookahead(origin, new Vec3(0, 0, -0.2), 0, 1, 0.65);
        check(reversal.z > origin.z, "reversing input takes priority over old velocity");
        Vec3 drift = ScaffoldNaturalAim.lookahead(origin, new Vec3(0.06, 0, 0.2), 0, 1, 0.65);
        check(drift.x > origin.x && drift.z > origin.z, "aligned travel follows actual movement");
        check(ScaffoldNaturalAim.lookahead(origin, new Vec3(0, 0, 1), 0, 0, 0.65).equals(origin), "coasting without input does not trigger preview");
        check(ScaffoldNaturalAim.lookahead(origin, Vec3.ZERO, 0, 1, 0).equals(origin), "zero disables preview");
        check(ScaffoldNaturalAim.lookahead(origin, Vec3.ZERO, Double.NaN, 1, 1).equals(origin), "invalid input is ignored");
        close(ScaffoldNaturalAim.lookahead(origin, Vec3.ZERO, 0, 1, 50).z, 1.5, "preview cannot extend beyond one block");
    }

    private static void visibleFaceSamples() {
        BlockPos support = BlockPos.ZERO;
        VoxelShape fullBlock = Shapes.block();
        for (Direction face : Direction.values()) {
            Vec3 eye = Vec3.atCenterOf(support).add(face.getStepX() * 3, face.getStepY() * 3, face.getStepZ() * 3);
            Vec3 aim = ScaffoldNaturalAim.visibleAim(support.relative(face), support, face, null, eye, 25,
                point -> fullBlock.clip(eye, point, support), point -> eye.distanceToSqr(point));
            check(aim != null, "an unobstructed full face is visible: " + face);
            close(aim.distanceToSqr(Vec3.atCenterOf(support)), 0.499 * 0.499, "center remains the first choice");
        }

        Vec3 eye = new Vec3(0.5, 0.5, 3);
        BlockPos target = support.south();
        BlockPos obstructionPos = new BlockPos(0, 0, 2);
        VoxelShape obstruction = Shapes.box(0.4, 0, 0, 0.6, 1, 0.2);
        var obscured = ScaffoldNaturalAim.visibleAim(target, support, Direction.SOUTH, null, eye, 25, point -> {
            BlockHitResult blockHit = fullBlock.clip(eye, point, support);
            BlockHitResult obstructionHit = obstruction.clip(eye, point, obstructionPos);
            if (obstructionHit != null && (blockHit == null || eye.distanceToSqr(obstructionHit.getLocation()) < eye.distanceToSqr(blockHit.getLocation()))) return obstructionHit;
            return blockHit;
        }, point -> Math.abs(point.x - 0.8) + Math.abs(point.y - 0.5));
        check(obscured != null && obscured.x > 0.5, "an exposed edge is selected when the center is obstructed");

        VoxelShape partial = Shapes.box(0, 0, 0, 1, 0.4, 1);
        Vec3 partialAim = ScaffoldNaturalAim.visibleAim(target, support, Direction.SOUTH, null, eye, 25,
            point -> partial.clip(eye, point, support), point -> eye.distanceToSqr(point));
        check(partialAim != null && partialAim.y < 0.4, "an exposed lower face can be targeted");
        check(ScaffoldNaturalAim.visibleAim(target, support, Direction.SOUTH, null, eye, 1,
            point -> fullBlock.clip(eye, point, support), point -> 0) == null, "hits beyond reach are rejected");
        check(ScaffoldNaturalAim.visibleAim(target, support, Direction.SOUTH, null, eye, 25,
            point -> null, point -> 0) == null, "fully blocked faces are rejected");
        check(ScaffoldNaturalAim.visibleAim(target, support, Direction.NORTH, null, eye, 25,
            point -> fullBlock.clip(eye, point, support), point -> 0) == null, "the wrong hit face cannot be selected");
    }

    private static void close(double actual, double expected, String message) {
        check(Math.abs(actual - expected) < 1e-9, message);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
