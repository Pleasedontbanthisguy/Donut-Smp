/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.hud.elements;

/** Bounded history of periodic snapshots of the server-reported player-list latency. */
final class CombatTelemetryStats {
    private final int[] pings = new int[8];
    private int size, next;

    void clear() {
        size = 0;
        next = 0;
    }

    void addPing(int value) {
        if (value < 0) return;
        pings[next] = value;
        next = (next + 1) % pings.length;
        size = Math.min(size + 1, pings.length);
    }

    int count() { return size; }

    int range() {
        if (size < 2) return -1;
        int min = Integer.MAX_VALUE, max = 0;
        for (int i = 0; i < size; i++) {
            min = Math.min(min, pings[i]);
            max = Math.max(max, pings[i]);
        }
        return max - min;
    }

    static int durabilityPercent(int damage, int maximum) {
        if (maximum <= 0) return -1;
        long remaining = Math.clamp((long) maximum - damage, 0, maximum);
        return (int) (remaining * 100 / maximum);
    }

    static float cooldown(float value) {
        return Float.isFinite(value) ? Math.clamp(value, 0, 1) : 0;
    }
}
