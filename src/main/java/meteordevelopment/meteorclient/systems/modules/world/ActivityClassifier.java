/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.utils.world.StorageBlocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.state.BlockState;

/** Classifies received observations without assuming who caused a change. */
final class ActivityClassifier {
    private ActivityClassifier() {}

    static ActivityJournal.Kind blockUpdate(BlockState previous, BlockState reported, boolean includeNatural) {
        if (reported == null) return null;
        if (previous == null) return unloadedState(reported);
        if (previous == reported) return null;
        if (previous.getBlock() == reported.getBlock()) {
            return BaseClues.isCircuit(reported.getBlock()) ? ActivityJournal.Kind.CIRCUIT : null;
        }
        if (fluidBlock(previous) || fluidBlock(reported)) return null;
        boolean relevant = interesting(previous) || interesting(reported);
        if (!includeNatural && !relevant) return null;
        if (previous.isAir() && !reported.isAir()) return ActivityJournal.Kind.ADDED;
        if (!previous.isAir() && reported.isAir()) return ActivityJournal.Kind.REMOVED;
        if (!previous.isAir() && !reported.isAir()) return ActivityJournal.Kind.REPLACED;
        return null;
    }

    private static boolean fluidBlock(BlockState state) {
        return state.is(Blocks.WATER) || state.is(Blocks.LAVA);
    }

    private static ActivityJournal.Kind unloadedState(BlockState reported) {
        if (reported.isAir()) return null;
        Block block = reported.getBlock();
        if (ChunkInsights.isStorage(block)) return ActivityJournal.Kind.REPORTED_STORAGE;
        if (ChunkInsights.isCrafted(block) || BaseClues.isCircuit(block)) return ActivityJournal.Kind.REPORTED_FIXTURE;
        return null;
    }

    private static boolean interesting(BlockState state) {
        if (state.isAir()) return false;
        Block block = state.getBlock();
        return ChunkInsights.isStorage(block) || ChunkInsights.isCrafted(block)
            || ChunkInsights.isBuildingMaterial(block) || BaseClues.isCircuit(block)
            || BaseClues.isCrop(block) || block == Blocks.TORCH || block == Blocks.WALL_TORCH
            || block == Blocks.SOUL_TORCH || block == Blocks.SOUL_WALL_TORCH;
    }

    static boolean storageAction(Block block, int action, int count) {
        if (block == null || action != 1 || count < 0) return false;
        BlockEntityType<?> type = StorageBlocks.type(block.defaultBlockState());
        return type == BlockEntityTypes.CHEST || type == BlockEntityTypes.TRAPPED_CHEST
            || type == BlockEntityTypes.ENDER_CHEST || type == BlockEntityTypes.SHULKER_BOX;
    }

    static ActivityJournal.Kind breakReport(int stage, boolean trackedPlayer) {
        if (stage < 0 || stage > 9) return null;
        return trackedPlayer ? ActivityJournal.Kind.TRACKED_BREAK : ActivityJournal.Kind.BREAK_REPORT;
    }
}
