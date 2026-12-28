/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.BlockEntityTypes;

import java.util.Collection;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.function.Function;

/** Bounded, short-lived reports; these are server claims, not confirmed inventories. */
final class StoragePacketReports {
    static final int CAPACITY = 256;
    private final LinkedHashMap<BlockPos, Report> reports = new LinkedHashMap<>();

    record Report(BlockPos pos, BlockEntityType<?> type, String label, long time, boolean blockState) {}

    static BlockEntityType<?> actionType(Block block, int action, int data) {
        if (action != 1 || data < 0) return null;
        if (block == Blocks.CHEST) return BlockEntityTypes.CHEST;
        if (block == Blocks.TRAPPED_CHEST) return BlockEntityTypes.TRAPPED_CHEST;
        if (block == Blocks.ENDER_CHEST) return BlockEntityTypes.ENDER_CHEST;
        if (block instanceof ShulkerBoxBlock) return BlockEntityTypes.SHULKER_BOX;
        return null;
    }

    static String activityLabel(String typeName, int openCount) {
        return typeName + (openCount > 0 ? ": reported open (count " + openCount + ")" : ": reported closed");
    }

    void add(BlockPos pos, BlockEntityType<?> type, String label, long time) {
        add(pos, type, label, time, false);
    }

    private void add(BlockPos pos, BlockEntityType<?> type, String label, long time, boolean blockState) {
        BlockPos key = pos.immutable();
        Report previous = reports.get(key);
        if (previous != null && time < previous.time()) return;
        reports.remove(key);
        boolean reorder = !reports.isEmpty() && reports.lastEntry().getValue().time() > time;
        reports.put(key, new Report(key, type, label, time, blockState));
        if (reorder) sortByTime();
        if (reports.size() > CAPACITY) reports.pollFirstEntry();
    }

    private void sortByTime() {
        var sorted = new ArrayList<>(reports.values());
        sorted.sort(Comparator.comparingLong(Report::time));
        reports.clear();
        for (var report : sorted) reports.put(report.pos(), report);
    }

    void observeBlockState(BlockPos pos, BlockEntityType<?> type, boolean selected, boolean unloaded, String label, long time) {
        Report previous = reports.get(pos);
        if (previous != null && time < previous.time()) return;
        if (type == null || !selected) {
            reports.remove(pos);
        } else if (unloaded) {
            add(pos, type, label, time, true);
        } else if (previous != null && (previous.blockState() || previous.type() != type)) {
            reports.remove(pos);
        }
    }

    void clearBlockStates() {
        reports.values().removeIf(Report::blockState);
    }

    void reconcileChunk(ChunkPos chunk, Function<BlockPos, BlockEntityType<?>> currentType) {
        reports.values().removeIf(report -> (report.pos().getX() >> 4) == chunk.x()
            && (report.pos().getZ() >> 4) == chunk.z()
            && (report.blockState() || currentType.apply(report.pos()) != report.type()));
    }

    void expire(long now, long lifetime) {
        var it = reports.values().iterator();
        while (it.hasNext()) {
            long time = it.next().time();
            long elapsed = now - time;
            if (now >= time && (elapsed < 0 || elapsed >= lifetime)) it.remove();
            else break;
        }
    }

    void clear() { reports.clear(); }
    Collection<Report> reports() { return reports.values(); }
    Collection<Report> newestFirst() { return reports.reversed().values(); }
}
