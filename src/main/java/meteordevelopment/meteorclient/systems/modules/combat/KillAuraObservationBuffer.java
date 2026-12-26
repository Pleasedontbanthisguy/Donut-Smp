/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/** Bounded snapshot of nearby observations, ordered by aim and distance. */
final class KillAuraObservationBuffer<T> {
    record Observation<T>(T entity, double distanceSquared, boolean aimed, long order) {}

    private final int limit;
    private final double maximumDistanceSquared;
    private final Comparator<Observation<T>> ranking;
    private final PriorityQueue<Observation<T>> retained;
    private long sequence;
    private boolean partial;

    KillAuraObservationBuffer(int limit, double maximumDistance) {
        if (limit <= 0 || !Double.isFinite(maximumDistance) || maximumDistance < 0) {
            throw new IllegalArgumentException("A positive limit and finite nonnegative range are required");
        }
        this.limit = limit;
        maximumDistanceSquared = maximumDistance * maximumDistance;
        if (!Double.isFinite(maximumDistanceSquared)) throw new IllegalArgumentException("Range is too large");
        ranking = Comparator.<Observation<T>, Boolean>comparing(Observation::aimed).reversed()
            .thenComparingDouble(Observation::distanceSquared)
            .thenComparingLong(Observation::order);
        retained = new PriorityQueue<>(limit, ranking.reversed());
    }

    void consider(T entity, double distanceSquared, boolean aimed) {
        if (entity == null || !Double.isFinite(distanceSquared) || distanceSquared < 0
            || distanceSquared > maximumDistanceSquared) return;
        long order = sequence++;
        if (retained.size() == limit) {
            partial = true;
            Observation<T> worst = retained.peek();
            if (worst.aimed() && !aimed
                || worst.aimed() == aimed && worst.distanceSquared() <= distanceSquared) return;
            retained.remove();
        }
        retained.add(new Observation<>(entity, distanceSquared, aimed, order));
    }

    boolean partial() {
        return partial;
    }

    List<Observation<T>> snapshot() {
        List<Observation<T>> result = new ArrayList<>(retained);
        result.sort(ranking);
        return List.copyOf(result);
    }
}
