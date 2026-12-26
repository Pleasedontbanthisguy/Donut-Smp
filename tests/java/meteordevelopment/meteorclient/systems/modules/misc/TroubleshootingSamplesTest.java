/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.misc;

public final class TroubleshootingSamplesTest {
    public static void main(String[] args) {
        var samples = new TroubleshootingSamples();
        samples.add(null);
        for (int i = 0; i < TroubleshootingSamples.LIMIT + 5; i++) {
            samples.add(new TroubleshootingSamples.Sample(i, 60, -1, Double.NaN, 1024, "No target", "left Hold"));
        }
        var snapshot = samples.snapshot();
        check(snapshot.size() == TroubleshootingSamples.LIMIT && snapshot.getFirst().timeMillis() == 5,
            "old samples are evicted in chronological order");
        check(snapshot.getLast().clickerStatus().equals("left Hold"), "samples retain the observed clicker state");
        try {
            snapshot.clear();
            throw new AssertionError("snapshot must be immutable");
        } catch (UnsupportedOperationException expected) {
            // Reports cannot alter capture state.
        }
        samples.clear();
        check(samples.snapshot().isEmpty() && snapshot.size() == TroubleshootingSamples.LIMIT,
            "clear does not mutate previous snapshots");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
