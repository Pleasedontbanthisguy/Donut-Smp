/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.LinkedHashMap;
import java.util.List;

/** Bounded history of server-reported effects; packets do not authenticate their cause. */
final class SpawnerSignals {
    static final int CAPACITY = 512;

    enum Kind {
        RESET("Spawner reset event"),
        SPAWN_EFFECT("Spawner spawn effect"),
        TRIAL_SPAWN_EFFECT("Trial spawner spawn effect"),
        TRIAL_DETECTION_EFFECT("Trial player-detection effect"),
        OMINOUS_DETECTION_EFFECT("Ominous trial player-detection effect"),
        CHUNK_NORMAL("Server-reported spawner (chunk state differs)"),
        CHUNK_TRIAL("Server-reported trial spawner (chunk state differs)"),
        DATA_NORMAL("Server-reported spawner data (unverified)"),
        DATA_TRIAL("Server-reported trial spawner data (unverified)");

        final String label;
        Kind(String label) { this.label = label; }
    }

    record Report(Kind kind, BlockPos pos, long time, int data, int count) {
        Report { pos = pos.immutable(); }
    }
    private record Key(Kind kind, BlockPos pos) {}

    private final LinkedHashMap<Key, Report> reports = new LinkedHashMap<>();
    private long lastTime = Long.MIN_VALUE;
    private long evicted;

    static Kind classify(ClientboundBlockEventPacket packet) {
        return packet != null && packet.getBlock() == Blocks.SPAWNER && packet.getB0() == 1 ? Kind.RESET : null;
    }

    static Kind classifyData(BlockEntityType<?> type) {
        if (type == BlockEntityTypes.MOB_SPAWNER) return Kind.DATA_NORMAL;
        if (type == BlockEntityTypes.TRIAL_SPAWNER) return Kind.DATA_TRIAL;
        return null;
    }

    static Kind classify(ClientboundLevelEventPacket packet) {
        if (packet == null || packet.isGlobalEvent()) return null;
        return switch (packet.getType()) {
            case LevelEvent.PARTICLES_MOBBLOCK_SPAWN -> Kind.SPAWN_EFFECT;
            case LevelEvent.PARTICLES_TRIAL_SPAWNER_SPAWN -> Kind.TRIAL_SPAWN_EFFECT;
            case LevelEvent.PARTICLES_TRIAL_SPAWNER_DETECT_PLAYER -> Kind.TRIAL_DETECTION_EFFECT;
            case LevelEvent.PARTICLES_TRIAL_SPAWNER_DETECT_PLAYER_OMINOUS -> Kind.OMINOUS_DETECTION_EFFECT;
            default -> null;
        };
    }

    void record(Kind kind, BlockPos pos, int data, long time) {
        if (kind == null || pos == null || time < lastTime) return;
        lastTime = time;
        BlockPos immutable = pos.immutable();
        Key key = new Key(kind, immutable);
        Report previous = reports.remove(key);
        if (previous == null && reports.size() == CAPACITY) {
            reports.pollFirstEntry();
            if (evicted < Long.MAX_VALUE) evicted++;
        }
        int count = previous == null ? 1 : previous.count() == Integer.MAX_VALUE ? Integer.MAX_VALUE : previous.count() + 1;
        reports.put(key, new Report(kind, immutable, time, data, count));
    }

    void expire(long now, long lifetime) {
        if (lifetime < 0) throw new IllegalArgumentException("Invalid lifetime");
        while (!reports.isEmpty()) {
            var first = reports.firstEntry().getValue();
            long elapsed = now - first.time();
            if (now < first.time() || elapsed >= 0 && elapsed < lifetime) break;
            reports.pollFirstEntry();
        }
    }

    List<Report> newestFirst() { return List.copyOf(reports.sequencedValues().reversed()); }
    boolean contains(Report report) { return report != null && report.equals(reports.get(new Key(report.kind(), report.pos()))); }
    int size() { return reports.size(); }
    long evicted() { return evicted; }
    private static boolean chunkRecord(Kind kind) { return kind == Kind.CHUNK_NORMAL || kind == Kind.CHUNK_TRIAL; }
    private static boolean dataRecord(Kind kind) { return kind == Kind.DATA_NORMAL || kind == Kind.DATA_TRIAL; }
    void clearChunkRecords() { reports.values().removeIf(report -> chunkRecord(report.kind())); }
    void clearChunkRecordsAt(BlockPos pos) {
        reports.remove(new Key(Kind.CHUNK_NORMAL, pos));
        reports.remove(new Key(Kind.CHUNK_TRIAL, pos));
    }
    void clearChunkRecords(ChunkPos chunk) {
        reports.values().removeIf(report -> chunkRecord(report.kind()) && ChunkPos.containing(report.pos()).equals(chunk));
    }
    void clearDataRecords() { reports.values().removeIf(report -> dataRecord(report.kind())); }
    void clearDataRecordsAt(BlockPos pos) {
        reports.remove(new Key(Kind.DATA_NORMAL, pos));
        reports.remove(new Key(Kind.DATA_TRIAL, pos));
    }
    void clearDataRecords(ChunkPos chunk) {
        reports.values().removeIf(report -> dataRecord(report.kind()) && ChunkPos.containing(report.pos()).equals(chunk));
    }
    void clear() { reports.clear(); lastTime = Long.MIN_VALUE; evicted = 0; }
}
