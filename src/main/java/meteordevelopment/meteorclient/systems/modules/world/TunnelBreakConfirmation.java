/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;

/** Waits for an actual server block update after a locally predicted break. */
final class TunnelBreakConfirmation {
    private static final int RESTORED_GRACE_TICKS = 20;
    enum Result { Mining, Waiting, Confirmed, Rejected, Restored, TimedOut }
    private int timeout;
    private BlockPos target;
    private boolean predictedAir, serverAir, serverSolid, rejected;
    private int waitTicks, restoredTicks;

    TunnelBreakConfirmation(int timeout) { this.timeout = timeout; }

    void setTimeout(int timeout) { this.timeout = Math.max(1, timeout); }

    BlockPos target() { return target; }

    void begin(BlockPos pos) {
        if (pos.equals(target)) return;
        clear();
        target = pos.immutable();
    }

    void predictedAir() { predictedAir = true; }

    void observe(BlockPos pos, boolean air) {
        if (!pos.equals(target)) return;
        // A solid update can describe the server's earlier state while a break is
        // still in flight. A reversal after confirmed air is a real correction.
        if (!air && serverAir) rejected = true;
        serverAir = air;
        serverSolid = !air;
    }

    Result tick(boolean localAir) {
        if (rejected) return Result.Rejected;
        if (localAir) predictedAir = true;
        if (!predictedAir) return Result.Mining;
        if (serverAir && localAir) return Result.Confirmed;
        if (++waitTicks >= timeout) {
            if (serverSolid) return Result.Rejected;
            return localAir ? Result.TimedOut : Result.Restored;
        }
        // A predicted break that has visibly returned can be safely retried after a
        // short grace period. Never walk through it without a matching server update.
        if (!localAir && !serverAir) {
            if (++restoredTicks >= RESTORED_GRACE_TICKS) return Result.Restored;
        } else restoredTicks = 0;
        return Result.Waiting;
    }

    void clear() {
        target = null;
        predictedAir = serverAir = serverSolid = rejected = false;
        waitTicks = restoredTicks = 0;
    }
}
