/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.ToDoubleFunction;

/** Favors the camera while periodically serving the oldest queued scan. */
final class CameraChunkQueue<K, T> {
    private static final int MAX_PRIORITY_STREAK = 3;
    private final LinkedHashMap<K, T> pending = new LinkedHashMap<>();
    private int priorityStreak;

    void add(K key, T item) {
        Objects.requireNonNull(key);
        Objects.requireNonNull(item);
        // A replacement is new work and belongs after older pending chunks.
        pending.remove(key);
        pending.put(key, item);
    }

    void remove(K key, T item) {
        pending.remove(key, item);
    }

    int size() {
        return pending.size();
    }

    T poll(boolean prioritize, ToDoubleFunction<T> distanceSquared) {
        if (pending.isEmpty()) {
            priorityStreak = 0;
            return null;
        }
        if (!prioritize || priorityStreak >= MAX_PRIORITY_STREAK) {
            priorityStreak = 0;
            return pending.pollFirstEntry().getValue();
        }

        priorityStreak++;
        Map.Entry<K, T> closest = null;
        double closestDistance = Double.POSITIVE_INFINITY;
        for (Map.Entry<K, T> entry : pending.entrySet()) {
            double distance = distanceSquared.applyAsDouble(entry.getValue());
            if (closest == null || distance < closestDistance) {
                closest = entry;
                closestDistance = distance;
            }
        }
        return pending.remove(closest.getKey());
    }

    void clear() {
        pending.clear();
        priorityStreak = 0;
    }
}
