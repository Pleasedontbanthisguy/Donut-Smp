/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.function.Predicate;

/** Small, deterministic rotation steps for a single observed target. */
final class KillAuraAim {
    private KillAuraAim() {}

    record Step(float yaw, float pitch, boolean aligned) {}

    static Step step(float currentYaw, float currentPitch, float targetYaw, float targetPitch, float limit) {
        return step(currentYaw, currentPitch, targetYaw, targetPitch, limit, 1);
    }

    static Step step(float currentYaw, float currentPitch, float targetYaw, float targetPitch, float limit, float ease) {
        if (!Float.isFinite(currentYaw) || !Float.isFinite(currentPitch) || !Float.isFinite(targetYaw)
            || !Float.isFinite(targetPitch) || !Float.isFinite(limit) || limit <= 0
            || !Float.isFinite(ease) || ease <= 0 || ease > 1) return null;
        float yawDifference = wrap(targetYaw - currentYaw);
        float pitchDifference = Math.clamp(targetPitch, -90, 90) - Math.clamp(currentPitch, -90, 90);
        if (!Float.isFinite(yawDifference)) return null;
        float yawLimit = axisLimit(yawDifference, limit, ease);
        float pitchLimit = axisLimit(pitchDifference, limit, ease);
        float yaw = currentYaw + Math.clamp(yawDifference, -yawLimit, yawLimit);
        float pitch = Math.clamp(currentPitch, -90, 90) + Math.clamp(pitchDifference, -pitchLimit, pitchLimit);
        return new Step(yaw, pitch, Math.abs(yawDifference) <= yawLimit && Math.abs(pitchDifference) <= pitchLimit);
    }

    private static float axisLimit(float difference, float limit, float ease) {
        return Math.min(limit, Math.max(Math.min(0.5f, limit), Math.abs(difference) * ease));
    }

    static boolean canAttack(Step step, boolean useHitbox, Vec3 eye, AABB box) {
        return step != null && (step.aligned() || useHitbox && hitsBox(step.yaw(), step.pitch(), eye, box));
    }

    /** Tries four points just inside the sides of an observed hitbox. */
    static Vec3 visibleSide(AABB box, Predicate<Vec3> visible) {
        if (box == null || visible == null || !Double.isFinite(box.minX) || !Double.isFinite(box.minY)
            || !Double.isFinite(box.minZ) || !Double.isFinite(box.maxX) || !Double.isFinite(box.maxY)
            || !Double.isFinite(box.maxZ) || box.maxX <= box.minX || box.maxY <= box.minY || box.maxZ <= box.minZ) return null;
        Vec3 center = box.getCenter();
        double dx = (box.maxX - box.minX) * 0.4, dz = (box.maxZ - box.minZ) * 0.4;
        Vec3 point = center.add(-dx, 0, 0);
        if (visible.test(point)) return point;
        point = center.add(dx, 0, 0);
        if (visible.test(point)) return point;
        point = center.add(0, 0, -dz);
        if (visible.test(point)) return point;
        point = center.add(0, 0, dz);
        return visible.test(point) ? point : null;
    }

    /** Checks the queued rotation against the latest observed hitbox, not a guessed future position. */
    static boolean hitsBox(float yaw, float pitch, Vec3 eye, AABB box) {
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch) || eye == null || box == null
            || !Double.isFinite(eye.x) || !Double.isFinite(eye.y) || !Double.isFinite(eye.z)
            || !Double.isFinite(box.minX) || !Double.isFinite(box.minY) || !Double.isFinite(box.minZ)
            || !Double.isFinite(box.maxX) || !Double.isFinite(box.maxY) || !Double.isFinite(box.maxZ)) return false;
        if (eye.x >= box.minX && eye.x <= box.maxX && eye.y >= box.minY && eye.y <= box.maxY
            && eye.z >= box.minZ && eye.z <= box.maxZ) return true;

        double halfDiagonal = Math.hypot(box.maxX - box.minX,
            Math.hypot(box.maxY - box.minY, box.maxZ - box.minZ)) / 2;
        double length = eye.distanceTo(box.getCenter()) + halfDiagonal + 1;
        if (!Double.isFinite(length)) return false;
        Vec3 end = eye.add(Vec3.directionFromRotation(pitch, yaw).scale(length));
        return box.clip(eye, end).isPresent();
    }

    private static float wrap(float degrees) {
        float result = degrees % 360;
        if (result >= 180) result -= 360;
        if (result < -180) result += 360;
        return result;
    }
}
