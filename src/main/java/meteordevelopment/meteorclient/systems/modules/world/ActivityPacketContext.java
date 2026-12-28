/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;

import java.util.EnumSet;
import java.util.LinkedHashMap;

/** Short-lived packet context, kept separate from the primary observation journal. */
final class ActivityPacketContext {
    static final long WINDOW_MS = 10_000;
    private static final int CAPACITY = 512;

    enum Kind {
        BLOCK_PARTICLE("Block particle report"),
        BLOCK_LIGHT("Block light update");

        final String label;
        Kind(String label) { this.label = label; }
    }

    private record Key(Kind kind, int x, int y, int z) {
        static Key at(Kind kind, BlockPos pos) {
            return new Key(kind, pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
        }
    }

    private final LinkedHashMap<Key, Long> reports = new LinkedHashMap<>();

    void record(Kind kind, BlockPos pos, long time) {
        Key key = Key.at(kind, pos);
        reports.remove(key);
        reports.put(key, time);
        if (reports.size() > CAPACITY) reports.pollFirstEntry();
    }

    void addMatches(ActivityJournal.Observation observation, long now, EnumSet<Kind> result) {
        if (observation.unloaded()) return;
        for (Kind kind : Kind.values()) {
            Long received = reports.get(Key.at(kind, observation.position()));
            if (received != null && received <= now && now - received <= WINDOW_MS
                && Math.max(received, observation.time()) - Math.min(received, observation.time()) <= WINDOW_MS) {
                result.add(kind);
            }
        }
    }

    void clear() { reports.clear(); }
}
