/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.movement;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.function.Function;
import java.util.function.ToDoubleFunction;

/** Small, bounded camera movements and a check against the actual selected block face. */
final class ScaffoldNaturalAim {
    private static final double[] FACE_OFFSETS = {0.5, 0.2, 0.8};

    /** Try the center first, then a small inset grid if the center is not visible. */
    static Vec3 visibleAim(BlockPos target, BlockPos support, Direction face, BlockPos previewFloor,
                           Vec3 eye, double reachSquared, Function<Vec3, BlockHitResult> clip,
                           ToDoubleFunction<Vec3> turn) {
        Vec3 best = null;
        double bestTurn = Double.POSITIVE_INFINITY;
        for (double u : FACE_OFFSETS) {
            for (double v : FACE_OFFSETS) {
                Vec3 aim = facePoint(support, face, u, v);
                if (previewFloor != null && eye.distanceToSqr(aim) > reachSquared) continue;
                BlockHitResult hit = clip.apply(aim);
                if (!canAim(target, support, face, previewFloor, hit)
                    || eye.distanceToSqr(hit.getLocation()) > reachSquared) continue;
                // Preserve the original center-first behavior whenever it works.
                if (u == 0.5 && v == 0.5) return aim;
                double candidateTurn = turn.applyAsDouble(aim);
                if (candidateTurn < bestTurn) {
                    bestTurn = candidateTurn;
                    best = aim;
                }
            }
        }
        return best;
    }

    private static Vec3 facePoint(BlockPos support, Direction face, double u, double v) {
        double normal = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 0.999 : 0.001;
        return switch (face.getAxis()) {
            case X -> new Vec3(support.getX() + normal, support.getY() + u, support.getZ() + v);
            case Y -> new Vec3(support.getX() + u, support.getY() + normal, support.getZ() + v);
            case Z -> new Vec3(support.getX() + u, support.getY() + v, support.getZ() + normal);
        };
    }

    static float yawStep(float current, float desired, float maximum) {
        return current + Math.clamp(Mth.wrapDegrees(desired - current), -maximum, maximum);
    }

    static float steeringYaw(float current, float desired, float maximum, boolean preview) {
        // Turning horizontally before reaching the edge would redirect held movement keys.
        return preview ? current : yawStep(current, desired, maximum);
    }

    static float pitchStep(float current, float desired, float maximum) {
        return Math.clamp(current + Math.clamp(desired - current, -maximum, maximum), -90, 90);
    }

    static boolean matches(BlockPos target, BlockHitResult hit) {
        return target != null && hit != null && hit.getType() == HitResult.Type.BLOCK
            && hit.getBlockPos().relative(hit.getDirection()).equals(target);
    }

    static Vec3 lookahead(Vec3 position, Vec3 velocity, double intentX, double intentZ, double distance) {
        if (!Double.isFinite(intentX) || !Double.isFinite(intentZ) || !Double.isFinite(distance) || distance <= 0) return position;
        double intentLength = Math.hypot(intentX, intentZ);
        if (intentLength < 1e-6) return position;
        double x = intentX / intentLength, z = intentZ / intentLength;
        double speed = Math.hypot(velocity.x, velocity.z);
        // Follow actual travel when it agrees with input; a reversal follows the new input instead.
        if (Double.isFinite(speed) && speed > 1e-6 && (velocity.x * x + velocity.z * z) / speed >= 0.8) {
            x = velocity.x / speed;
            z = velocity.z / speed;
        }
        double length = Math.min(distance, 1);
        return position.add(x * length, 0, z * length);
    }

    static boolean canAim(BlockPos target, BlockPos support, Direction face, BlockPos previewFloor, BlockHitResult hit) {
        if (hit == null || hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(support)) return false;
        if (matches(target, hit) && hit.getDirection() == face) return true;
        // From behind an edge the support's top can be visible before its side. This
        // permits turning only; the placement path still requires the exact hit face.
        return previewFloor != null && support.equals(previewFloor) && face.getAxis().isHorizontal()
            && support.relative(face).equals(target) && hit.getDirection() == Direction.UP;
    }

    private ScaffoldNaturalAim() {}
}
