/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.utils.world;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;

import java.util.HashSet;

public final class ChunkSectionScanTest {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();

        var chest = Blocks.CHEST.defaultBlockState();
        var full = new LevelChunkSection(new PalettedContainer<>(chest,
            Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY)), null);
        var sections = new LevelChunkSection[] { full };
        var hits = new HashSet<BlockPos>();
        var scan = new ChunkSectionScan(new ChunkPos(-2, -1), -4, state -> state.is(Blocks.CHEST), (pos, state) -> {
            if (!hits.add(pos)) throw new AssertionError("Duplicate position: " + pos);
        });

        int[] budgets = {17, 240, 1, 259, 1024, 255, 2, 2000, 4096};
        int work = 0;
        for (int budget : budgets) {
            int used = scan.advance(sections, budget);
            if (used > budget) throw new AssertionError("Native scan exceeded allowance");
            work += used;
            if (hits.size() != work - 1) throw new AssertionError("Each read must visit one new position");
        }
        var expected = new HashSet<BlockPos>();
        for (var pos : BlockPos.betweenClosed(-32, -64, -16, -17, -49, -1)) expected.add(pos.immutable());
        if (!scan.done(1) || work != 4097 || !hits.equals(expected)) {
            throw new AssertionError("Slices must cover the complete section with stable world coordinates");
        }
    }
}
