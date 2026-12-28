/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Groups observations in 16 by 32 by 16 block regions without joining distant activity. */
final class ActivityRegions {
    enum Order { Strongest, Newest, Nearest }

    record Key(int chunkX, int bandY, int chunkZ) implements Comparable<Key> {
        static Key of(BlockPos pos) {
            return new Key(pos.getX() >> 4, pos.getY() >> 5, pos.getZ() >> 4);
        }

        @Override
        public int compareTo(Key other) {
            int x = Integer.compare(chunkX, other.chunkX);
            if (x != 0) return x;
            int y = Integer.compare(bandY, other.bandY);
            return y != 0 ? y : Integer.compare(chunkZ, other.chunkZ);
        }
    }

    record Region(Key key, BlockPos anchor, int score, int observations, int unloaded,
                  long latest, Map<ActivityJournal.Kind, Integer> kinds, Set<ActivityPacketContext.Kind> context) {
        Region {
            anchor = anchor.immutable();
            kinds = Map.copyOf(kinds);
            context = Set.copyOf(context);
        }

        int categories() { return kinds.size(); }
    }

    private static final Comparator<Region> STRONGEST = Comparator.comparingInt(Region::score).reversed()
        .thenComparing(Comparator.comparingLong(Region::latest).reversed())
        .thenComparing(Region::key);

    private static final class Accumulator {
        final Key key;
        final EnumMap<ActivityJournal.Kind, Integer> kinds = new EnumMap<>(ActivityJournal.Kind.class);
        final EnumSet<ActivityPacketContext.Kind> context = EnumSet.noneOf(ActivityPacketContext.Kind.class);
        BlockPos anchor;
        long latest = Long.MIN_VALUE;
        int count;
        int unloaded;

        Accumulator(Key key) { this.key = key; }

        void add(ActivityJournal.Observation observation) {
            kinds.merge(observation.kind(), 1, Integer::sum);
            count++;
            if (observation.unloaded()) unloaded++;
            if (anchor == null || observation.time() > latest
                || observation.time() == latest && before(observation.position(), anchor)) {
                anchor = observation.position();
                latest = observation.time();
            }
        }

        Region finish() {
            int score = 0;
            for (var entry : kinds.entrySet()) {
                // Limit repeated reports of one kind so a busy machine cannot grow without bound.
                score += Math.min(3, entry.getValue()) * entry.getKey().weight;
            }
            return new Region(key, anchor, score + context.size(), count, unloaded, latest, kinds, context);
        }
    }

    private ActivityRegions() {}

    static List<Region> collect(List<ActivityJournal.Observation> observations) {
        return collect(observations, null, 0);
    }

    static List<Region> collect(List<ActivityJournal.Observation> observations, ActivityPacketContext context, long now) {
        Map<Key, Accumulator> groups = new TreeMap<>();
        for (ActivityJournal.Observation observation : observations) {
            if (observation == null) continue;
            Key key = Key.of(observation.position());
            Accumulator group = groups.computeIfAbsent(key, Accumulator::new);
            group.add(observation);
            if (context != null) context.addMatches(observation, now, group.context);
        }
        List<Region> regions = new ArrayList<>(groups.size());
        for (Accumulator group : groups.values()) regions.add(group.finish());
        return List.copyOf(regions);
    }

    static List<Region> select(List<Region> regions, Order order, int minimumScore, int minimumKinds,
                               double x, double y, double z, int maximumDistance) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return List.of();
        List<Region> selected = new ArrayList<>();
        double maximumSquared = (double) maximumDistance * maximumDistance;
        for (Region region : regions) {
            if (region.score() < minimumScore || region.categories() < minimumKinds) continue;
            if (maximumDistance > 0 && distanceSquared(region.anchor(), x, y, z) > maximumSquared) continue;
            selected.add(region);
        }
        Comparator<Region> comparator = switch (order) {
            case Strongest -> STRONGEST;
            case Newest -> Comparator.comparingLong(Region::latest).reversed().thenComparing(STRONGEST);
            case Nearest -> Comparator.comparingDouble((Region region) -> distanceSquared(region.anchor(), x, y, z))
                .thenComparing(STRONGEST);
        };
        selected.sort(comparator);
        return List.copyOf(selected);
    }

    static double distanceSquared(BlockPos pos, double x, double y, double z) {
        double dx = pos.getX() + 0.5 - x;
        double dy = pos.getY() + 0.5 - y;
        double dz = pos.getZ() + 0.5 - z;
        return dx * dx + dy * dy + dz * dz;
    }

    static String evidence(Region region) {
        List<String> descriptions = new ArrayList<>();
        for (ActivityJournal.Kind kind : ActivityJournal.Kind.values()) {
            int count = region.kinds().getOrDefault(kind, 0);
            if (count > 0) descriptions.add(kind.label + " ×" + count);
        }
        return String.join(", ", descriptions);
    }

    static String contextEvidence(Region region) {
        List<String> descriptions = new ArrayList<>();
        for (ActivityPacketContext.Kind kind : ActivityPacketContext.Kind.values()) {
            if (region.context().contains(kind)) descriptions.add(kind.label);
        }
        return String.join(", ", descriptions);
    }

    static String age(long now, long time) {
        long elapsed = now < time ? 0 : now - time;
        if (elapsed < 0) elapsed = Long.MAX_VALUE;
        long seconds = elapsed / 1000;
        if (seconds < 60) return seconds + "s";
        return seconds / 60 + "m " + seconds % 60 + "s";
    }

    private static boolean before(BlockPos a, BlockPos b) {
        if (a.getX() != b.getX()) return a.getX() < b.getX();
        if (a.getY() != b.getY()) return a.getY() < b.getY();
        return a.getZ() < b.getZ();
    }
}
