/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.core.BlockPos;

import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/** Keeps preferred observations first, then the nearest eligible ones, in a bounded heap. */
final class StorageIndividualBeams {
    record Beam(BlockPos pos, double distanceSquared, int color) {}
    private record Candidate(Beam beam, boolean preferred) {}
    private static final Comparator<Beam> NEAREST = Comparator.comparingDouble(Beam::distanceSquared)
        .thenComparingInt(beam -> beam.pos().getX()).thenComparingInt(beam -> beam.pos().getY())
        .thenComparingInt(beam -> beam.pos().getZ());
    private static final Comparator<Candidate> PRIORITY = Comparator.comparing(Candidate::preferred).reversed()
        .thenComparing(Candidate::beam, NEAREST);
    private int limit;
    private double minimumSquared;
    private final PriorityQueue<Candidate> farthest = new PriorityQueue<>(PRIORITY.reversed());

    StorageIndividualBeams(int limit) {
        if (limit < 1) throw new IllegalArgumentException("limit must be positive");
        this.limit = limit;
    }

    void clear() { farthest.clear(); }

    void beginFrame(int limit, int minimumDistance) {
        if (limit < 1 || minimumDistance < 0) throw new IllegalArgumentException("invalid beam selection");
        clear();
        this.limit = limit;
        minimumSquared = (double) minimumDistance * minimumDistance;
    }

    void offer(BlockPos pos, double distanceSquared, int color) {
        offer(pos, distanceSquared, color, false);
    }

    boolean acceptsDistance(double distanceSquared) {
        return Double.isFinite(distanceSquared) && distanceSquared >= minimumSquared;
    }

    void offer(BlockPos pos, double distanceSquared, int color, boolean preferred) {
        if (!acceptsDistance(distanceSquared)) return;
        if (farthest.size() == limit) {
            Candidate worst = farthest.peek();
            if ((!preferred && worst.preferred())
                || (preferred == worst.preferred() && distanceSquared > worst.beam().distanceSquared())) return;
        }
        Candidate candidate = new Candidate(new Beam(pos.immutable(), distanceSquared, color), preferred);
        if (farthest.size() < limit) farthest.add(candidate);
        else if (PRIORITY.compare(candidate, farthest.peek()) < 0) {
            farthest.poll();
            farthest.add(candidate);
        }
    }

    List<Beam> nearest() { return farthest.stream().sorted(PRIORITY).map(Candidate::beam).toList(); }
}
