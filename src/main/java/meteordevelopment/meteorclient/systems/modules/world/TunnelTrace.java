/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.List;

/** A bounded, local session trace. It never stores block positions or packet contents. */
final class TunnelTrace {
    static final int EVENT_LIMIT = 128;

    enum Kind {
        STARTED("Started"),
        MINING("Mining target selected"),
        PREDICTED_AIR("Client predicted air"),
        SERVER_AIR("Matching server air update observed"),
        SERVER_SOLID("Matching server solid update observed"),
        WAITING("Waiting for server update"),
        CONFIRMED("Break confirmed"),
        REJECTED("Break rejected"),
        RESTORED("Predicted block restored"),
        TIMED_OUT("Server update timed out"),
        ALTERNATE("Trying a nearby block"),
        RETRY("Retrying original block"),
        CHUNK_WAIT("Waiting for chunk"),
        CHUNK_READY("Chunk wait ended"),
        SCREEN_PAUSE("Paused for screen"),
        USE_PAUSE("Paused for item use"),
        DIAMOND_PAUSE("Paused for diamond"),
        STOPPED("Automatically stopped"),
        DISABLED("Disabled");

        final String label;
        Kind(String label) { this.label = label; }
    }

    record Event(long tick, Kind kind) {}
    record Snapshot(boolean recording, long ticks, long omitted, List<Event> events, EnumMap<Kind, Long> counts) {}

    private final ArrayDeque<Event> events = new ArrayDeque<>();
    private final EnumMap<Kind, Long> counts = new EnumMap<>(Kind.class);
    private long tick;
    private long omitted;
    private boolean recording;
    private Kind previousTransition;

    void begin(boolean enabled) {
        clear();
        if (!enabled) return;
        recording = true;
        event(Kind.STARTED);
    }

    void tick() {
        if (recording && tick < Long.MAX_VALUE) tick++;
    }

    void event(Kind kind) {
        if (!recording || kind == null) return;
        if (events.size() == EVENT_LIMIT) {
            events.removeFirst();
            omitted = increment(omitted);
        }
        events.addLast(new Event(tick, kind));
        counts.put(kind, increment(counts.getOrDefault(kind, 0L)));
    }

    /** State changes are logged once; packet observations remain individual events. */
    void transition(Kind kind) {
        if (!recording || kind == previousTransition) return;
        Kind prior = previousTransition;
        previousTransition = kind;
        if (kind != null) event(kind);
        else if (prior == Kind.CHUNK_WAIT) event(Kind.CHUNK_READY);
    }

    void finish(Kind kind) {
        if (!recording) return;
        event(kind);
        recording = false;
        previousTransition = null;
    }

    void clear() {
        events.clear();
        counts.clear();
        tick = omitted = 0;
        recording = false;
        previousTransition = null;
    }

    Snapshot snapshot() {
        return new Snapshot(recording, tick, omitted, List.copyOf(events), new EnumMap<>(counts));
    }

    void appendTo(StringBuilder out) {
        Snapshot snapshot = snapshot();
        out.append("\nAuto Tunneler trace (local observations; ticks are client ticks):\n");
        if (snapshot.events().isEmpty()) {
            out.append("No trace. Enable Record Session Trace, then restart Auto Tunneler.\n");
            return;
        }
        out.append(snapshot.recording() ? "Recording" : "Finished")
            .append(" | elapsed ticks: ").append(snapshot.ticks())
            .append(" | events retained: ").append(snapshot.events().size());
        if (snapshot.omitted() != 0) out.append(" | older events omitted: ").append(snapshot.omitted());
        out.append('\n');
        out.append("Matching updates are observations, not proof that an action was accepted.\n");
        out.append("No block coordinates, player names, or packet contents are recorded.\n");
        out.append("Counts include events removed from the timeline:\n");
        for (Kind kind : Kind.values()) {
            Long count = snapshot.counts().get(kind);
            if (count != null) out.append("- ").append(kind.label).append(": ").append(count).append('\n');
        }
        TunnelTraceAnalysis.analyze(snapshot).appendTo(out);
        out.append("Timeline:\n");
        for (Event event : snapshot.events()) out.append("- tick ").append(event.tick()).append(": ")
            .append(event.kind().label).append('\n');
    }

    private static long increment(long value) {
        return value == Long.MAX_VALUE ? value : value + 1;
    }
}
