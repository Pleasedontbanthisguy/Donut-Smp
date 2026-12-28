/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class SpawnerTerrainScanTest {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();

        var sections = new LevelChunkSection[24];
        Arrays.setAll(sections, index -> section(Blocks.AIR));
        sections[0] = section(Blocks.DEEPSLATE);
        sections[1].setBlockState(15, 15, 15, Blocks.SPAWNER.defaultBlockState());
        sections[23].setBlockState(0, 0, 0, Blocks.TRIAL_SPAWNER.defaultBlockState());
        sections[23].setBlockState(1, 0, 0, Blocks.VAULT.defaultBlockState());

        var found = new ArrayList<SpawnerFinder.Found>();
        var scan = new SpawnerTerrainScan(new ChunkPos(-21, 18), -4, found::add);
        check(scan.advance(sections, 4097) == 4097 && found.isEmpty(), "skip the nonempty deepslate section, then pause one block before the match");
        check(scan.advance(sections, 1) == 1 && !scan.done(sections.length), "resume at the final coordinate of the deep section");
        check(found.equals(List.of(new SpawnerFinder.Found(new BlockPos(-321, -33, 303), false))), "find a deep normal spawner without block entity data");

        int remaining = scan.advance(sections, 8192);
        check(remaining == 22 + 4096 && scan.done(sections.length), "skip the empty sections and inspect just the trial section");
        check(found.equals(List.of(
            new SpawnerFinder.Found(new BlockPos(-321, -33, 303), false),
            new SpawnerFinder.Found(new BlockPos(-336, 304, 288), true))), "find the high trial spawner and ignore the vault");
    }

    private static LevelChunkSection section(Block block) {
        return new LevelChunkSection(new PalettedContainer<>(block.defaultBlockState(),
            Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY)), null);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
