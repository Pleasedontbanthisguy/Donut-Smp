/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.utils.world;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.PreInit;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;

import java.util.function.IntUnaryOperator;

/** Shares block-scan work between clients without carrying callbacks across ticks. */
public final class SharedScanScheduler {
    public enum Source { CHUNK_INSIGHTS, STORAGE }

    private static final int SLICE = 512;
    private static final SharedScanScheduler INSTANCE = new SharedScanScheduler();
    private final Slot[] slots = {new Slot(), new Slot()};
    private int first;

    private static final class Slot {
        int limit, used;
        IntUnaryOperator scan;
        Runnable finished;

        void clear() {
            limit = used = 0;
            scan = null;
            finished = null;
        }
    }

    @PreInit
    public static void init() {
        MeteorClient.EVENT_BUS.subscribe(INSTANCE);
    }

    public static void submit(Source source, int limit, IntUnaryOperator scan, Runnable finished) {
        INSTANCE.offer(source, limit, scan, finished);
    }

    void offer(Source source, int limit, IntUnaryOperator scan, Runnable finished) {
        if (source == null || limit <= 0 || scan == null || finished == null) throw new IllegalArgumentException("Invalid scan request");
        Slot slot = slots[source.ordinal()];
        if (slot.scan != null) throw new IllegalStateException("Duplicate scan request");
        slot.limit = limit;
        slot.scan = scan;
        slot.finished = finished;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void beginTick(TickEvent.Post event) {
        clear();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void endTick(TickEvent.Post event) {
        runTick();
    }

    void runTick() {
        int remaining = Math.max(slots[0].limit, slots[1].limit);
        int current = first;
        first = (first + 1) % slots.length;
        try {
            while (remaining > 0 && (slots[0].scan != null || slots[1].scan != null)) {
                Slot slot = slots[current];
                current = (current + 1) % slots.length;
                if (slot.scan == null) continue;
                int quota = Math.min(SLICE, Math.min(remaining, slot.limit - slot.used));
                int used = slot.scan.applyAsInt(quota);
                if (used < 0 || used > quota) throw new IllegalStateException("Scan exceeded its work slice");
                slot.used += used;
                remaining -= used;
                // A short slice means this scan has no more work this tick.
                if (used < quota || slot.used == slot.limit) slot.scan = null;
            }
            for (Slot slot : slots) if (slot.finished != null) slot.finished.run();
        } finally {
            clear();
        }
    }

    private void clear() {
        for (Slot slot : slots) slot.clear();
    }
}
