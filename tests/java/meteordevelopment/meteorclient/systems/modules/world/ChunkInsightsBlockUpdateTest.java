/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.TrialSpawnerBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class ChunkInsightsBlockUpdateTest {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var wire = Blocks.REDSTONE_WIRE.defaultBlockState();
        check(!ChunkInsights.scanAffected(wire, wire.setValue(BlockStateProperties.POWER, 15)),
            "redstone power changes do not change the scanned evidence");
        var chest = Blocks.CHEST.defaultBlockState();
        check(!ChunkInsights.scanAffected(chest, chest.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST)),
            "rotating a storage block does not change its storage count");
        check(ChunkInsights.scanAffected(chest, chest.setValue(BlockStateProperties.WATERLOGGED, true)),
            "fluid changes can affect nearby terrain probes");
        var water = Blocks.WATER.defaultBlockState();
        check(ChunkInsights.scanAffected(water, water.setValue(LiquidBlock.LEVEL, 1)),
            "source and flowing water remain distinct");
        check(ChunkInsights.scanAffected(Blocks.STONE.defaultBlockState(), Blocks.AIR.defaultBlockState()),
            "block replacement still schedules a scan");
        var trial = Blocks.TRIAL_SPAWNER.defaultBlockState();
        var ominous = trial.setValue(TrialSpawnerBlock.OMINOUS, true);
        check(!ChunkInsights.scanAffected(trial, ominous), "trial variants do not alter scan counts");
        check(!TrialChamberInfo.label(trial, true).equals(TrialChamberInfo.label(ominous, true)),
            "trial labels are derived from the current state");
        check(ChunkInsights.scanAffected(null, wire) && ChunkInsights.scanAffected(wire, null), "missing states stay conservative");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
