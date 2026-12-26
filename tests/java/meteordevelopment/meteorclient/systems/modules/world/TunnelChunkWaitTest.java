/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;

public final class TunnelChunkWaitTest {
    public static void main(String[] args) {
        var wait = new TunnelChunkWait();
        var first = new BlockPos(8, 80, 15);
        var second = first.south();
        for (int tick = 0; tick < 19; tick++) check(!wait.timedOut(first, 1), "wait must last a full second");
        check(wait.timedOut(first, 1), "wait stops at the configured timeout");
        check(!wait.timedOut(second, 1), "a different blocked column starts a new wait");
        wait.clear();
        for (int tick = 0; tick < 2_500; tick++) check(!wait.timedOut(first, 0), "zero waits without a timeout");
        wait.clear();
        check(!wait.timedOut(first, 1), "resolving a wait resets the timer");
        for (int tick = 0; tick < 18; tick++) check(!wait.timedOut(first, 1), "reset timer keeps a full interval");
        check(wait.timedOut(first, 1), "reset interval expires at its boundary");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
