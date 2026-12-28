/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.Supplier;

/** Retains the nearest visible storage labels with deterministic ties. */
final class StorageLiveLabels {
    record Entry(String name, String detail, double x, double y, double z, double distanceSquared, int color,
                 BlockPos blockPos, ReceivedItemFinder.Source itemSource) {
        Entry { if (blockPos != null) blockPos = blockPos.immutable(); }
    }

    private static final Comparator<Entry> NEAREST = Comparator.comparingDouble(Entry::distanceSquared)
        .thenComparingDouble(Entry::x).thenComparingDouble(Entry::y).thenComparingDouble(Entry::z)
        .thenComparing(Entry::name).thenComparingInt(Entry::color);
    private static final class Candidate {
        private Entry entry;
        private Supplier<String> detail;

        private Candidate(Entry entry, Supplier<String> detail) {
            this.entry = entry;
            this.detail = detail;
        }

        private void materialize() {
            if (detail == null) return;
            String text = detail.get();
            detail = null;
            entry = new Entry(entry.name(), text, entry.x(), entry.y(), entry.z(), entry.distanceSquared(),
                entry.color(), entry.blockPos(), entry.itemSource());
        }
    }

    private final PriorityQueue<Candidate> entries = new PriorityQueue<>((a, b) -> NEAREST.compare(b.entry, a.entry));

    void clear() { entries.clear(); }

    void offer(String name, double x, double y, double z, double distanceSquared, int color, int limit) {
        offer(name, null, x, y, z, distanceSquared, color, limit);
    }

    void offer(String name, Supplier<String> detail, double x, double y, double z, double distanceSquared, int color, int limit) {
        offer(name, detail, x, y, z, distanceSquared, color, limit, null, null);
    }

    void offer(String name, Supplier<String> detail, double x, double y, double z, double distanceSquared, int color, int limit,
               BlockPos blockPos, ReceivedItemFinder.Source itemSource) {
        if (limit <= 0 || name == null || name.isBlank() || !Double.isFinite(x) || !Double.isFinite(y)
            || !Double.isFinite(z) || !Double.isFinite(distanceSquared) || distanceSquared < 0) return;
        Entry candidate = new Entry(name, null, x, y, z, distanceSquared, color, blockPos, itemSource);
        if (entries.size() >= limit && NEAREST.compare(candidate, entries.peek().entry) >= 0) return;
        if (entries.size() >= limit) entries.poll();
        entries.add(new Candidate(candidate, detail));
    }

    static boolean inRange(double distanceSquared, int range) {
        return Double.isFinite(distanceSquared) && distanceSquared >= 0 && range >= 0
            && (range == 0 || distanceSquared <= (double) range * range);
    }

    static boolean sameSource(Entry entry, ReceivedItemFinder.Source source) {
        return entry.blockPos() != null && entry.itemSource() != null && entry.itemSource() == source;
    }

    // Capture the surviving details during the same world-render callback that supplied them.
    void materialize() {
        for (Candidate candidate : entries) candidate.materialize();
    }

    List<Entry> nearestFirst() {
        materialize();
        List<Entry> sorted = new ArrayList<>(entries.size());
        for (Candidate candidate : entries) sorted.add(candidate.entry);
        sorted.sort(NEAREST);
        return sorted;
    }

    static String compactText(Entry entry) {
        long distance = Math.round(Math.sqrt(entry.distanceSquared()));
        return entry.name() + " · " + distance + (distance == 1 ? " block" : " blocks");
    }

    static String compactText(Entry entry, int playerY) {
        String label = compactText(entry);
        return entry.blockPos() == null ? label : label + " · " + verticalOffset(entry.blockPos().getY(), playerY);
    }

    static String verticalOffset(int targetY, int playerY) {
        long difference = (long) targetY - playerY;
        if (difference == 0) return "same level";
        return Math.abs(difference) + (difference > 0 ? " above" : " below");
    }

    static String text(Entry entry) {
        return withDetail(entry, compactText(entry));
    }

    static String withDetail(Entry entry, String label) {
        return entry.detail() == null || entry.detail().isBlank() ? label : label + " · " + entry.detail();
    }
}
