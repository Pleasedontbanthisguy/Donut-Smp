/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** Groups the markers already retained for one chunk, without reading terrain. */
final class ChunkSectionSurvey {
    private ChunkSectionSurvey() {}

    static boolean includes(ChunkInsights.Kind kind) {
        return switch (kind) {
            case STORAGE, SPAWNER, SPIDER, TRIAL_SPAWNER -> true;
            default -> false;
        };
    }

    static List<Band> group(List<ChunkInsights.Marker> markers, boolean partial, int observed) {
        var sections = new TreeMap<Integer, Bounds>();
        int retained = 0;
        for (var marker : markers) {
            if (!includes(marker.kind())) continue;
            retained++;
            sections.computeIfAbsent(marker.pos().getY() >> 4, _ -> new Bounds())
                .add(marker.pos(), marker.kind() == ChunkInsights.Kind.STORAGE);
        }
        boolean sampled = retained < observed;
        var bands = new ArrayList<Band>(sections.size());
        sections.forEach((section, bounds) -> bands.add(bounds.finish(section << 4, partial, sampled)));
        return List.copyOf(bands);
    }

    record Band(BlockPos min, BlockPos max, int storage, int spawners, String label) {}

    private static final class Bounds {
        private int x1 = Integer.MAX_VALUE, y1 = Integer.MAX_VALUE, z1 = Integer.MAX_VALUE;
        private int x2 = Integer.MIN_VALUE, y2 = Integer.MIN_VALUE, z2 = Integer.MIN_VALUE;
        private int storage, spawners;

        void add(BlockPos pos, boolean container) {
            x1 = Math.min(x1, pos.getX()); x2 = Math.max(x2, pos.getX());
            y1 = Math.min(y1, pos.getY()); y2 = Math.max(y2, pos.getY());
            z1 = Math.min(z1, pos.getZ()); z2 = Math.max(z2, pos.getZ());
            if (container) storage++;
            else spawners++;
        }

        Band finish(int floor, boolean partial, boolean sampled) {
            String storageText = storage == 0 ? "" : storage + " storage";
            String spawnerText = spawners == 0 ? "" : spawners + (spawners == 1 ? " spawner" : " spawners");
            String label = storageText + (storage > 0 && spawners > 0 ? " + " : "") + spawnerText
                + " | Y " + floor + " to " + (floor + 15);
            if (sampled) label += " | sampled";
            if (partial) label += " | preview";
            return new Band(new BlockPos(x1, y1, z1), new BlockPos(x2, y2, z2), storage, spawners, label);
        }
    }
}
