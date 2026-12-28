/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.misc;

import net.minecraft.core.BlockPos;

public final class UnknownBreakReportsTest {
    public static void main(String[] args) {
        var reports = new UnknownBreakReports();
        var mutable = new BlockPos.MutableBlockPos(1, 2, 3);
        reports.observe(1, mutable, 2, true, true, 10);
        var first = reports.newestFirst().getFirst();
        mutable.set(9, 9, 9);
        check(first.block().equals(new BlockPos(1, 2, 3)) && first.unloaded(), "report retains the reported block");
        reports.observe(2, mutable, 4, true, false, 11);
        reports.observe(1, mutable, 5, true, false, 12);
        check(!reports.contains(first) && reports.newestFirst().getFirst().actorId() == 1, "new observations replace and reorder reports");
        reports.observe(3, mutable, 1, true, false, 9);
        check(reports.size() == 2, "out-of-order observations are ignored");
        reports.observe(1, mutable, 10, true, false, 13);
        check(reports.size() == 1 && reports.newestFirst().getFirst().actorId() == 2, "clear stage removes the actor report");
        reports.observe(2, mutable, 2, false, false, 14);
        check(reports.size() == 0, "resolved actor is removed");
        reports.observe(4, mutable, 0, true, false, 15);
        reports.resolve(4);
        check(reports.size() == 0, "entity arrival removes an unknown actor");
        for (int i = 0; i <= UnknownBreakReports.CAPACITY; i++) reports.observe(i, mutable, 1, true, false, 20 + i);
        check(reports.size() == UnknownBreakReports.CAPACITY && reports.evicted() == 1, "capacity evicts the oldest actor");
        check(reports.newestFirst().getLast().actorId() == 1, "the earliest report is evicted");
        reports.expire(20 + UnknownBreakReports.CAPACITY, 10);
        check(reports.size() == 10, "reports expire at their inclusive lifetime boundary");
        reports.expire(0, 10);
        check(reports.size() == 10, "future reports do not expire early");
        reports.clear();
        check(reports.size() == 0 && reports.evicted() == 0, "world reset clears reports and counters");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
