/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.world.phys.Vec3;

/** Fade markers near the viewpoint while preserving Storage ESP's existing falloff. */
final class StorageFade {
    private StorageFade() {}

    static double alpha(Vec3 camera, double x, double y, double z, double fadeDistance) {
        if (fadeDistance <= 0) return 1;
        double dx = x - camera.x, dy = y - camera.y, dz = z - camera.z;
        double alpha = Math.min(1, (dx * dx + dy * dy + dz * dz) / (fadeDistance * fadeDistance));
        return alpha < 0.075 ? 0 : alpha;
    }
}
