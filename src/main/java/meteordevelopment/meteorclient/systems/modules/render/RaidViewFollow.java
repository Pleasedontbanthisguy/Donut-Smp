/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.world.phys.Vec3;

/** Tracks body movement without changing the manually selected camera offset. */
final class RaidViewFollow {
    private Object world, player;
    private Vec3 previous;

    Vec3 update(boolean enabled, Object world, Object player, Vec3 position) {
        if (!enabled || world == null || player == null || position == null) {
            clear();
            return Vec3.ZERO;
        }
        Vec3 delta = this.world == world && this.player == player && previous != null
            ? position.subtract(previous) : Vec3.ZERO;
        this.world = world;
        this.player = player;
        previous = position;
        return delta;
    }

    void clear() {
        world = player = null;
        previous = null;
    }
}
