/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.PriorityQueue;
import java.util.UUID;

/** A bounded snapshot of item stacks explicitly present in client-tracked data. */
final class ReceivedItemFinder {
    static final int MAX_QUERY_LENGTH = 128;
    static final int MAX_QUERY_TERMS = 8;
    static final int MAX_NAME_LENGTH = 64;
    static final int MAX_SOURCES = 512;
    static final int MAX_RESULTS = 128;

    enum Source {
        Shelf("Shelf"),
        Campfire("Campfire"),
        ShulkerItem("Shulker item");

        final String label;

        Source(String label) {
            this.label = label;
        }
    }

    enum SourceFilter {
        All,
        Shelves,
        Campfires,
        ShulkerItems;

        boolean accepts(Source source) {
            return switch (this) {
                case All -> true;
                case Shelves -> source == Source.Shelf;
                case Campfires -> source == Source.Campfire;
                case ShulkerItems -> source == Source.ShulkerItem;
            };
        }
    }

    record Entry(Source source, BlockPos pos, String itemId, String itemName, int count, double distanceSquared) {
        Entry {
            pos = pos.immutable();
        }
    }

    record Snapshot(List<Entry> entries, int searchedSources, int omittedMatches, boolean partial, long observedAt) {
        Snapshot {
            entries = List.copyOf(entries);
        }
    }

    record SourceCandidate<T>(Source source, BlockPos pos, UUID entityId, double distanceSquared, T value) {
        SourceCandidate { pos = pos.immutable(); }
    }

    /** Retains the nearest eligible sources without holding references to every loaded source. */
    static final class SourceSelector<T> {
        private final SourceFilter filter;
        private final double x, y, z, rangeSquared;
        private final Comparator<SourceCandidate<T>> nearestOrder = Comparator
            .comparingDouble((SourceCandidate<T> candidate) -> candidate.distanceSquared())
            .thenComparingInt(candidate -> candidate.pos().getX())
            .thenComparingInt(candidate -> candidate.pos().getY())
            .thenComparingInt(candidate -> candidate.pos().getZ())
            .thenComparing(SourceCandidate::source)
            .thenComparing(SourceCandidate::entityId, Comparator.nullsFirst(Comparator.naturalOrder()));
        private final PriorityQueue<SourceCandidate<T>> nearest = new PriorityQueue<>(MAX_SOURCES, nearestOrder.reversed());
        private boolean partial;

        private SourceSelector(SourceFilter filter, double x, double y, double z, double rangeSquared) {
            this.filter = filter;
            this.x = x;
            this.y = y;
            this.z = z;
            this.rangeSquared = rangeSquared;
        }

        void offer(Source source, BlockPos pos, UUID entityId, T value) {
            if (source == null || pos == null || value == null || !filter.accepts(source)) return;
            double dx = pos.getX() + 0.5 - x, dy = pos.getY() + 0.5 - y, dz = pos.getZ() + 0.5 - z;
            double distance = dx * dx + dy * dy + dz * dz;
            if (!Double.isFinite(distance) || distance > rangeSquared) return;
            var candidate = new SourceCandidate<>(source, pos, entityId, distance, value);
            if (nearest.size() < MAX_SOURCES) nearest.add(candidate);
            else {
                partial = true;
                if (nearestOrder.compare(candidate, nearest.peek()) < 0) {
                    nearest.poll();
                    nearest.add(candidate);
                }
            }
        }

        boolean partial() { return partial; }

        List<SourceCandidate<T>> nearestFirst() {
            var sorted = new ArrayList<>(nearest);
            sorted.sort(nearestOrder);
            return sorted;
        }
    }

    private static final Comparator<Entry> NEAREST = Comparator.comparingDouble(Entry::distanceSquared)
        .thenComparingInt(entry -> entry.pos().getX())
        .thenComparingInt(entry -> entry.pos().getY())
        .thenComparingInt(entry -> entry.pos().getZ())
        .thenComparing(Entry::source)
        .thenComparing(Entry::itemId)
        .thenComparing(Entry::itemName)
        .thenComparingInt(Entry::count);

    private ReceivedItemFinder() {}

    static final class Query {
        private final List<String> terms;

