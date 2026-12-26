/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Random;

import static meteordevelopment.meteorclient.systems.modules.world.TunnelTrace.Kind;

public final class TunnelTraceTest {
    public static void main(String[] args) throws Exception {
        disabledSessionIsEmpty();
        acceptedBreak();
        rejectedBreakAndRecovery();
        screenAndChunkTransitions();
        newSessionAndClear();
        independentRecorders();
        restartClearsEvictions();
        boundedHistory();
        randomHistoryMatchesReference();
        saturationDoesNotWrap();
        reportIsCopyableAndPrivate();
    }

    private static void disabledSessionIsEmpty() {
        var trace = new TunnelTrace();
        trace.begin(false);
        trace.tick();
        trace.event(Kind.MINING);
        trace.transition(Kind.WAITING);
        trace.finish(Kind.STOPPED);
        var result = trace.snapshot();
        check(!result.recording(), "disabled capture must not record");
        check(result.ticks() == 0 && result.events().isEmpty() && result.counts().isEmpty(), "disabled session must stay empty");
        StringBuilder report = new StringBuilder();
        trace.appendTo(report);
        check(report.toString().contains("No trace"), "empty report should explain how to start capture");
    }

    private static void acceptedBreak() {
        var trace = new TunnelTrace();
        trace.begin(true);
        trace.tick();
        trace.event(Kind.MINING);
        trace.tick();
        trace.transition(Kind.PREDICTED_AIR);
        trace.tick();
        trace.transition(Kind.WAITING);
        for (int i = 0; i < 40; i++) {
            trace.tick();
            trace.transition(Kind.WAITING);
        }
        trace.event(Kind.SERVER_AIR);
        trace.event(Kind.CONFIRMED);
        trace.finish(Kind.STOPPED);
        var result = trace.snapshot();
        check(!result.recording(), "stop should finish capture");
        check(result.ticks() == 43, "ticks should reflect session duration");
        check(result.counts().get(Kind.WAITING) == 1, "repeated waiting should be one transition");
        check(result.events().get(0).kind() == Kind.STARTED, "start must be first");
        check(result.events().get(result.events().size() - 1).kind() == Kind.STOPPED, "stop must be last");
        int size = result.events().size();
        trace.event(Kind.SERVER_SOLID);
        trace.tick();
        trace.finish(Kind.DISABLED);
        check(trace.snapshot().events().size() == size && trace.snapshot().ticks() == 43, "finished traces must not change");
    }

    private static void rejectedBreakAndRecovery() {
        var trace = new TunnelTrace();
        trace.begin(true);
        trace.event(Kind.MINING);
        trace.transition(Kind.PREDICTED_AIR);
        trace.event(Kind.SERVER_SOLID);
        trace.transition(Kind.WAITING);
        trace.event(Kind.REJECTED);
        trace.event(Kind.ALTERNATE);
        trace.event(Kind.MINING);
        trace.event(Kind.SERVER_AIR);
        trace.event(Kind.CONFIRMED);
        trace.event(Kind.RETRY);
        trace.event(Kind.MINING);
        trace.event(Kind.TIMED_OUT);
        trace.finish(Kind.STOPPED);
        var kinds = trace.snapshot().events().stream().map(TunnelTrace.Event::kind).toList();
        check(kinds.indexOf(Kind.REJECTED) < kinds.indexOf(Kind.ALTERNATE), "rejection precedes recovery");
        check(kinds.indexOf(Kind.ALTERNATE) < kinds.indexOf(Kind.RETRY), "alternate precedes retry");
        check(kinds.indexOf(Kind.RETRY) < kinds.indexOf(Kind.TIMED_OUT), "retry precedes timeout");
        check(trace.snapshot().counts().get(Kind.MINING) == 3, "individual mining attempts must be counted");
    }

    private static void screenAndChunkTransitions() {
        var trace = new TunnelTrace();
        trace.begin(true);
        trace.transition(Kind.SCREEN_PAUSE);
        trace.transition(Kind.SCREEN_PAUSE);
        trace.transition(Kind.CHUNK_WAIT);
        trace.transition(Kind.CHUNK_WAIT);
        trace.transition(null);
        trace.transition(null);
        trace.transition(Kind.CHUNK_WAIT);
        trace.transition(Kind.WAITING);
        var result = trace.snapshot();
        check(result.counts().get(Kind.SCREEN_PAUSE) == 1, "repeated screen pause should not flood history");
        check(result.counts().get(Kind.CHUNK_WAIT) == 2, "separate waits must be recorded");
        check(result.counts().get(Kind.CHUNK_READY) == 1, "only a resumed chunk wait should count as ready");
        check(result.counts().get(Kind.WAITING) == 1, "server wait is distinct from chunk wait");
    }

    private static void newSessionAndClear() {
        var trace = new TunnelTrace();
        trace.begin(true);
        trace.event(Kind.MINING);
        trace.finish(Kind.DISABLED);
        trace.begin(true);
        check(trace.snapshot().events().size() == 1 && trace.snapshot().events().getFirst().kind() == Kind.STARTED,
            "new session should discard previous events");
        check(!trace.snapshot().counts().containsKey(Kind.MINING), "new session must reset counters");
        trace.clear();
        check(!trace.snapshot().recording() && trace.snapshot().events().isEmpty(), "clear must stop recording and remove events");
        trace.begin(false);
        check(trace.snapshot().events().isEmpty(), "a disabled next session must not expose a prior trace");
    }

