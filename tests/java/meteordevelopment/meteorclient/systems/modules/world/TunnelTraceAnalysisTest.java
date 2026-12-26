/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Random;

import static meteordevelopment.meteorclient.systems.modules.world.TunnelTrace.Kind;

public final class TunnelTraceAnalysisTest {
    public static void main(String[] args) {
        emptySession();
        successfulAttempt();
        noPrediction();
        failedOutcomes();
        supersededAttempt();
        incompleteAttempts();
        partialHistory();
        timingSamples();
        duplicatePrediction();
        sameTickEvents();
        partialOutcomes();
        selectionToPrediction();
        noNegativeDuration();
        randomIntervals();
        randomMixedOutcomes();
        reportExplainsLimitations();
    }

    private static void emptySession() {
        var summary = analyze(List.of(), 0, false);
        check(summary.starts() == 0 && summary.unpaired() == 0, "empty trace should contain no attempts");
        check(summary.mining().samples() == 0 && summary.waiting().samples() == 0, "empty trace has no duration samples");
        check(!summary.partial(), "empty trace is not truncated");
    }

    private static void successfulAttempt() {
        var summary = analyze(List.of(event(1, Kind.MINING), event(11, Kind.PREDICTED_AIR),
            event(12, Kind.SERVER_AIR), event(16, Kind.CONFIRMED)), 0, false);
        check(summary.starts() == 1 && summary.confirmations() == 1, "a complete attempt should be confirmed");
        check(summary.mining().samples() == 1 && summary.mining().min() == 10, "mining duration should use client ticks");
        check(summary.waiting().samples() == 1 && summary.waiting().min() == 5, "confirmation duration follows prediction");
        check(summary.incomplete() == 0 && summary.unpaired() == 0, "complete attempt should pair cleanly");
    }

    private static void noPrediction() {
        var summary = analyze(List.of(event(3, Kind.MINING), event(4, Kind.SERVER_AIR), event(4, Kind.CONFIRMED)), 0, false);
        check(summary.confirmations() == 1, "confirmation can be observed without a retained prediction");
        check(summary.mining().samples() == 0 && summary.waiting().samples() == 0, "missing prediction cannot produce a duration");
    }

    private static void failedOutcomes() {
        var events = List.of(event(0, Kind.MINING), event(3, Kind.PREDICTED_AIR), event(4, Kind.REJECTED),
            event(5, Kind.MINING), event(7, Kind.PREDICTED_AIR), event(9, Kind.RESTORED),
            event(10, Kind.MINING), event(11, Kind.PREDICTED_AIR), event(20, Kind.TIMED_OUT));
        var summary = analyze(events, 0, false);
        check(summary.starts() == 3 && summary.rejected() == 1 && summary.restored() == 1 && summary.timedOut() == 1,
            "outcomes must be counted separately");
        check(summary.confirmations() == 0 && summary.incomplete() == 0, "failed outcomes must not be counted as successes");
        check(summary.mining().samples() == 3 && summary.waiting().samples() == 0, "only confirmed attempts have confirmation times");
    }

    private static void supersededAttempt() {
        var summary = analyze(List.of(event(1, Kind.MINING), event(2, Kind.MINING), event(3, Kind.CONFIRMED)), 0, false);
        check(summary.starts() == 2 && summary.abandoned() == 1 && summary.confirmations() == 1,
            "a new target supersedes the unfinished previous target");
    }

    private static void incompleteAttempts() {
        var ongoing = analyze(List.of(event(0, Kind.MINING), event(3, Kind.PREDICTED_AIR)), 0, true);
        check(ongoing.incomplete() == 1 && ongoing.confirmations() == 0, "active attempt is incomplete");
        var stopped = analyze(List.of(event(0, Kind.MINING), event(3, Kind.STOPPED)), 0, false);
        check(stopped.incomplete() == 1, "stop closes an unfinished attempt");
        var disabled = analyze(List.of(event(0, Kind.MINING), event(2, Kind.DISABLED), event(3, Kind.STOPPED)), 0, false);
        check(disabled.incomplete() == 1, "repeated closing events must not double count");
    }

