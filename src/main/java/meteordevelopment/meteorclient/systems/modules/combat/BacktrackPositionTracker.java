/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

import net.minecraft.network.protocol.game.VecDelta;
import net.minecraft.network.protocol.game.VecDeltaCodec;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Decodes received movement independently of the codec used by queued vanilla packets. */
final class BacktrackPositionTracker {
    private final VecDeltaCodec codec = new VecDeltaCodec();
    private boolean initialized;
    private Vec3 latest;

    void reset(Vec3 base) {
        clear();
        if (finite(base)) {
            codec.setBase(base);
            initialized = true;
        }
    }

    boolean relative(VecDelta delta) {
        return initialized && absolute(delta.decode(codec).endPosition());
    }

    boolean absolute(Vec3 position) {
        if (!initialized || !finite(position)) return false;
        codec.setBase(position);
        latest = position;
        return true;
    }

    Vec3 latest() {
        return latest;
    }

    void clear() {
        initialized = false;
        latest = null;
    }

    static boolean shouldCatchUp(AABB delayedBox, Vec3 delayedPosition, Vec3 latestPosition, Vec3 eye, double margin) {
        if (!finite(delayedPosition) || !finite(latestPosition) || !finite(eye) || delayedBox.hasNaN()) return false;
        AABB latestBox = delayedBox.move(latestPosition.subtract(delayedPosition));
        double delayedDistance = Math.sqrt(delayedBox.distanceToSqr(eye));
        double latestDistance = Math.sqrt(latestBox.distanceToSqr(eye));
        return latestDistance + margin < delayedDistance;
    }

    private static boolean finite(Vec3 position) {
        return position != null && Double.isFinite(position.x) && Double.isFinite(position.y) && Double.isFinite(position.z);
    }
}
