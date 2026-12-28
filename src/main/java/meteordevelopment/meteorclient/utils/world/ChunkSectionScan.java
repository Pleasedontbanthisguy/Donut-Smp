/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.utils.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Continuation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.blockscan.BlockScanUtils;
import net.minecraft.world.level.blockscan.BlockStateConsumer;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.function.BiConsumer;
import java.util.function.Predicate;

/** Runs Minecraft's scanner on bounded slices of nonempty sections in a loaded chunk. */
public final class ChunkSectionScan {
    private static final int SIDE = SectionPos.SECTION_SIZE;
    private static final int PLANE = SIDE * SIDE;
    private static final int LAST = SectionPos.SECTION_MAX_INDEX;

    private final int firstSectionY;
    private final BlockPos.MutableBlockPos origin = new BlockPos.MutableBlockPos();
    private final Predicate<BlockState> matches;
    private final BlockStateConsumer onMatch;
    private int section, offset;
    private boolean paletteChecked;

    public ChunkSectionScan(ChunkPos chunk, int firstSectionY, Predicate<BlockState> matches,
                            BiConsumer<BlockPos, BlockState> onMatch) {
        this.firstSectionY = firstSectionY;
        this.matches = matches;
        this.origin.set(chunk.getMinBlockX(), 0, chunk.getMinBlockZ());
        this.onMatch = (pos, state) -> {
            // Minecraft reuses a mutable position for hits.
            onMatch.accept(pos.immutable(), state);
            return Continuation.CONTINUE;
        };
    }

    public boolean done(int sectionCount) { return section >= sectionCount; }

    /** Charges one unit per palette check or block read, including work that finds no matches. */
    public int advance(LevelChunkSection[] sections, int budget) {
        int remaining = budget;
        while (remaining > 0 && !done(sections.length)) {
            var current = sections[section];
            if (!paletteChecked) {
                remaining--;
                if (current.hasOnlyAir() || !current.maybeHas(matches)) section++;
                else {
                    paletteChecked = true;
                    origin.setY(SectionPos.sectionToBlockCoord(firstSectionY + section));
                }
                continue;
            }

            int visited = scanNext(current, remaining);
            remaining -= visited;
            offset += visited;
            if (offset == SectionPos.SECTION_BLOCK_COUNT) {
                section++;
                offset = 0;
                paletteChecked = false;
            }
        }
        return budget - remaining;
    }

    private int scanNext(LevelChunkSection section, int budget) {
        int x = SectionPos.sectionRelative(offset);
        int z = SectionPos.sectionRelative(offset / SIDE);
        int y = offset / PLANE;

        // The native scan visits X first, then Z, then Y. Take the largest cuboid that
        // starts at the cursor without crossing the budget or leaving a hole in that order.
        if (x == 0 && z == 0 && budget >= PLANE) {
            int planes = Math.min(SIDE - y, budget / PLANE);
            BlockScanUtils.findBlocksInSection(section, origin, 0, y, 0, LAST, y + planes - 1, LAST, matches, onMatch);
            return planes * PLANE;
        }
        if (x == 0 && budget >= SIDE) {
            int rows = Math.min(SIDE - z, budget / SIDE);
            BlockScanUtils.findBlocksInSection(section, origin, 0, y, z, LAST, y, z + rows - 1, matches, onMatch);
            return rows * SIDE;
        }
        int blocks = Math.min(SIDE - x, budget);
        BlockScanUtils.findBlocksInSection(section, origin, x, y, z, x + blocks - 1, y, z, matches, onMatch);
        return blocks;
    }
}
