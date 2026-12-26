/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.world.phys.Vec3;

public final class StorageFadeTest {
    public static void main(String[] args) {
        Vec3 camera = new Vec3(100, 80, 100);
        check(StorageFade.alpha(camera, 100, 80, 100, 6) == 0, "markers at the camera fade out");
        check(StorageFade.alpha(camera, 103, 80, 100, 6) == 0.25, "existing quadratic fade is preserved");
        check(StorageFade.alpha(camera, 106, 80, 100, 6) == 1, "markers at the fade distance are fully visible");
        check(StorageFade.alpha(camera, 0, 80, 0, 6) == 1, "markers near a distant body remain visible");
        check(StorageFade.alpha(camera, 100, 80, 100, 0) == 1, "zero disables fading");
        check(StorageFade.alpha(camera, 101, 80, 100, 6) == 0, "the existing visibility threshold is retained");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
