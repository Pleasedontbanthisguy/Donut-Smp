/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.misc;

import net.minecraft.core.BlockPos;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

/** Session-only observations; a last-seen position does not imply current presence. */
final class PlayerFinderHistory {
    record Sighting(UUID id, String name, BlockPos pos, long time) {
        Sighting {
            if (id == null || name == null || pos == null) throw new IllegalArgumentException("Missing sighting data");
            pos = pos.immutable();
        }
    }

    private final LinkedHashMap<UUID, Sighting> sightings = new LinkedHashMap<>();
    private long lastTime = Long.MIN_VALUE;
    private long evicted;

    boolean observe(Sighting sighting, int capacity) {
        if (sighting == null || capacity < 1) throw new IllegalArgumentException("Invalid sighting or capacity");
        if (sighting.time() < lastTime) return false;
        lastTime = sighting.time();
        sightings.remove(sighting.id());
        sightings.put(sighting.id(), sighting);
        trim(capacity);
        return true;
    }

    void trim(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("Invalid capacity");
        while (sightings.size() > capacity) {
            sightings.pollFirstEntry();
            if (evicted < Long.MAX_VALUE) evicted++;
        }
    }

    void expire(long now, long lifetime) {
        if (lifetime < 0) throw new IllegalArgumentException("Invalid lifetime");
        while (!sightings.isEmpty()) {
            Sighting first = sightings.firstEntry().getValue();
            long age = now - first.time();
            if (now < first.time() || age >= 0 && age < lifetime) break;
            sightings.pollFirstEntry();
        }
    }

    List<Sighting> snapshot() { return List.copyOf(sightings.values()); }
    long evicted() { return evicted; }

    void clear() {
        sightings.clear();
        lastTime = Long.MIN_VALUE;
        evicted = 0;
    }
}
