/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.player;

import net.minecraft.core.BlockPos;

/** Schedules an immediate, periodic and final sample during each arrival survey. */
final class AutoRtpItemSurvey {
    enum Arrival { WaitingForPlayer, WaitingForChunk, Ready }

    private int remaining;
    private int untilSample;
    private int sinceSample;
    private boolean requested;

    record Step(boolean sample, boolean waiting) {}

    static Arrival arrival(BlockPos destination, BlockPos player, boolean chunkLoaded) {
        if (destination == null || player == null
            || (destination.getX() >> 4) != (player.getX() >> 4)
            || (destination.getZ() >> 4) != (player.getZ() >> 4)) return Arrival.WaitingForPlayer;
        return chunkLoaded ? Arrival.Ready : Arrival.WaitingForChunk;
    }

    void reset(int ticks) {
        if (ticks < 0) throw new IllegalArgumentException("ticks must not be negative");
        remaining = ticks;
        untilSample = 0;
        sinceSample = 2;
        requested = false;
    }

    void requestSample() { requested = true; }

    Step tick() {
        if (sinceSample < 2) sinceSample++;
        boolean sample = --untilSample <= 0 || remaining == 1 || requested && sinceSample >= 2;
        if (sample) {
            untilSample = 20;
            sinceSample = 0;
            requested = false;
        }
        boolean waiting = remaining > 0;
        if (waiting) remaining--;
        return new Step(sample, waiting);
    }
}