    private static void independentRecorders() {
        var first = new TunnelTrace();
        var second = new TunnelTrace();
        first.begin(true);
        second.begin(true);
        first.tick();
        first.event(Kind.MINING);
        second.tick();
        second.tick();
        second.event(Kind.CHUNK_WAIT);
        first.finish(Kind.STOPPED);
        check(first.snapshot().counts().containsKey(Kind.MINING), "first trace should retain its own events");
        check(!first.snapshot().counts().containsKey(Kind.CHUNK_WAIT), "first trace must not contain second trace events");
        check(!second.snapshot().counts().containsKey(Kind.MINING), "second trace must not contain first trace events");
        check(second.snapshot().recording() && second.snapshot().ticks() == 2, "stopping one trace must not affect another");
    }

    private static void restartClearsEvictions() {
        var trace = new TunnelTrace();
        trace.begin(true);
        for (int i = 0; i <= TunnelTrace.EVENT_LIMIT; i++) trace.event(Kind.SERVER_SOLID);
        check(trace.snapshot().omitted() > 0, "fixture must first evict events");
        trace.begin(true);
        var snapshot = trace.snapshot();
        check(snapshot.omitted() == 0 && snapshot.ticks() == 0, "restart must clear old eviction and tick totals");
        check(snapshot.events().size() == 1 && snapshot.counts().size() == 1, "restart must contain only the new start");
        check(!snapshot.counts().containsKey(Kind.SERVER_SOLID), "restart must clear previous server observations");
    }

    private static void boundedHistory() {
        var trace = new TunnelTrace();
        trace.begin(true);
        for (int i = 0; i < TunnelTrace.EVENT_LIMIT + 30; i++) {
            trace.tick();
            trace.event(Kind.SERVER_SOLID);
        }
        var result = trace.snapshot();
        check(result.events().size() == TunnelTrace.EVENT_LIMIT, "history must be bounded");
        check(result.omitted() == 31, "evictions include the start event");
        check(result.events().getFirst().tick() == 31, "oldest retained event must be correct");
        check(result.events().getLast().tick() == TunnelTrace.EVENT_LIMIT + 30, "latest event must be retained");
        check(result.counts().get(Kind.SERVER_SOLID) == TunnelTrace.EVENT_LIMIT + 30, "counts include evicted events");
        var copy = result.counts();
        copy.clear();
        check(!trace.snapshot().counts().isEmpty(), "caller cannot mutate live counters");
        try {
            result.events().clear();
            throw new AssertionError("snapshot events must be immutable");
        } catch (UnsupportedOperationException expected) {
            // The snapshot is independent of the recorder.
        }
    }

    private static void randomHistoryMatchesReference() {
        Random random = new Random(642911L);
        for (int run = 0; run < 80; run++) {
            var trace = new TunnelTrace();
            var reference = new ArrayDeque<TunnelTrace.Event>();
            var counts = new EnumMap<Kind, Long>(Kind.class);
            trace.begin(true);
            reference.add(new TunnelTrace.Event(0, Kind.STARTED));
            counts.put(Kind.STARTED, 1L);
            long tick = 0, omitted = 0;
            int actions = random.nextInt(600);
            for (int i = 0; i < actions; i++) {
                if (random.nextBoolean()) { trace.tick(); tick++; }
                Kind kind = Kind.values()[random.nextInt(Kind.values().length)];
                trace.event(kind);
                if (reference.size() == TunnelTrace.EVENT_LIMIT) { reference.removeFirst(); omitted++; }
                reference.add(new TunnelTrace.Event(tick, kind));
                counts.merge(kind, 1L, Long::sum);
            }
            var actual = trace.snapshot();
            check(actual.events().equals(new ArrayList<>(reference)), "random event ordering must match reference");
            check(actual.counts().equals(counts), "random counters must match reference");
            check(actual.omitted() == omitted && actual.ticks() == tick, "random eviction and tick counts must match");
        }
    }

    private static void saturationDoesNotWrap() throws Exception {
        var trace = new TunnelTrace();
        trace.begin(true);
        Field tick = TunnelTrace.class.getDeclaredField("tick");
        tick.setAccessible(true);
        tick.setLong(trace, Long.MAX_VALUE);
        trace.tick();
        check(trace.snapshot().ticks() == Long.MAX_VALUE, "tick counter must saturate");
        Field omitted = TunnelTrace.class.getDeclaredField("omitted");
        omitted.setAccessible(true);
        omitted.setLong(trace, Long.MAX_VALUE);
        for (int i = 0; i < TunnelTrace.EVENT_LIMIT + 1; i++) trace.event(Kind.SERVER_AIR);
        check(trace.snapshot().omitted() == Long.MAX_VALUE, "eviction counter must saturate");
    }

    private static void reportIsCopyableAndPrivate() {
        var trace = new TunnelTrace();
        trace.begin(true);
        trace.event(Kind.SERVER_SOLID);
        trace.finish(Kind.STOPPED);
        StringBuilder report = new StringBuilder("report prefix");
        trace.appendTo(report);
        String text = report.toString();
        check(text.startsWith("report prefix"), "report should append without erasing existing data");
        check(text.contains("Matching server solid update observed") && text.contains("Automatically stopped"), "report should explain events");
        check(text.contains("not proof") && text.contains("No block coordinates"), "report must describe observation and privacy limits");
        check(!text.contains("BlockPos") && !text.contains("minecraft:"), "report must not include coordinates or packet contents");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
