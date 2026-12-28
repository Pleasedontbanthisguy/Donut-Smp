/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

public final class TunnelChunkWaitTest {
    public static void main(String[] args) {
        var wait = new TunnelChunkWait();
        var column = new BlockPos(8, 80, 15);
        var first = TunnelChunkWait.Dependency.forBlock(column, column.south());
        var second = TunnelChunkWait.Dependency.forBlock(column.south(), null);
        check(first.chunk().equals(new ChunkPos(0, 1)) && first.column().equals(column),
            "the missing safety-neighbor chunk is distinct from the planned column");
        for (int tick = 0; tick < 19; tick++) check(!wait.timedOut(first, 1), "wait must last a full second");
        check(wait.timedOut(first, 1), "wait stops at the configured timeout");
        check(!wait.timedOut(second, 1), "a different blocked column starts a new wait");
        wait.clear();
        for (int tick = 0; tick < 2_500; tick++) check(!wait.timedOut(first, 0), "zero waits without a timeout");
        wait.clear();
        check(!wait.timedOut(first, 1), "resolving a wait resets the timer");
        for (int tick = 0; tick < 18; tick++) check(!wait.timedOut(first, 1), "reset timer keeps a full interval");
        check(wait.timedOut(first, 1), "reset interval expires at its boundary");
        check(wait.elapsedSeconds() == 1, "status uses the same wait counter as timeout");
        wait.clear();

        var source = new TunnelRoute.Step(2, 1);
        wait.detourFrom(source);
        for (int tick = 1; tick <= 5; tick++) {
            check(!wait.timedOut(first, 1), "throttling does not stop incrementing the timeout");
            var deferred = wait.deferDetour(source, chunk -> {
                check(chunk.equals(first.chunk()), "resume check consults the exact missing chunk");
                return false;
            });
            check(tick < 5 ? first.equals(deferred) : deferred == null,
                "while missing, retry the expensive search periodically");
            check(wait.deferDetour(source, chunk -> true) == null, "a loaded chunk retries the search immediately");
            check(wait.deferDetour(new TunnelRoute.Step(3, 1), chunk -> false) == null,
                "a detour from a different position never reuses the previous wait");
        }

        var nextMissing = TunnelChunkWait.Dependency.forBlock(column, new BlockPos(-1, 80, -1));
        check(nextMissing.chunk().equals(new ChunkPos(-1, -1)), "negative coordinates are mapped to the correct chunk");
        for (int tick = 0; tick < 19; tick++) {
            check(!wait.timedOut(nextMissing, 1), "a new dependency for the same column starts its own wait");
        }
        check(wait.timedOut(nextMissing, 1), "new dependency still expires");
        wait.clear();
        check(wait.deferDetour(source, chunk -> false) == null && wait.elapsedSeconds() == 0,
            "a cleared wait never blocks a fresh detour");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
