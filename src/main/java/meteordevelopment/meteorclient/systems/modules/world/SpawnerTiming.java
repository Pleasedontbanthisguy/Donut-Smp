/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.MeteorClient;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Collects bounded timing samples on the client thread; writes logs only when stopped. */
final class SpawnerTiming {
    private static final int MAX_CHUNKS = 1024;
    enum Part { BlockUpdate, ChunkLoad, ChunkRemoval, Scan, Outline, FrameInterval }

    private record Stamp(long nanos, String thread) {
        static Stamp at(long nanos) { return new Stamp(nanos, Thread.currentThread().getName()); }

        @Override public String toString() { return nanos + "@" + thread; }
    }

    private static final class ChunkSample {
        final Stamp chunkEvent, enqueued;
        final int ahead;
        final Map<BlockPos, Stamp> targetOutlines;
        Stamp scanStart, scanEnd, outlineVisible;
        long cpu;

        ChunkSample(long chunkEvent, long enqueued, int ahead, boolean target) {
            this.chunkEvent = Stamp.at(chunkEvent);
            this.enqueued = Stamp.at(enqueued);
            this.ahead = ahead;
            targetOutlines = target ? new LinkedHashMap<>() : Map.of();
        }

        String format(ChunkPos pos, boolean target) {
            String line = String.format(Locale.ROOT,
                "Spawner chunk %d,%d%s: ahead=%d, queue wait=%s, scan span=%s, scan CPU=%.3f ms, outline minus scan end=%s, chunk to first outline=%s",
                pos.x(), pos.z(), target ? " (target)" : "", ahead, duration(enqueued, scanStart), duration(scanStart, scanEnd),
                cpu / 1_000_000.0, duration(scanEnd, outlineVisible), duration(enqueued, outlineVisible));
            return target ? line + ", chunkEvent=" + chunkEvent + ", enqueued=" + enqueued + ", scanStart=" + scanStart
                + ", scanEnd=" + scanEnd + ", outlineVisible=" + outlineVisible
                + ", spawnerOutlines=" + targetOutlines.entrySet().stream()
                    .map(entry -> entry.getKey().toShortString() + "=" + entry.getValue()).toList() : line;
        }
    }

    private final ChunkPos target;
    private final Map<ChunkPos, ChunkSample> chunks = new LinkedHashMap<>();
    private final long[] counts = new long[Part.values().length];
    private final long[] totals = new long[counts.length];
    private final long[] peaks = new long[counts.length];
    private long previousFrame;
    private int arrivals, dropped, peakPending, idleTicks;

    SpawnerTiming(ChunkPos target) { this.target = target; }

    void record(Part part, long elapsed) {
        int index = part.ordinal();
        counts[index]++;
        totals[index] += elapsed;
        peaks[index] = Math.max(peaks[index], elapsed);
    }

    void queued(ChunkPos pos, int ahead, long chunkEvent, long enqueued) {
        if (target.equals(pos)) arrivals++;
        else if (chunks.size() >= MAX_CHUNKS && !chunks.containsKey(pos)) {
            dropped++;
            return;
        }
        chunks.put(pos, new ChunkSample(chunkEvent, enqueued, ahead, target.equals(pos)));
    }

    void service(ChunkPos pos, long now) {
        var sample = chunks.get(pos);
        if (sample != null && sample.scanStart == null) sample.scanStart = Stamp.at(now);
    }

    void work(ChunkPos pos, long elapsed) {
        var sample = chunks.get(pos);
        if (sample != null) sample.cpu += elapsed;
    }

    void finish(ChunkPos pos, long now) {
        var sample = chunks.get(pos);
        if (sample != null) sample.scanEnd = Stamp.at(now);
    }

    void outline(BlockPos pos, long now) {
        ChunkPos chunk = ChunkPos.containing(pos);
        var sample = chunks.get(chunk);
        if (sample == null) return;
        if (sample.outlineVisible == null) sample.outlineVisible = Stamp.at(now);
        if (target.equals(chunk) && sample.targetOutlines.size() < 128 && !sample.targetOutlines.containsKey(pos)) {
            sample.targetOutlines.put(pos, Stamp.at(now));
        }
    }

    void tick(int pending) {
        if (pending == 0) idleTicks++;
        peakPending = Math.max(peakPending, pending);
    }

    void frame(long now) {
        if (previousFrame != 0) record(Part.FrameInterval, now - previousFrame);
        previousFrame = now;
    }

    String log(int pending, boolean priority) {
        StringBuilder report = new StringBuilder("Spawner Finder timing: priority=").append(priority)
            .append(", pending=").append(pending).append(", peak pending=").append(peakPending)
            .append(", empty queue ticks=").append(idleTicks).append(", target chunk loads=").append(arrivals)
            .append(", chunk samples dropped=").append(dropped);
        for (Part part : Part.values()) {
            int index = part.ordinal();
            if (counts[index] == 0) continue;
            report.append(String.format(Locale.ROOT, "%n%s: %d samples, avg %.3f ms, max %.3f ms", part,
                counts[index], totals[index] / (double) counts[index] / 1_000_000, peaks[index] / 1_000_000.0));
        }
        MeteorClient.LOG.info("{}", report);
        String targetLine = "";
        for (var entry : chunks.entrySet()) {
            boolean isTarget = target.equals(entry.getKey());
            String line = entry.getValue().format(entry.getKey(), isTarget);
            MeteorClient.LOG.info("{}", line);
            if (isTarget) targetLine = line;
        }
        return report.append('\n').append(targetLine).toString();
    }

    private static String duration(Stamp start, Stamp end) {
        return start == null || end == null ? "not observed" : String.format(Locale.ROOT, "%.3f ms", (end.nanos() - start.nanos()) / 1_000_000.0);
    }
}
