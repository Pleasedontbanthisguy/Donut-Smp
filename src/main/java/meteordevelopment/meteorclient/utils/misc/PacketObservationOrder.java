/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.utils.misc;

import java.util.LinkedHashMap;

/** Bounded observation clocks, ordered by their most recent accepted event. */
public final class PacketObservationOrder {
    private final int capacity;
    private final LinkedHashMap<Integer, Long> clocks = new LinkedHashMap<>();

    public PacketObservationOrder(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("Invalid capacity");
        this.capacity = capacity;
    }

    public boolean accept(int id, long time) {
        Long previous = clocks.get(id);
        if (previous != null && time < previous) return false;
        clocks.remove(id);
        clocks.put(id, time);
        if (clocks.size() > capacity) clocks.pollFirstEntry();
        return true;
    }

    public void clear() { clocks.clear(); }
}
