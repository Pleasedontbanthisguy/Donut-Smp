/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.render;

import meteordevelopment.meteorclient.utils.world.ChunkSectionScan;
import meteordevelopment.meteorclient.utils.world.StorageBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.function.Predicate;

/** Index of storage positions in the block states of loaded client chunks. */
final class StorageBlockStates {
    private static final int CHUNK_SCAN_SLICE = 1024;

    // Completed entries must not keep unloaded chunks alive. Only pending scans own a chunk reference.
    private final Map<LevelChunk, Set<BlockPos>> positions = new WeakHashMap<>();
    private final LinkedHashMap<ChunkPos, Pending> pending = new LinkedHashMap<>();
    private final Predicate<BlockState> isStorage;
    private record Pending(LevelChunk chunk, Scan scan) {}

    StorageBlockStates() {
        this(state -> type(state) != null);
    }

    StorageBlockStates(Predicate<BlockState> isStorage) {
        this.isStorage = isStorage;
    }

    static BlockEntityType<?> type(BlockState state) {
        return StorageBlocks.type(state);
    }

    Set<BlockPos> positions(LevelChunk chunk) {
        Set<BlockPos> known = positions.get(chunk);
        if (known != null) return known;
        Pending job = pending.get(chunk.getPos());
        return job != null && job.chunk == chunk ? job.scan.positions : Set.of();
    }

    boolean isPending(LevelChunk chunk) {
        Pending job = pending.get(chunk.getPos());
        return job != null && job.chunk == chunk;
    }

    int completedChunkCount() {
        return positions.size();
    }

    int pendingChunkCount() {
        return pending.size();
    }

    void queue(LevelChunk chunk) {
        if (positions.containsKey(chunk)) return;
        Pending current = pending.get(chunk.getPos());
        if (current == null || current.chunk != chunk) restart(chunk);
    }

    void restart(LevelChunk chunk) {
        Set<BlockPos> known = positions.remove(chunk);
        Pending current = pending.get(chunk.getPos());
        Set<BlockPos> candidates = new HashSet<>();
        if (known != null) candidates.addAll(known);
        if (current != null && current.chunk == chunk) current.scan.copyRecheckCandidates(candidates);
        int firstY = chunk.getSectionYFromSectionIndex(0);
        // Candidates remain hidden until checked against the refreshed chunk.
        BlockPos[] recheck = candidates.toArray(BlockPos[]::new);
        pending.putLast(chunk.getPos(), new Pending(chunk, new Scan(chunk.getPos(), firstY, isStorage, recheck)));
    }

    int tick(int budget, Function<ChunkPos, LevelChunk> loaded) {
        int initial = budget;
        while (budget > 0 && !pending.isEmpty()) {
            var entry = pending.pollFirstEntry();
            Pending job = entry.getValue();
            if (loaded.apply(entry.getKey()) != job.chunk) {
                budget--;
                continue;
            }

            // Share the tick across chunks when there is a backlog; let a lone scan use the full budget.
            int slice = pending.isEmpty() ? budget : Math.min(budget, CHUNK_SCAN_SLICE);
            var sections = job.chunk.getSections();
            budget -= job.scan.advance(sections, slice);
            if (job.scan.done(sections.length)) positions.put(job.chunk, job.scan.positions);
            else pending.putLast(entry.getKey(), job);
        }
        return initial - budget;
    }

    void forget(LevelChunk chunk) {
        positions.remove(chunk);
        Pending job = pending.get(chunk.getPos());
        if (job != null && job.chunk == chunk) pending.remove(chunk.getPos());
    }

    void clear() {
        positions.clear();
        pending.clear();
    }

    void update(LevelChunk chunk, BlockPos pos, BlockState state) {
        Set<BlockPos> known = positions.get(chunk);
        if (known == null) {
            Pending job = pending.get(chunk.getPos());
            if (job == null || job.chunk != chunk) return;
            known = job.scan.positions;
        }
        if (isStorage.test(state)) known.add(pos.immutable());
        else known.remove(pos);
    }

    static final class Scan {
        final Set<BlockPos> positions = new HashSet<>();
        private final int firstSectionY;
        private final Predicate<BlockState> isStorage;
        private final ChunkSectionScan terrain;
        private final BlockPos[] recheck;
        private int recheckOffset;
        private boolean scanTurn;

        Scan(ChunkPos pos, int firstSectionY, Predicate<BlockState> isStorage) {
            this(pos, firstSectionY, isStorage, new BlockPos[0]);
        }

        Scan(ChunkPos pos, int firstSectionY, Predicate<BlockState> isStorage, BlockPos[] recheck) {
            this.firstSectionY = firstSectionY;
            this.isStorage = isStorage;
            this.terrain = new ChunkSectionScan(pos, firstSectionY, isStorage, (found, state) -> positions.add(found));
            this.recheck = recheck;
        }

        boolean done(int sectionCount) { return terrain.done(sectionCount) && recheckOffset >= recheck.length; }

        void copyRecheckCandidates(Set<BlockPos> candidates) {
            candidates.addAll(positions);
            for (int i = recheckOffset; i < recheck.length; i++) candidates.add(recheck[i]);
        }

        int advance(LevelChunkSection[] sections, int budget) {
            int used = 0;
            while (used < budget && !done(sections.length)) {
                // Interleave the two paths on chunk refresh; neither may starve the other.
                if (recheckOffset < recheck.length && (!scanTurn || terrain.done(sections.length))) {
                    recheck(sections, recheck[recheckOffset++]);
                    used++;
                    scanTurn = true;
                } else {
                    int allowance = recheckOffset < recheck.length ? 1 : budget - used;
                    used += terrain.advance(sections, allowance);
                    scanTurn = false;
                }
            }
            return used;
        }

        private void recheck(LevelChunkSection[] sections, BlockPos pos) {
            int index = SectionPos.blockToSectionCoord(pos.getY()) - firstSectionY;
            if (index >= 0 && index < sections.length && isStorage.test(sections[index].getBlockState(
                SectionPos.sectionRelative(pos.getX()), SectionPos.sectionRelative(pos.getY()), SectionPos.sectionRelative(pos.getZ())))) {
                positions.add(pos);
            } else positions.remove(pos);
        }
    }
}
