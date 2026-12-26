/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

import java.util.ArrayDeque;

/** A bounded FIFO. Times are monotonic receive times, not wall-clock timestamps. */
final class BacktrackBuffer<T> {
    private record Entry<T>(T value, long receivedAt) {}

    private final ArrayDeque<Entry<T>> entries = new ArrayDeque<>();
    private final int capacity;

    BacktrackBuffer(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("capacity must be positive");
        this.capacity = capacity;
    }

    boolean offer(T value, long now) {
        if (value == null) throw new IllegalArgumentException("value is required");
        if (entries.size() >= capacity) return false;
        entries.addLast(new Entry<>(value, now));
        return true;
    }

    T pollReady(long now, long delayNanos) {
        Entry<T> first = entries.peekFirst();
        if (first == null || now - first.receivedAt() < delayNanos) return null;
        return entries.removeFirst().value();
    }

    T poll() {
        Entry<T> first = entries.pollFirst();
        return first == null ? null : first.value();
    }

    int size() { return entries.size(); }
    void clear() { entries.clear(); }
}
