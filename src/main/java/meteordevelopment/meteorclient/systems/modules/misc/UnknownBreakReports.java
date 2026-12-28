/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.misc;

import net.minecraft.core.BlockPos;
import java.util.LinkedHashMap;
import java.util.List;

/** Reports identify a breaker ID and block, not necessarily a player or an actor position. */
final class UnknownBreakReports {
    static final int CAPACITY = 256;
    record Report(int actorId, BlockPos block, int stage, long time, boolean unloaded) {
        Report { block = block.immutable(); }
    }

    private final LinkedHashMap<Integer, Report> reports = new LinkedHashMap<>();
    private long lastTime = Long.MIN_VALUE;
    private long evicted;

    void observe(int actorId, BlockPos block, int stage, boolean unresolved, boolean unloaded, long now) {
        if (now < lastTime) return;
        lastTime = now;
        if (!unresolved || stage < 0 || stage > 9 || block == null) {
            reports.remove(actorId);
            return;
        }
        reports.remove(actorId);
        if (reports.size() == CAPACITY) {
            reports.pollFirstEntry();
            if (evicted < Long.MAX_VALUE) evicted++;
        }
        reports.put(actorId, new Report(actorId, block, stage, now, unloaded));
    }

    void resolve(int actorId) { reports.remove(actorId); }

    void expire(long now, long lifetime) {
        if (lifetime < 0) throw new IllegalArgumentException("Invalid lifetime");
        while (!reports.isEmpty()) {
            Report first = reports.firstEntry().getValue();
            long elapsed = now - first.time();
            if (now < first.time() || elapsed >= 0 && elapsed < lifetime) break;
            reports.pollFirstEntry();
        }
    }

    boolean contains(Report report) { return report != null && report.equals(reports.get(report.actorId())); }
    List<Report> newestFirst() { return List.copyOf(reports.sequencedValues().reversed()); }
    int size() { return reports.size(); }
    long evicted() { return evicted; }

    void clear() {
        reports.clear();
        lastTime = Long.MIN_VALUE;
        evicted = 0;
    }
}
