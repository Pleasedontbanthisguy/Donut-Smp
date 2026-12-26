/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.utils.world;

public final class ServerTickSamplesTest {
    private static final long SECOND = 1_000_000_000L;

    public static void main(String[] args) {
        var estimate = new ServerTickSamples();
        estimate.start(0);
        check(!estimate.hasEstimate() && estimate.rate() == 20, "missing packets cannot poison timing consumers");
        check(estimate.secondsSinceUpdate(3 * SECOND) == 0, "joining has a grace period");
        estimate.receive(100, SECOND);
        check(!estimate.hasEstimate(), "the first packet only defines a baseline");
        estimate.receive(120, 2 * SECOND);
        estimate.receive(130, 4 * SECOND);
        check(estimate.rate() == 10, "uses actual tick differences and weights by elapsed time");
        estimate.receive(130, 5 * SECOND);
        check(estimate.secondsSinceUpdate(6 * SECOND) == 1, "duplicate ticks still confirm a packet arrived");
        estimate.receive(150, 6 * SECOND);
        check(estimate.rate() == 10, "duplicate ticks do not shorten the measured interval");
        estimate.receive(140, 5 * SECOND);
        check(estimate.rate() == 10, "an out-of-order observation cannot replace the baseline");
        estimate.receive(10, 7 * SECOND);
        check(!estimate.hasEstimate(), "a backwards server clock resets the sample window");
        estimate.receive(30, 7 * SECOND);
        check(!estimate.hasEstimate(), "an interval with no elapsed time is ignored");
        estimate.receive(40, 8 * SECOND);
        check(estimate.rate() == 20, "timing consumers retain the nominal cap");
        estimate.receive(60, 10 * SECOND);
        for (long i = 1; i <= 20; i++) estimate.receive(60 + 15 * i, (10 + i) * SECOND);
        check(estimate.rate() == 15, "old samples expire when the window fills");
        estimate.stop();
        estimate.receive(1000, 31 * SECOND);
        check(!estimate.hasEstimate() && estimate.secondsSinceUpdate(100 * SECOND) == 0, "leaving clears estimates and lag notices");
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}
