/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.ChunkPos;

public final class SpawnerSignalsTest {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var mutable = new BlockPos.MutableBlockPos(-1, 64, 16);
        var reset = new ClientboundBlockEventPacket(mutable, Blocks.SPAWNER, 1, 0);
        check(SpawnerSignals.classify(reset) == SpawnerSignals.Kind.RESET, "vanilla spawner reset event is recognized");
        check(SpawnerSignals.classify(new ClientboundBlockEventPacket(mutable, Blocks.CHEST, 1, 0)) == null,
            "chest events are not spawner resets");
        check(SpawnerSignals.classify(new ClientboundBlockEventPacket(mutable, Blocks.SPAWNER, 2, 0)) == null,
            "unrecognized spawner actions are ignored");
        var detected = new ClientboundLevelEventPacket(LevelEvent.PARTICLES_TRIAL_SPAWNER_DETECT_PLAYER, mutable, 3, false);
        check(SpawnerSignals.classify(detected) == SpawnerSignals.Kind.TRIAL_DETECTION_EFFECT, "trial detection effect is recognized");
        check(SpawnerSignals.classify(new ClientboundLevelEventPacket(LevelEvent.PARTICLES_MOBBLOCK_SPAWN, mutable, 0, false))
            == SpawnerSignals.Kind.SPAWN_EFFECT, "normal spawner effect is recognized");
        check(SpawnerSignals.classify(new ClientboundLevelEventPacket(LevelEvent.PARTICLES_TRIAL_SPAWNER_SPAWN, mutable, 0, false))
            == SpawnerSignals.Kind.TRIAL_SPAWN_EFFECT, "trial spawn effect is recognized");
        check(SpawnerSignals.classify(new ClientboundLevelEventPacket(LevelEvent.PARTICLES_TRIAL_SPAWNER_DETECT_PLAYER_OMINOUS, mutable, 4, false))
            == SpawnerSignals.Kind.OMINOUS_DETECTION_EFFECT, "ominous detection effect is recognized");
        check(SpawnerSignals.classify(new ClientboundLevelEventPacket(LevelEvent.PARTICLES_TRIAL_SPAWNER_SPAWN_MOB_AT, mutable, 0, false)) == null,
            "an event at the mob position is not treated as a spawner origin");
        check(SpawnerSignals.classify(new ClientboundLevelEventPacket(LevelEvent.PARTICLES_MOBBLOCK_SPAWN, mutable, 0, true)) == null,
            "global event positions are not treated as exact origins");
        check(SpawnerSignals.classifyData(BlockEntityTypes.MOB_SPAWNER) == SpawnerSignals.Kind.DATA_NORMAL,
            "normal spawner data is recognized");
        check(SpawnerSignals.classifyData(BlockEntityTypes.TRIAL_SPAWNER) == SpawnerSignals.Kind.DATA_TRIAL,
            "trial spawner data is recognized");
        check(SpawnerSignals.classifyData(BlockEntityTypes.CHEST) == null && SpawnerSignals.classifyData(null) == null,
            "unrelated or missing block entity types are ignored");

