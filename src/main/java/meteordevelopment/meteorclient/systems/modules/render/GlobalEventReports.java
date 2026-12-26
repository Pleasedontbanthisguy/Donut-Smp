/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.LevelEvent;

import java.util.ArrayDeque;

/** Global event positions can be listener-relative audio positions, not event locations. */
final class GlobalEventReports {
    private static final int CAPACITY = 8;
    private static final double MIN_DIRECTION_DISTANCE = 2;
    private final ArrayDeque<Report> reports = new ArrayDeque<>(CAPACITY);

    record Report(String name, double dx, double dz, long receivedAt) {
        boolean hasDirection() { return Double.isFinite(dx) && Double.isFinite(dz); }
    }

    void add(int event, BlockPos position, double playerX, double playerZ, long now) {
        if (position == null || !Double.isFinite(playerX) || !Double.isFinite(playerZ)) return;
        double dx = position.getX() + 0.5 - playerX;
        double dz = position.getZ() + 0.5 - playerZ;
        double distance = Math.hypot(dx, dz);
        // Vanilla sends the listener's own position for events from another dimension.
        // Small differences can also be caused by packet quantization and latency.
        if (!Double.isFinite(distance) || distance < MIN_DIRECTION_DISTANCE) {
            dx = Double.NaN;
            dz = Double.NaN;
        } else {
            dx /= distance;
            dz /= distance;
        }
        if (reports.size() == CAPACITY) reports.removeFirst();
        reports.addLast(new Report(name(event), dx, dz, now));
    }

    static String name(int event) {
        return switch (event) {
            case LevelEvent.SOUND_WITHER_BOSS_SPAWN -> "Wither spawn";
            case LevelEvent.SOUND_DRAGON_DEATH -> "Dragon death";
            case LevelEvent.SOUND_END_PORTAL_SPAWN -> "End portal opened";
            default -> "Global event " + event;
        };
    }

    static String describe(Report report, double cameraYaw, long now) {
        String direction = report.hasDirection() && Double.isFinite(cameraYaw)
            ? "~" + MapTargets.direction(MapTargets.bearing(report.dx(), report.dz(), cameraYaw))
            : "No direction";
        long seconds = Math.max(0, now - report.receivedAt()) / 1_000_000_000L;
        return report.name() + " · " + direction + " · " + seconds + "s · origin ?";
    }

    void expire(long now, long lifetime) {
        while (!reports.isEmpty() && now - reports.getFirst().receivedAt() >= lifetime) reports.removeFirst();
    }

    void clear() { reports.clear(); }
    boolean isEmpty() { return reports.isEmpty(); }
    int size() { return reports.size(); }
    Iterable<Report> newestFirst() { return () -> reports.descendingIterator(); }
}
