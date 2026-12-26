/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.player;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

public final class AutoRtpRemoteArrivalTest {
    public static void main(String[] args) {
        AutoRtpRemoteArrival arrival = new AutoRtpRemoteArrival();
        Vec3 origin = new Vec3(0.5, 64, 0.5);

        // A correction back to the request origin must not arm a later ordinary walk.
        arrival.observe(origin, origin, -10, 0, 0);
        check(arrival.destination() == null, "return correction counted as an arrival");
        Vec3 walked = origin.add(12, 0, 0);
        check(arrival.destination() == null, "walking without a correction counted as an arrival");
        arrival.observe(origin, walked, 1, 0, 0);
        check(arrival.destination() == null, "small correction after walking counted as an arrival");

        Vec3 destination = origin.add(8, 0, 0);
        arrival.observe(origin, destination, 8, 0, 0);
        check(new BlockPos(8, 64, 0).equals(arrival.destination()), "threshold teleport was missed");
        arrival.observe(origin, walked, 0, 0, 0);
        check(new BlockPos(8, 64, 0).equals(arrival.destination()), "later movement changed the recorded destination");

        arrival.observe(origin, origin, -8, 0, 0);
        check(arrival.destination() == null, "a return correction left an old arrival armed");
        arrival.observe(origin, destination, 8, 0, 0);
        arrival.clear();
        check(arrival.destination() == null, "arrival survived reset");
        arrival.observe(origin, new Vec3(-16.2, 70, -3.1), -16.7, 6, -3.6);
        check(new BlockPos(-17, 70, -4).equals(arrival.destination()), "negative destination was not captured correctly");
        arrival.clear();
        arrival.observe(origin, new Vec3(Double.NaN, 64, 0), 10, 0, 0);
        arrival.observe(origin, destination, Double.POSITIVE_INFINITY, 0, 0);
        check(arrival.destination() == null, "non-finite correction counted as an arrival");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
