/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

/** Approximate rigid Minecraft limbs, not measured human joints or server hitboxes. */
final class PlayerSkeletonGeometry {
    static final class Point {
        double x, y, z;
        void set(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
    }

    final Point pelvis = new Point(), chest = new Point(), head = new Point();
    final Point[] shoulders = { new Point(), new Point() }, hips = { new Point(), new Point() };
    final Point[] hands = { new Point(), new Point() }, feet = { new Point(), new Point() };

    boolean set(double x, double y, double z, double height, double bodyYawDegrees, double walkPosition, double walkSpeed, double motionScale) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Double.isFinite(height)
            || height <= 0 || !Double.isFinite(bodyYawDegrees) || !Double.isFinite(walkPosition) || !Double.isFinite(walkSpeed)
            || !Double.isFinite(motionScale) || motionScale < 0) return false;
        double yaw = Math.toRadians(bodyYawDegrees);
        double sideX = Math.cos(yaw), sideZ = Math.sin(yaw);
        double forwardX = -sideZ, forwardZ = sideX;
        double hipY = y + height * 0.5, shoulderY = y + height * 0.78;
        double shoulderOffset = height * (0.22 / 1.8), hipOffset = height * (0.12 / 1.8);
        double armLength = height * 0.30, legLength = height * 0.5;
        double swing = Math.sin(walkPosition * 0.6662) * Math.min(0.7, Math.max(0, walkSpeed) * 0.7 * motionScale);
        pelvis.set(x, hipY, z);
        chest.set(x, shoulderY, z);
        head.set(x, y + height * 0.96, z);
        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? -1 : 1;
            shoulders[i].set(x + sideX * side * shoulderOffset, shoulderY, z + sideZ * side * shoulderOffset);
            hips[i].set(x + sideX * side * hipOffset, hipY, z + sideZ * side * hipOffset);
            double armAngle = side * swing, legAngle = -armAngle;
            hands[i].set(shoulders[i].x + forwardX * Math.sin(armAngle) * armLength,
                shoulderY - Math.cos(armAngle) * armLength, shoulders[i].z + forwardZ * Math.sin(armAngle) * armLength);
            feet[i].set(hips[i].x + forwardX * Math.sin(legAngle) * legLength,
                hipY - Math.cos(legAngle) * legLength, hips[i].z + forwardZ * Math.sin(legAngle) * legLength);
        }
        return true;
    }
}
