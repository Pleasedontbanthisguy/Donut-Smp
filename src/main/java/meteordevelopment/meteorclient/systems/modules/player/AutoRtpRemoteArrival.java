/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.player;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Tracks an observed server relocation, not a subsequent movement by the player. */
final class AutoRtpRemoteArrival {
    private static final double MIN_DISTANCE_SQUARED = 64;
    private BlockPos destination;

    void observe(Vec3 origin, Vec3 applied, double dx, double dy, double dz) {
        if (origin == null || applied == null || !finite(origin) || !finite(applied)
            || !Double.isFinite(dx) || !Double.isFinite(dy) || !Double.isFinite(dz)) return;
        if (dx * dx + dy * dy + dz * dz < MIN_DISTANCE_SQUARED) return;
        // A second large correction back near the origin invalidates the earlier observation.
        destination = applied.distanceToSqr(origin) >= MIN_DISTANCE_SQUARED
            ? BlockPos.containing(applied).immutable() : null;
    }

    BlockPos destination() {
        return destination;
    }

    void clear() {
        destination = null;
    }

    private static boolean finite(Vec3 position) {
        return Double.isFinite(position.x) && Double.isFinite(position.y) && Double.isFinite(position.z);
    }
}