    private static void partialHistory() {
        var summary = analyze(List.of(event(30, Kind.PREDICTED_AIR), event(35, Kind.CONFIRMED),
            event(36, Kind.MINING), event(39, Kind.REJECTED)), 40, false);
        check(summary.partial(), "evicted history must be marked partial");
        check(summary.unpaired() == 1 && summary.rejected() == 1, "outcomes without a retained start must not be invented");
        check(summary.mining().samples() == 0 && summary.waiting().samples() == 0, "partial attempts must not create timings");
    }

    private static void timingSamples() {
        var summary = analyze(List.of(event(1, Kind.MINING), event(2, Kind.PREDICTED_AIR), event(3, Kind.CONFIRMED),
            event(4, Kind.MINING), event(8, Kind.PREDICTED_AIR), event(18, Kind.CONFIRMED),
            event(20, Kind.MINING), event(22, Kind.PREDICTED_AIR), event(25, Kind.CONFIRMED)), 0, false);
        check(summary.mining().samples() == 3 && summary.mining().min() == 1 && summary.mining().median() == 2
            && summary.mining().max() == 4, "mining timing summary must sort samples");
        check(summary.waiting().samples() == 3 && summary.waiting().min() == 1 && summary.waiting().median() == 3
            && summary.waiting().max() == 10, "confirmation timing summary must sort samples");
    }

    private static void duplicatePrediction() {
        var summary = analyze(List.of(event(1, Kind.MINING), event(3, Kind.PREDICTED_AIR),
            event(8, Kind.PREDICTED_AIR), event(10, Kind.CONFIRMED)), 0, false);
        check(summary.mining().samples() == 1 && summary.mining().min() == 2,
            "duplicate prediction observations must use the first prediction");
        check(summary.waiting().samples() == 1 && summary.waiting().min() == 7,
            "duplicate prediction observations must not reset the waiting clock");
    }

    private static void sameTickEvents() {
        var summary = analyze(List.of(event(8, Kind.MINING), event(8, Kind.PREDICTED_AIR),
            event(8, Kind.SERVER_AIR), event(8, Kind.CONFIRMED)), 0, false);
        check(summary.confirmations() == 1, "same-tick confirmation should be retained");
        check(summary.mining().samples() == 1 && summary.mining().min() == 0,
            "same-tick prediction should report zero ticks");
        check(summary.waiting().samples() == 1 && summary.waiting().min() == 0,
            "same-tick confirmation should report zero ticks");
    }

    private static void partialOutcomes() {
        var summary = analyze(List.of(event(1, Kind.REJECTED), event(2, Kind.RESTORED),
            event(3, Kind.TIMED_OUT), event(4, Kind.CONFIRMED)), 4, false);
        check(summary.unpaired() == 4, "orphan outcomes must be counted without inventing target state");
        check(summary.rejected() == 0 && summary.restored() == 0 && summary.timedOut() == 0
            && summary.confirmations() == 0, "orphan outcomes cannot be assigned to a specific attempt");
        check(summary.starts() == 0 && summary.incomplete() == 0, "orphan outcomes do not add attempts");
    }

    private static void selectionToPrediction() {
        var summary = analyze(List.of(event(1, Kind.MINING), event(8, Kind.PREDICTED_AIR),
            event(15, Kind.WAITING), event(20, Kind.STOPPED)), 0, false);
        check(summary.mining().samples() == 1 && summary.mining().min() == 7,
            "predicted break duration is useful even if the run stops");
        check(summary.waiting().samples() == 0, "an unfinished wait must not become a confirmation time");
        check(summary.incomplete() == 1, "an unfinished wait is reported as incomplete");
    }

    private static void noNegativeDuration() {
        var summary = analyze(List.of(event(10, Kind.MINING), event(5, Kind.PREDICTED_AIR), event(4, Kind.CONFIRMED)), 0, false);
        check(summary.confirmations() == 1, "outcome should remain visible even if ticks are inconsistent");
        check(summary.mining().samples() == 0 && summary.waiting().samples() == 0, "invalid timing must not produce negative samples");
    }