        var signals = new SpawnerSignals();
        signals.record(SpawnerSignals.classify(detected), detected.getPos(), detected.getData(), 1_000);
        var first = signals.newestFirst().getFirst();
        mutable.set(9, 9, 9);
        check(first.pos().equals(new BlockPos(-1, 64, 16)) && first.data() == 3, "event position and raw data are retained");
        signals.record(first.kind(), first.pos(), 5, 1_001);
        var latest = signals.newestFirst().getFirst();
        check(latest.count() == 2 && latest.data() == 5 && !signals.contains(first), "repeated reports refresh data and invalidate snapshots");
        signals.record(SpawnerSignals.Kind.RESET, mutable, 0, 1_000);
        check(signals.size() == 1, "out-of-order reports are ignored");
        signals.expire(2_001, 1_000);
        check(signals.size() == 0, "reports expire at the lifetime boundary");
        for (int i = 0; i <= SpawnerSignals.CAPACITY; i++) signals.record(SpawnerSignals.Kind.RESET, new BlockPos(i, 0, 0), 0, 3_000 + i);
        check(signals.size() == SpawnerSignals.CAPACITY && signals.evicted() == 1, "bounded history evicts its oldest report");
        signals.clear();
        check(signals.size() == 0 && signals.evicted() == 0, "reset clears reports and counters");
        signals.record(SpawnerSignals.Kind.CHUNK_NORMAL, new BlockPos(-17, 64, 32), 0, 4_000);
        signals.record(SpawnerSignals.Kind.CHUNK_TRIAL, new BlockPos(-18, 64, 33), 0, 4_001);
        signals.record(SpawnerSignals.Kind.RESET, new BlockPos(-17, 64, 32), 0, 4_002);
        signals.record(SpawnerSignals.Kind.CHUNK_NORMAL, new BlockPos(-33, 64, 32), 0, 4_003);
        signals.clearChunkRecords(new ChunkPos(-2, 2));
        check(signals.size() == 2, "chunk refresh removes only that chunk's mismatched records");
        signals.clearChunkRecords();
        check(signals.size() == 1 && signals.newestFirst().getFirst().kind() == SpawnerSignals.Kind.RESET,
            "disabling chunk records preserves independent events");
        var updatedPos = new BlockPos(-17, 64, 32);
        signals.record(SpawnerSignals.Kind.CHUNK_NORMAL, updatedPos, 0, 4_004);
        signals.record(SpawnerSignals.Kind.CHUNK_TRIAL, updatedPos, 0, 4_005);
        signals.clearChunkRecordsAt(updatedPos);
        check(signals.size() == 1 && signals.newestFirst().getFirst().kind() == SpawnerSignals.Kind.RESET,
            "a block change clears both chunk records without erasing the independent reset event");
        signals.record(SpawnerSignals.Kind.DATA_NORMAL, updatedPos, 0, 4_006);
        signals.record(SpawnerSignals.Kind.DATA_TRIAL, updatedPos, 0, 4_007);
        signals.record(SpawnerSignals.Kind.DATA_NORMAL, new BlockPos(-33, 64, 32), 0, 4_008);
        signals.record(SpawnerSignals.Kind.CHUNK_NORMAL, updatedPos, 0, 4_009);
        signals.clearDataRecordsAt(updatedPos);
        check(signals.size() == 3, "block changes remove both data types without erasing other evidence");
        signals.record(SpawnerSignals.Kind.DATA_TRIAL, updatedPos, 0, 4_010);
        signals.clearDataRecords(new ChunkPos(-2, 2));
        check(signals.size() == 3, "chunk refresh removes only matching standalone data reports");
        signals.clearDataRecords();
        check(signals.size() == 2 && signals.newestFirst().stream().anyMatch(r -> r.kind() == SpawnerSignals.Kind.CHUNK_NORMAL),
            "disabling standalone data preserves chunk and effect reports");

        var pos = new BlockPos(1, 64, 2);
        var normal = new SpawnerBlockEntity(pos, Blocks.SPAWNER.defaultBlockState());
        var trial = new TrialSpawnerBlockEntity(pos, Blocks.TRIAL_SPAWNER.defaultBlockState());
        check(!SpawnerFinder.classify(normal, Blocks.SPAWNER.defaultBlockState()).trial(), "loaded normal spawner is identified");
        check(SpawnerFinder.classify(trial, Blocks.TRIAL_SPAWNER.defaultBlockState()).trial(), "loaded trial spawner is identified");
        check(SpawnerFinder.classify(normal, Blocks.STONE.defaultBlockState()) == null
            && SpawnerFinder.classify(trial, Blocks.SPAWNER.defaultBlockState()) == null, "stale and mismatched block entities are ignored");
        normal.setRemoved();
        check(SpawnerFinder.classify(normal, Blocks.SPAWNER.defaultBlockState()) == null, "removed block entities are ignored");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
