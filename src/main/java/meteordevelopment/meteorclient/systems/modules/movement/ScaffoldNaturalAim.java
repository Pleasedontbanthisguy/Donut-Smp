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

/** Small, bounded camera movements and a check against the actual selected block face. */
final class ScaffoldNaturalAim {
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
