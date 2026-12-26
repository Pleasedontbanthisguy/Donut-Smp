/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.network.protocol.game.VecDelta;
import net.minecraft.network.protocol.game.VecDeltaCodec;

public final class BacktrackBufferTest {
    public static void main(String[] args) {
        BacktrackBuffer<String> queue = new BacktrackBuffer<>(2);
        check(queue.poll() == null && queue.pollReady(100, 50) == null, "empty queue");
        check(queue.offer("first", 100), "first offer");
        check(queue.offer("second", 120), "second offer");
        check(!queue.offer("overflow", 130), "capacity must be enforced");
        check(queue.pollReady(149, 50) == null, "released before deadline");
        check("first".equals(queue.pollReady(150, 50)), "first deadline or FIFO order");
        check(queue.pollReady(169, 50) == null, "second released too early");
        check("second".equals(queue.pollReady(170, 50)), "second deadline");
        check(queue.size() == 0, "drain should empty queue");

        queue.offer("old", 1000);
        queue.offer("new", 1001);
        check("old".equals(queue.pollReady(1002, 0)), "zero delay");
        check("new".equals(queue.poll()), "forced release preserves order");
        queue.offer("discard", 2000);
        queue.clear();
        check(queue.size() == 0 && queue.poll() == null, "clear on world change");
        check(queue.offer("after reset", 1), "reuse after clear");
        check(queue.pollReady(0, 1) == null, "clock preceding capture must not release");
        check(!Backtrack.largePositionChange(Vec3.ZERO, new Vec3(8, 0, 0)), "ordinary sync should stay queued");
        check(Backtrack.largePositionChange(Vec3.ZERO, new Vec3(9, 0, 0)), "large sync must flush before applying");
        check(Backtrack.largePositionChange(Vec3.ZERO, new Vec3(Double.NaN, 0, 0)), "invalid sync must not be delayed");
        testReceivedPositions();
        testSmartRelease();
    }

    private static void testReceivedPositions() {
        BacktrackPositionTracker tracker = new BacktrackPositionTracker();
        check(!tracker.relative(VecDelta.ZERO), "a reset is required before relative movement");
        Vec3 start = new Vec3(100, 64, -100);
        tracker.reset(start);
        check(tracker.latest() == null, "the initial codec base is not a newly received movement");
        VecDeltaCodec sender = new VecDeltaCodec();
        sender.setBase(start);
        Vec3 first = new Vec3(100.5, 64, -99.75);
        VecDelta firstDelta = sender.tryEncode(first);
        check(firstDelta != null && tracker.relative(firstDelta), "first relative movement");
        check(tracker.latest().distanceToSqr(first) < 1e-8, "first decoded position");
        sender.setBase(first);
        Vec3 second = new Vec3(99.75, 64.25, -100.5);
        check(tracker.relative(sender.tryEncode(second)), "second relative movement");
        check(tracker.latest().distanceToSqr(second) < 1e-8, "successive deltas use the received codec base");
        Vec3 sync = new Vec3(-20, 70, 10);
        check(tracker.absolute(sync), "absolute position sync");
        sender.setBase(sync);
        Vec3 afterSync = new Vec3(-19.75, 70, 10.5);
        check(tracker.relative(sender.tryEncode(afterSync)), "relative movement after sync");
        check(tracker.latest().distanceToSqr(afterSync) < 1e-8, "sync updates the independent codec");
        check(!tracker.absolute(new Vec3(Double.POSITIVE_INFINITY, 0, 0)), "reject invalid positions");
        check(tracker.latest().distanceToSqr(afterSync) < 1e-8, "invalid position must not replace the last valid one");
        tracker.clear();
        check(tracker.latest() == null && !tracker.relative(VecDelta.ZERO), "world changes clear the codec");
        tracker.reset(new Vec3(Double.NaN, 0, 0));
        check(!tracker.relative(VecDelta.ZERO), "invalid codec base must not be used");
    }

    private static void testSmartRelease() {
        AABB box = new AABB(4.7, 0, -0.3, 5.3, 1.8, 0.3);
        Vec3 delayed = new Vec3(5, 0, 0);
        Vec3 eye = new Vec3(0, 1.6, 0);
        check(BacktrackPositionTracker.shouldCatchUp(box, delayed, new Vec3(4, 0, 0), eye, 0.25), "closer received position should catch up");
        check(!BacktrackPositionTracker.shouldCatchUp(box, delayed, new Vec3(6, 0, 0), eye, 0.25), "farther received position should remain delayed");
        check(!BacktrackPositionTracker.shouldCatchUp(box, delayed, new Vec3(4.9, 0, 0), eye, 0.25), "small movement should not cause flicker");
        check(!BacktrackPositionTracker.shouldCatchUp(box, delayed, new Vec3(Double.NaN, 0, 0), eye, 0.25), "invalid coordinates do not trigger a release");
    }

    private static void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }
}