    private static void randomIntervals() {
        Random random = new Random(371884);
        for (int run = 0; run < 100; run++) {
            List<TunnelTrace.Event> events = new ArrayList<>();
            List<Long> mining = new ArrayList<>();
            List<Long> waiting = new ArrayList<>();
            long tick = 0;
            int count = 1 + random.nextInt(30);
            for (int i = 0; i < count; i++) {
                long dig = random.nextInt(30), wait = random.nextInt(30);
                events.add(event(tick, Kind.MINING));
                tick += dig;
                events.add(event(tick, Kind.PREDICTED_AIR));
                tick += wait;
                events.add(event(tick, Kind.CONFIRMED));
                mining.add(dig);
                waiting.add(wait);
                tick++;
            }
            var summary = analyze(events, 0, false);
            mining.sort(Long::compare);
            waiting.sort(Long::compare);
            check(summary.starts() == count && summary.confirmations() == count, "random complete attempts must all pair");
            check(summary.mining().median() == mining.get((count - 1) / 2), "random mining median must match reference");
            check(summary.waiting().median() == waiting.get((count - 1) / 2), "random confirmation median must match reference");
        }
    }

    private static void randomMixedOutcomes() {
        Random random = new Random(483129);
        Kind[] outcomes = {Kind.CONFIRMED, Kind.REJECTED, Kind.RESTORED, Kind.TIMED_OUT};
        for (int run = 0; run < 100; run++) {
            List<TunnelTrace.Event> events = new ArrayList<>();
            int[] expected = new int[outcomes.length];
            int completed = 1 + random.nextInt(25);
            int predicted = 0;
            int confirmedPredicted = 0;
            long tick = 0;
            for (int i = 0; i < completed; i++) {
                events.add(event(tick++, Kind.MINING));
                boolean hasPrediction = random.nextBoolean();
                if (hasPrediction) {
                    events.add(event(tick++, Kind.PREDICTED_AIR));
                    predicted++;
                }
                int index = random.nextInt(outcomes.length);
                events.add(event(tick++, outcomes[index]));
                expected[index]++;
                if (index == 0 && hasPrediction) confirmedPredicted++;
            }
            var summary = analyze(events, 0, false);
            check(summary.starts() == completed, "each mixed outcome has a target");
            check(summary.confirmations() == expected[0], "mixed confirmed count must match reference");
            check(summary.rejected() == expected[1], "mixed rejected count must match reference");
            check(summary.restored() == expected[2], "mixed restored count must match reference");
            check(summary.timedOut() == expected[3], "mixed timeout count must match reference");
            check(summary.mining().samples() == predicted, "only predictions produce mining samples");
            check(summary.waiting().samples() == confirmedPredicted, "only predicted confirmations produce wait samples");
            check(summary.unpaired() == 0 && summary.incomplete() == 0, "all generated attempts are paired");
        }
    }

    private static void reportExplainsLimitations() {
        var summary = analyze(List.of(event(1, Kind.MINING), event(3, Kind.TIMED_OUT)), 2, false);
        var out = new StringBuilder();
        summary.appendTo(out);
        String text = out.toString();
        check(text.contains("partial") && text.contains("timed out: 1"), "report must mark missing history and failed outcomes");
        check(text.contains("not network latency"), "report must not imply it measures network latency");
        check(text.contains("no complete samples"), "missing timings must be explicit");
    }

    private static TunnelTrace.Event event(long tick, Kind kind) {
        return new TunnelTrace.Event(tick, kind);
    }

    private static TunnelTraceAnalysis.Summary analyze(List<TunnelTrace.Event> events, long omitted, boolean recording) {
        var snapshot = new TunnelTrace.Snapshot(recording, 100, omitted, events, new EnumMap<>(Kind.class));
        return TunnelTraceAnalysis.analyze(snapshot);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
