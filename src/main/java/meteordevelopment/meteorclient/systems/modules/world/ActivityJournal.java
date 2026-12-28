/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;

import java.util.LinkedHashMap;
import java.util.List;

/** Recent observations received by this client; entries are not claims about current world state. */
final class ActivityJournal {
    enum Kind {
        TRACKED_PLAYER("Tracked player observed", 5),
        TRACKED_BREAK("Tracked player break report", 5),
        BREAK_REPORT("Break report", 3),
        STORAGE_ACTION("Storage action report", 3),
        STORAGE_SOUND("Storage sound", 2),
        ADDED("Block added", 2),
        REMOVED("Block removed", 2),
        REPLACED("Block replaced", 2),
        CIRCUIT("Redstone state change", 1),
        REPORTED_STORAGE("Storage state reported", 3),
        REPORTED_FIXTURE("Fixture state reported", 2),
        TERRAIN_LEAD("Possible terrain lead", 2);

        final String label;
        final int weight;

        Kind(String label, int weight) {
            this.label = label;
            this.weight = weight;
        }
    }

    record Observation(Kind kind, BlockPos position, long time, boolean unloaded) {
        Observation {
            if (kind == null || position == null) throw new IllegalArgumentException("Missing observation data");
            position = position.immutable();
        }
    }

    private record Key(Kind kind, int x, int y, int z) {
        static Key of(Observation observation) {
            BlockPos pos = observation.position();
            // Repeated samples of a tracked player in the same region refresh one observation.
            if (observation.kind() == Kind.TRACKED_PLAYER) {
                return new Key(observation.kind(), pos.getX() >> 4, pos.getY() >> 5, pos.getZ() >> 4);
            }
            return new Key(observation.kind(), pos.getX(), pos.getY(), pos.getZ());
        }
    }

    private final LinkedHashMap<Key, Observation> entries = new LinkedHashMap<>();
    private long lastTime = Long.MIN_VALUE;
    private long evicted;
    private long revision;

    boolean record(Observation observation, int capacity) {
        if (observation == null || capacity < 1) throw new IllegalArgumentException("Invalid observation or capacity");
        // Expiry relies on insertion order matching monotonic receipt time.
        if (observation.time() < lastTime) return false;
        lastTime = observation.time();
        Key key = Key.of(observation);
        entries.remove(key);
        entries.put(key, observation);
        trim(capacity);
        revision++;
        return true;
    }

    void trim(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("Invalid capacity");
        while (entries.size() > capacity) {
            entries.pollFirstEntry();
            if (evicted < Long.MAX_VALUE) evicted++;
            revision++;
        }
    }

    void expire(long now, long lifetime) {
        if (lifetime < 0) throw new IllegalArgumentException("Invalid lifetime");
        while (!entries.isEmpty()) {
            Observation first = entries.firstEntry().getValue();
            long elapsed = now - first.time();
            if (now < first.time() || elapsed >= 0 && elapsed < lifetime) break;
            entries.pollFirstEntry();
            revision++;
        }
    }

    List<Observation> snapshot() {
        return List.copyOf(entries.values());
    }

    List<Observation> newestFirst() {
        return List.copyOf(entries.sequencedValues().reversed());
    }

    int size() { return entries.size(); }
    long evicted() { return evicted; }
    long revision() { return revision; }

    void clear() {
        entries.clear();
        lastTime = Long.MIN_VALUE;
        evicted = 0;
        revision++;
    }
}
