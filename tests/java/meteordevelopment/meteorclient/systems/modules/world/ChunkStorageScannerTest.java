/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.List;

public final class ChunkStorageScannerTest {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var facings = new ChunkStorageScanner.Facings(2, 1, 0, 1);
        var small = new ChunkStorageScanner.ChunkRecord(new ChunkPos(1, 2), 3, facings);
        var boundary = new ChunkStorageScanner.ChunkRecord(new ChunkPos(-2, 5), 4, facings);
        var largest = new ChunkStorageScanner.ChunkRecord(new ChunkPos(8, -9), 12, facings);
        var records = List.of(small, boundary, largest);

        var summary = ChunkStorageScanner.summarize(records, 4);
        check(summary.count() == 2 && summary.most().equals(largest), "includes threshold and finds largest chunk");
        summary = ChunkStorageScanner.summarize(records, 13);
        check(summary.count() == 0 && summary.most() == null, "no match has no largest chunk");
        summary = ChunkStorageScanner.summarize(List.of(), 1);
        check(summary.count() == 0 && summary.most() == null, "empty observations have no match");
        summary = ChunkStorageScanner.summarize(records, 1);
        check(summary.count() == 3 && summary.most().pos().equals(new ChunkPos(8, -9)), "reports chunk coordinates");
        check(ChunkStorageScanner.directionIndex(Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST)) == 1,
            "reads horizontal facing from chest state");
        check(ChunkStorageScanner.directionIndex(Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.WEST)) == 3,
            "reads facing from six-direction blocks");
        check(ChunkStorageScanner.directionIndex(Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP)) == -1,
            "does not include vertical directions in horizontal totals");
        check(ChunkStorageScanner.directionIndex(Blocks.STONE.defaultBlockState()) == -1,
            "blocks without facing do not count as a direction");
        check(facings.total() == 4 && facings.text().equals("N 2 E 1 S 0 W 1"), "direction labels preserve all horizontal counts");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
