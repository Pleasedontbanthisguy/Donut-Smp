/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.misc;

import net.minecraft.core.BlockPos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

/** Recent block positions reported for an unresolved actor ID; the blocks are not actor positions. */
final class BreakReportTrails {
    static final int ACTOR_CAPACITY = 128;
    static final int POINT_CAPACITY = 24;
    private static final long MAX_GAP_MS = 15_000;
    private static final double MAX_GAP_BLOCKS_SQUARED = 64 * 64;

    record Point(BlockPos block, long time) {
        Point { block = block.immutable(); }
    }

    record Trail(int actorId, List<Point> points) {
        Trail { points = List.copyOf(points); }

        int chunks() {
            Set<Long> chunks = new HashSet<>();
            for (Point point : points) {
                long x = point.block().getX() >> 4;
                long z = point.block().getZ() >> 4;
                chunks.add((x << 32) | (z & 0xffffffffL));
            }
            return chunks.size();
        }
    }

    private final LinkedHashMap<Integer, ArrayDeque<Point>> trails = new LinkedHashMap<>();
    private List<Trail> snapshot = List.of();
    private boolean snapshotDirty;
    private long lastTime = Long.MIN_VALUE;
    private long evictedActors;

    void observe(int actorId, BlockPos block, int stage, boolean unresolved, long now) {
        if (now < lastTime) return;
        lastTime = now;
        if (!unresolved) {
            resolve(actorId);
            return;
        }
        // A clear stage ends the live animation but does not erase recent block evidence.
        if (stage < 0 || stage > 9 || block == null) return;
        ArrayDeque<Point> points = trails.remove(actorId);
        if (points == null) {
            if (trails.size() == ACTOR_CAPACITY) {
                trails.pollFirstEntry();
                if (evictedActors < Long.MAX_VALUE) evictedActors++;
            }
            points = new ArrayDeque<>();
        }
        if (!points.isEmpty() && points.getLast().block().equals(block)) points.removeLast();
        else if (points.size() == POINT_CAPACITY) points.removeFirst();
        points.addLast(new Point(block, now));
        trails.put(actorId, points);
        snapshotDirty = true;
    }

    void resolve(int actorId) {
        if (trails.remove(actorId) != null) snapshotDirty = true;
    }

    void expire(long now, long lifetime) {
        if (lifetime < 0) throw new IllegalArgumentException("Invalid lifetime");
        var entries = trails.entrySet().iterator();
        while (entries.hasNext()) {
            var points = entries.next().getValue();
            while (!points.isEmpty() && expired(points.getFirst(), now, lifetime)) {
                points.removeFirst();
                snapshotDirty = true;
            }
            if (points.isEmpty()) entries.remove();
        }
    }

    static boolean expired(Point point, long now, long lifetime) {
        long elapsed = now - point.time();
        return now >= point.time() && (elapsed < 0 || elapsed >= lifetime);
    }

    static boolean connected(Point previous, Point current) {
        long elapsed = current.time() - previous.time();
        if (elapsed < 0 || elapsed > MAX_GAP_MS) return false;
        double x = (double) current.block().getX() - previous.block().getX();
        double y = (double) current.block().getY() - previous.block().getY();
        double z = (double) current.block().getZ() - previous.block().getZ();
        return x * x + y * y + z * z <= MAX_GAP_BLOCKS_SQUARED;
    }

    List<Trail> newestFirst() {
        if (!snapshotDirty) return snapshot;
        List<Trail> result = new ArrayList<>(trails.size());
        for (var entry : trails.reversed().entrySet()) result.add(new Trail(entry.getKey(), List.copyOf(entry.getValue())));
        snapshot = List.copyOf(result);
        snapshotDirty = false;
        return snapshot;
    }

    long evictedActors() { return evictedActors; }

    void clear() {
        trails.clear();
        snapshot = List.of();
        snapshotDirty = false;
        lastTime = Long.MIN_VALUE;
        evictedActors = 0;
    }
}
