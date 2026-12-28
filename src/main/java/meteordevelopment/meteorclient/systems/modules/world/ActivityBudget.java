/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import java.util.Arrays;

/** Separate per-tick allowances keep a noisy source from starving other reports. */
final class ActivityBudget {
    enum Source { BLOCK, BREAK, STORAGE_ACTION, STORAGE_SOUND, TRACKED_PLAYER, TERRAIN, PARTICLE, LIGHT }

    private final int[] used = new int[Source.values().length];
    private long skipped;

    boolean accept(Source source, int limit) {
        if (source == null || limit < 1) throw new IllegalArgumentException("Invalid source or limit");
        int index = source.ordinal();
        if (used[index] < limit) {
            used[index]++;
            return true;
        }
        if (skipped < Long.MAX_VALUE) skipped++;
        return false;
    }

    void nextTick() { Arrays.fill(used, 0); }
    long skipped() { return skipped; }

    void clear() {
        nextTick();
        skipped = 0;
    }
}
