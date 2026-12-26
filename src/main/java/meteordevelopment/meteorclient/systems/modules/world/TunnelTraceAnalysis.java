/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static meteordevelopment.meteorclient.systems.modules.world.TunnelTrace.Kind;

/** Derives bounded timing estimates from retained events without interpreting server intent. */
final class TunnelTraceAnalysis {
    record DurationSummary(int samples, long min, long median, long max) {
        static DurationSummary of(List<Long> values) {
            if (values.isEmpty()) return new DurationSummary(0, 0, 0, 0);
            var sorted = new ArrayList<>(values);
            Collections.sort(sorted);
            return new DurationSummary(sorted.size(), sorted.getFirst(), sorted.get((sorted.size() - 1) / 2), sorted.getLast());
        }

        void appendTo(StringBuilder out, String name) {
            out.append(name).append(": ");
            if (samples == 0) {
                out.append("no complete samples\n");
                return;
            }
            out.append(samples).append(" sample(s), min/median/max ")
                .append(min).append('/').append(median).append('/').append(max).append(" ticks\n");
        }
    }

    record Summary(int starts, int confirmations, int rejected, int restored, int timedOut,
                   int abandoned, int incomplete, int unpaired, boolean partial,
                   DurationSummary mining, DurationSummary waiting) {
        void appendTo(StringBuilder out) {
            out.append("Retained-event analysis");
            if (partial) out.append(" (partial: older events were omitted)");
            out.append(":\n");
            out.append("Mining targets: ").append(starts)
                .append(" | confirmed: ").append(confirmations)
                .append(" | rejected: ").append(rejected)
                .append(" | restored: ").append(restored)
                .append(" | timed out: ").append(timedOut).append('\n');
            out.append("Superseded targets: ").append(abandoned)
                .append(" | unfinished targets: ").append(incomplete)
                .append(" | outcomes without retained target: ").append(unpaired).append('\n');
            mining.appendTo(out, "Target selection to predicted air");
            waiting.appendTo(out, "Predicted air to matching confirmation");
            out.append("Durations use client ticks; they are not network latency measurements.\n");
        }
    }

    private static final class Attempt {
        final long start;
        long predicted = -1;

        Attempt(long start) { this.start = start; }
    }

    static Summary analyze(TunnelTrace.Snapshot snapshot) {
        int starts = 0, confirmed = 0, rejected = 0, restored = 0, timedOut = 0;
        int abandoned = 0, incomplete = 0, unpaired = 0;
        Attempt attempt = null;
        List<Long> miningDurations = new ArrayList<>();
        List<Long> waitDurations = new ArrayList<>();
        for (TunnelTrace.Event event : snapshot.events()) {
            Kind kind = event.kind();
            if (kind == Kind.MINING) {
                if (attempt != null) abandoned++;
                attempt = new Attempt(event.tick());
                starts++;
            } else if (kind == Kind.PREDICTED_AIR && attempt != null && attempt.predicted < 0) {
                if (event.tick() >= attempt.start) {
                    attempt.predicted = event.tick();
                    miningDurations.add(event.tick() - attempt.start);
                }
            } else if (kind == Kind.CONFIRMED || kind == Kind.REJECTED || kind == Kind.RESTORED || kind == Kind.TIMED_OUT) {
                if (attempt == null) {
                    unpaired++;
                    continue;
                }
                switch (kind) {
                    case CONFIRMED -> {
                        confirmed++;
                        if (attempt.predicted >= 0 && event.tick() >= attempt.predicted) waitDurations.add(event.tick() - attempt.predicted);
                    }
                    case REJECTED -> rejected++;
                    case RESTORED -> restored++;
                    case TIMED_OUT -> timedOut++;
                    default -> throw new IllegalStateException("Unexpected outcome");
                }
                attempt = null;
            } else if (kind == Kind.STOPPED || kind == Kind.DISABLED) {
                if (attempt != null) {
                    incomplete++;
                    attempt = null;
                }
            }
        }
        if (attempt != null) incomplete++;
        return new Summary(starts, confirmed, rejected, restored, timedOut, abandoned, incomplete, unpaired,
            snapshot.omitted() != 0, DurationSummary.of(miningDurations), DurationSummary.of(waitDurations));
    }

    private TunnelTraceAnalysis() {}
}
