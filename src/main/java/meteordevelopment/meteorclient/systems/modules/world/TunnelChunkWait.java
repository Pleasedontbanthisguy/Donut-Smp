/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;

/** Counts consecutive ticks spent waiting at one tunnel column. */
final class TunnelChunkWait {
    private BlockPos column;
    private int ticks;

    boolean timedOut(BlockPos nextColumn, int seconds) {
        if (!nextColumn.equals(column)) {
            column = nextColumn.immutable();
            ticks = 0;
        }
        if (ticks < Integer.MAX_VALUE) ticks++;
        return seconds > 0 && ticks >= (long) seconds * 20;
    }

    void clear() {
        column = null;
        ticks = 0;
    }
}
