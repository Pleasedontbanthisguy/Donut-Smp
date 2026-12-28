/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.world.phys.Vec3;

public final class RaidViewFollowTest {
    public static void main(String[] args) {
        var follow = new RaidViewFollow();
        Object world = new Object(), player = new Object();
        Vec3 start = new Vec3(10, 64, -3);
        check(follow.update(true, world, player, start).equals(Vec3.ZERO), "starting follow does not move the camera");
        check(follow.update(true, world, player, start.add(1, 0.5, -2)).equals(new Vec3(1, 0.5, -2)), "the camera follows body movement");
        check(follow.update(false, world, player, start).equals(Vec3.ZERO), "disabled follow produces no movement");
        check(follow.update(true, world, player, start.add(30, 0, 0)).equals(Vec3.ZERO), "reenabling follow starts at the current position");
        check(follow.update(true, new Object(), player, start).equals(Vec3.ZERO), "changing worlds resets the anchor");
        check(follow.update(true, world, new Object(), start).equals(Vec3.ZERO), "changing players resets the anchor");
        check(follow.update(true, null, player, start).equals(Vec3.ZERO), "missing world disables follow");
        check(follow.update(true, world, player, start.add(3, 0, 0)).equals(Vec3.ZERO), "returning from a missing world does not jump");
        follow.clear();
        check(follow.update(true, world, player, start).equals(Vec3.ZERO), "deactivation clears the anchor");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