        Query(String text) {
            String safe = text == null ? "" : text.strip();
            int end = safe.offsetByCodePoints(0, Math.min(safe.codePointCount(0, safe.length()), MAX_QUERY_LENGTH));
            safe = safe.substring(0, end).toLowerCase(Locale.ROOT);
            List<String> parsed = new ArrayList<>();
            for (String term : safe.split("\\s+")) {
                if (!term.isEmpty() && parsed.size() < MAX_QUERY_TERMS) parsed.add(term);
            }
            terms = List.copyOf(parsed);
        }

        boolean matches(String id, String name) {
            String searchableId = id.toLowerCase(Locale.ROOT).replace('_', ' ');
            String searchableName = name.toLowerCase(Locale.ROOT);
            for (String term : terms) {
                String normalized = term.replace('_', ' ');
                if (!searchableId.contains(normalized) && !searchableName.contains(normalized)) return false;
            }
            return true;
        }
    }

    static final class Collector {
        private final Query query;
        private final SourceFilter filter;
        private final int limit;
        private final double x, y, z;
        private final double rangeSquared;
        private final PriorityQueue<Entry> nearest;
        private int sources;
        private int omitted;
        private boolean partial;

        Collector(String query, SourceFilter filter, int limit, double x, double y, double z, int range) {
            if (filter == null || limit < 1 || limit > MAX_RESULTS || range < 1
                || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                throw new IllegalArgumentException("Invalid received item query");
            }
            this.query = new Query(query);
            this.filter = filter;
            this.limit = limit;
            this.x = x;
            this.y = y;
            this.z = z;
            this.rangeSquared = (double) range * range;
            nearest = new PriorityQueue<>(limit, NEAREST.reversed());
        }

        <T> SourceSelector<T> selectSources() {
            return new SourceSelector<>(filter, x, y, z, rangeSquared);
        }

        boolean beginSource(Source source, BlockPos pos) {
            if (source == null || pos == null || !filter.accepts(source)) return false;
            double dx = pos.getX() + 0.5 - x;
            double dy = pos.getY() + 0.5 - y;
            double dz = pos.getZ() + 0.5 - z;
            if (dx * dx + dy * dy + dz * dz > rangeSquared) return false;
            if (sources >= MAX_SOURCES) {
                partial = true;
                return false;
            }
            sources++;
            return true;
        }

        void offer(Source source, BlockPos pos, String id, String name, int count) {
            if (source == null || pos == null || id == null || id.isBlank() || count <= 0) return;
            String safeId = clean(id, MAX_QUERY_LENGTH);
            String safeName = clean(name, MAX_NAME_LENGTH);
            if (!query.matches(safeId, safeName)) return;
            double dx = pos.getX() + 0.5 - x;
            double dy = pos.getY() + 0.5 - y;
            double dz = pos.getZ() + 0.5 - z;
            double distance = dx * dx + dy * dy + dz * dz;
            if (!Double.isFinite(distance) || distance > rangeSquared) return;
            Entry entry = new Entry(source, pos, safeId, safeName, count, distance);
            if (nearest.size() < limit) {
                nearest.add(entry);
            } else {
                omitted++;
                if (NEAREST.compare(entry, nearest.peek()) < 0) {
                    nearest.poll();
                    nearest.add(entry);
                }
            }
        }

        void markPartial() {
            partial = true;
        }

        Snapshot finish(long now) {
            List<Entry> ordered = new ArrayList<>(nearest);
            ordered.sort(NEAREST);
            return new Snapshot(ordered, sources, omitted, partial, now);
        }
    }

    static boolean fresh(long observedAt, long now, long maxAge) {
        long age = now - observedAt;
        return maxAge > 0 && age >= 0 && age < maxAge;
    }

    static String clean(String value, int maxCodePoints) {
        if (value == null || value.isBlank()) return "Item";
        StringBuilder out = new StringBuilder();
        int used = 0;
        boolean space = false;
        for (int offset = 0; offset < value.length();) {
            int cp = value.codePointAt(offset);
            offset += Character.charCount(cp);
            if (Character.isISOControl(cp) || Character.isWhitespace(cp)) {
                space = !out.isEmpty();
                continue;
            }
            if (used == maxCodePoints) {
                out.append('…');
                break;
            }
            if (space) out.append(' ');
            space = false;
            out.appendCodePoint(cp);
            used++;
        }
        return out.isEmpty() ? "Item" : out.toString();
    }
}
