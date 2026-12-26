/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.render;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Consumer;

/** Summarizes received block-light sections without inferring the light source. */
final class UnloadedLightReports {
    static final int BYTES_PER_SECTION = 2048;

    static Result decode(BitSet dataMask, BitSet emptyMask, List<byte[]> data, int minSection, int sectionCount, int budget) {
        List<Section> sections = new ArrayList<>();
        int used = 0;
        int dataIndex = 0;
        // Vanilla maps mask bit zero to the light engine's minimum section, including padding.
        for (int bit = 0; bit < sectionCount && used < budget; bit++) {
            boolean hasData = dataMask.get(bit);
            if (!hasData && !emptyMask.get(bit)) continue;
            used++;
            if (hasData) {
                // Array order follows set data bits. Vanilla gives data precedence over the empty mask.
                if (dataIndex >= data.size()) break;
                byte[] bytes = data.get(dataIndex++);
                if (bytes == null || bytes.length != BYTES_PER_SECTION) continue;
                sections.add(summarize(minSection + bit, bytes));
            } else {
                sections.add(new Section(minSection + bit, 0, 0));
            }
        }
        return new Result(List.copyOf(sections), used);
    }

    record Section(int y, int litCells, int maximum) {}
    record Result(List<Section> sections, int sectionsUsed) {}

    private static Section summarize(int y, byte[] bytes) {
        int lit = 0, maximum = 0;
        if (bytes != null) for (byte value : bytes) {
            int low = value & 15, high = (value & 255) >>> 4;
            if (low != 0) lit++;
            if (high != 0) lit++;
            maximum = Math.max(maximum, Math.max(low, high));
        }
        return new Section(y, lit, maximum);
    }

    record Position(int chunkX, int sectionY, int chunkZ) {}
    record Report(Position position, int litCells, int maximum, long receivedAt) {}

    /** Bounded backlog; newer reports for the same section supersede queued older ones. */
    static final class PendingQueue {
        private record Pending(byte[] data, long receivedAt) {}
        private final int capacity;
        private final LinkedHashMap<Position, Pending> pending = new LinkedHashMap<>();

        PendingQueue(int capacity) {
            if (capacity < 1) throw new IllegalArgumentException("capacity must be positive");
            this.capacity = capacity;
        }

        int offer(int chunkX, int chunkZ, BitSet dataMask, BitSet emptyMask, List<byte[]> data,
                  int minSection, int sectionCount, int budget, long receivedAt) {
            int dataIndex = 0, used = 0;
            for (int bit = 0; bit < sectionCount && used < budget; bit++) {
                boolean hasData = dataMask.get(bit);
                if (!hasData && !emptyMask.get(bit)) continue;
                used++;
                byte[] bytes = null;
                if (hasData) {
                    if (dataIndex >= data.size()) break;
                    byte[] supplied = data.get(dataIndex++);
                    if (supplied == null || supplied.length != BYTES_PER_SECTION) continue;
                    bytes = supplied.clone();
                }
                long y = (long) minSection + bit;
                if (y < Integer.MIN_VALUE || y > Integer.MAX_VALUE) continue;
                Position key = new Position(chunkX, (int) y, chunkZ);
                pending.remove(key);
                if (pending.size() >= capacity) pending.pollFirstEntry();
                pending.put(key, new Pending(bytes, receivedAt));
            }
            return used;
        }

        int drain(int budget, long now, long lifetime, Consumer<Report> consumer) {
            int used = 0;
            while (used < budget && !pending.isEmpty()) {
                var entry = pending.pollFirstEntry();
                used++;
                Pending value = entry.getValue();
                if (now - value.receivedAt() >= lifetime) continue;
                Section section = summarize(entry.getKey().sectionY(), value.data());
                consumer.accept(new Report(entry.getKey(), section.litCells(), section.maximum(), value.receivedAt()));
            }
            return used;
        }

        int size() { return pending.size(); }
        void clear() { pending.clear(); }
    }
}
