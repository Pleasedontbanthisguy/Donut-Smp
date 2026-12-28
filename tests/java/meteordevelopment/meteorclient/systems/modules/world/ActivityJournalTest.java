/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;

public final class ActivityJournalTest {
    public static void main(String[] args) {
        ActivityJournal journal = new ActivityJournal();
        var mutable = new BlockPos.MutableBlockPos(-1, 32, -1);
        check(journal.record(new ActivityJournal.Observation(ActivityJournal.Kind.BREAK_REPORT, mutable, 10, true), 2), "first report accepted");
        mutable.set(10, 10, 10);
        check(journal.snapshot().getFirst().position().equals(new BlockPos(-1, 32, -1)), "positions are copied");
        journal.record(observation(ActivityJournal.Kind.STORAGE_SOUND, 2, 0, 0, 11), 2);
        journal.record(observation(ActivityJournal.Kind.BREAK_REPORT, -1, 32, -1, 12), 2);
        check(journal.size() == 2 && journal.evicted() == 0, "repeated report refreshes its entry");
        check(journal.newestFirst().getFirst().time() == 12, "refresh moves entry to newest");
        check(!journal.record(observation(ActivityJournal.Kind.ADDED, 9, 0, 0, 9), 2), "out-of-order timestamp is rejected");
        journal.record(observation(ActivityJournal.Kind.ADDED, 3, 0, 0, 13), 2);
        check(journal.evicted() == 1 && journal.snapshot().stream().noneMatch(e -> e.kind() == ActivityJournal.Kind.STORAGE_SOUND),
            "oldest entry is evicted when capacity is reached");
        journal.expire(21, 10);
        check(journal.size() == 2, "entries remain before their lifetime");
        journal.expire(22, 10);
        check(journal.size() == 1 && journal.snapshot().getFirst().kind() == ActivityJournal.Kind.ADDED,
            "expiry includes the lifetime boundary");
        journal.expire(12, 10);
        check(journal.size() == 1, "a clock value before an entry does not expire it");
        journal.clear();
        check(journal.size() == 0 && journal.evicted() == 0, "clear resets session history");
        journal.record(observation(ActivityJournal.Kind.TRACKED_PLAYER, 1, 0, 1, 20), 5);
        journal.record(observation(ActivityJournal.Kind.TRACKED_PLAYER, 15, 31, 15, 21), 5);
        check(journal.size() == 1 && journal.snapshot().getFirst().position().equals(new BlockPos(15, 31, 15)),
            "tracked samples in one region do not inflate counts");
        journal.record(observation(ActivityJournal.Kind.TRACKED_PLAYER, 16, 31, 15, 22), 5);
        journal.record(observation(ActivityJournal.Kind.TRACKED_PLAYER, 15, -1, 15, 23), 5);
        check(journal.size() == 3, "distinct chunks and height bands retain separate samples");
        journal.trim(1);
        check(journal.size() == 1 && journal.evicted() == 2, "lowering capacity trims oldest observations");
    }

    private static ActivityJournal.Observation observation(ActivityJournal.Kind kind, int x, int y, int z, long time) {
        return new ActivityJournal.Observation(kind, new BlockPos(x, y, z), time, false);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
