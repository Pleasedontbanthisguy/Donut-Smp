/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.utils.world.ChunkSectionScan;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.function.Consumer;

/** Resumable search of the block states in one loaded chunk column. */
final class SpawnerTerrainScan {
    private final ChunkSectionScan terrain;

    SpawnerTerrainScan(ChunkPos pos, int minSectionY, Consumer<SpawnerFinder.Found> report) {
        terrain = new ChunkSectionScan(pos, minSectionY, SpawnerTerrainScan::isSpawner,
            (found, state) -> report.accept(new SpawnerFinder.Found(found, state.is(Blocks.TRIAL_SPAWNER))));
    }

    static boolean isSpawner(BlockState state) {
        return state.is(Blocks.SPAWNER) || state.is(Blocks.TRIAL_SPAWNER);
    }

    static boolean matches(BlockState state, boolean trial) {
        return state.is(trial ? Blocks.TRIAL_SPAWNER : Blocks.SPAWNER);
    }

    boolean done(int sectionCount) { return terrain.done(sectionCount); }

    int advance(LevelChunkSection[] sections, int budget) {
        return terrain.advance(sections, budget);
    }
}
