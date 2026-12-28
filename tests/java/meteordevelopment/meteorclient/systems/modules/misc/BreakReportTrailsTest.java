/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.misc;

import net.minecraft.core.BlockPos;

public final class BreakReportTrailsTest {
    private static volatile long benchmarkSink;
    public static void main(String[] args) {
        var trails = new BreakReportTrails();
        var mutable = new BlockPos.MutableBlockPos(-1, 64, -17);
        trails.observe(5, mutable, 0, true, 100);
        mutable.set(17, 64, -17);
        trails.observe(5, mutable, 1, true, 200);
        trails.observe(5, mutable, 8, true, 250);
        var snapshot = trails.newestFirst().getFirst();
        check(snapshot.points().size() == 2 && snapshot.chunks() == 2, "same-block progress is coalesced across chunk boundaries");
        check(snapshot.points().getFirst().block().equals(new BlockPos(-1, 64, -17)), "positions are copied");
        check(snapshot.points().getLast().time() == 250, "coalescing retains the newest observation time");
        check(BreakReportTrails.connected(snapshot.points().getFirst(), snapshot.points().getLast()), "nearby consecutive reports can be joined");
        trails.observe(5, mutable, 10, true, 300);
        check(trails.newestFirst().getFirst().equals(snapshot), "clear packets retain the recent sequence");
        trails.observe(6, mutable, 1, true, 299);
        check(trails.newestFirst().size() == 1, "out-of-order packets are ignored");
        var far = new BreakReportTrails.Point(new BlockPos(1000, 64, 0), 350);
        var later = new BreakReportTrails.Point(new BlockPos(18, 64, -17), 20_000);
        check(!BreakReportTrails.connected(snapshot.points().getLast(), far), "large spatial gaps are not connected");
        check(!BreakReportTrails.connected(snapshot.points().getLast(), later), "large time gaps are not connected");
        trails.expire(350, 250);
        check(trails.newestFirst().getFirst().points().size() == 1, "individual points expire at the lifetime boundary");
        trails.expire(0, 250);
        check(trails.newestFirst().size() == 1, "future points are not expired early");
        trails.observe(5, mutable, 2, false, 400);
        check(trails.newestFirst().isEmpty(), "resolving an actor removes its unknown sequence");

        trails.clear();
        for (int i = 0; i < BreakReportTrails.POINT_CAPACITY + 2; i++) {
            trails.observe(1, new BlockPos(i, 64, 0), 1, true, i);
        }
        check(trails.newestFirst().getFirst().points().size() == BreakReportTrails.POINT_CAPACITY, "point count is bounded");
        check(trails.newestFirst().getFirst().points().getFirst().block().getX() == 2, "oldest points are evicted first");
        for (int i = 2; i <= BreakReportTrails.ACTOR_CAPACITY + 1; i++) {
            trails.observe(i, BlockPos.ZERO, 1, true, 100 + i);
        }
        check(trails.newestFirst().size() == BreakReportTrails.ACTOR_CAPACITY && trails.evictedActors() == 1,
            "actor count is bounded and evictions are counted");
        check(trails.newestFirst().stream().noneMatch(trail -> trail.actorId() == 1), "oldest actor is evicted first");
        trails.resolve(2);
        check(trails.newestFirst().size() == BreakReportTrails.ACTOR_CAPACITY - 1, "entity arrival resolves an unknown actor");
        trails.clear();
        check(trails.newestFirst().isEmpty() && trails.evictedActors() == 0, "world reset clears the sequence history");
        snapshotReuseAndInvalidation();
        if (Boolean.getBoolean("projectu.trailAllocationProbe")) allocationProbe();
    }

    private static void snapshotReuseAndInvalidation() {
        var trails = new BreakReportTrails();
        trails.observe(1, BlockPos.ZERO, 0, true, 100);
        var original = trails.newestFirst();
        check(original == trails.newestFirst(), "unchanged trail snapshots are reused");
        trails.expire(101, 1_000);
        trails.observe(1, BlockPos.ZERO, 10, true, 102);
        check(original == trails.newestFirst(), "no-op expiration and clear stage preserve the snapshot");
        trails.observe(1, new BlockPos(1, 0, 0), 1, true, 103);
        var updated = trails.newestFirst();
        check(updated != original && updated.getFirst().points().size() == 2, "new evidence refreshes the snapshot");
        check(original.getFirst().points().size() == 1, "older snapshots remain immutable");
        trails.observe(2, BlockPos.ZERO, 1, true, 104);
        var withSecond = trails.newestFirst();
        check(withSecond.size() == 2, "a new actor appears in the snapshot");
        trails.expire(110, 8);
        var expired = trails.newestFirst();
        check(expired != withSecond && expired.getLast().points().size() == 1, "partial point expiration refreshes the snapshot");
        trails.resolve(2);
        check(trails.newestFirst().size() == 1, "entity resolution removes cached trails");
        trails.clear();
        check(trails.newestFirst().isEmpty(), "world reset clears cached trails");
    }

    private static void allocationProbe() {
        var bean = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        if (!bean.isThreadAllocatedMemorySupported()) throw new AssertionError("allocation measurement unavailable");
        bean.setThreadAllocatedMemoryEnabled(true);
        var trails = new BreakReportTrails();
        long time = 0;
        for (int actor = 0; actor < BreakReportTrails.ACTOR_CAPACITY; actor++) {
            for (int point = 0; point < BreakReportTrails.POINT_CAPACITY; point++) {
                trails.observe(actor, new BlockPos(point, -56, actor), 1, true, ++time);
            }
        }
        for (int i = 0; i < 300; i++) consume(trails);
        long id = Thread.currentThread().threadId();
        long before = bean.getThreadAllocatedBytes(id);
        for (int i = 0; i < 1_000; i++) consume(trails);
        long bytes = bean.getThreadAllocatedBytes(id) - before;
        System.out.println("TRAIL_ALLOCATION_PROBE: 128 actors, 24 points each, 1000 snapshots, bytes=" + bytes + " checksum=" + benchmarkSink);
    }

    private static void consume(BreakReportTrails trails) {
        long sum = 0;
        for (var trail : trails.newestFirst()) sum += trail.actorId() + trail.points().size();
        benchmarkSink = sum;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
