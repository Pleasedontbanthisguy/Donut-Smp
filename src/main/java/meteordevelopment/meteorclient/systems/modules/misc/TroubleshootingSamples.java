/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.misc;

import java.util.ArrayDeque;
import java.util.List;

/** Keeps only the most recent sampled client and server-reported measurements. */
final class TroubleshootingSamples {
    static final int LIMIT = 60;

    record Sample(long timeMillis, int fps, int reportedPing, double observedTps, long usedBytes,
                  String auraStatus, String clickerStatus) {}

    private final ArrayDeque<Sample> samples = new ArrayDeque<>();

    void add(Sample sample) {
        if (sample == null) return;
        if (samples.size() == LIMIT) samples.removeFirst();
        samples.addLast(sample);
    }

    List<Sample> snapshot() {
        return List.copyOf(samples);
    }

    void clear() {
        samples.clear();
    }
}
