/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.misc;

import net.minecraft.core.BlockPos;
import java.util.UUID;

public final class PlayerFinderHistoryTest {
    public static void main(String[] args) {
        var history = new PlayerFinderHistory();
        UUID first = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID second = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID third = UUID.fromString("00000000-0000-0000-0000-000000000003");
        var mutable = new BlockPos.MutableBlockPos(1, 2, 3);
        history.observe(new PlayerFinderHistory.Sighting(first, "First", mutable, 10), 2);
        mutable.set(4, 5, 6);
        check(history.snapshot().getFirst().pos().equals(new BlockPos(1, 2, 3)), "stored position is immutable");
        history.observe(new PlayerFinderHistory.Sighting(second, "Second", mutable, 11), 2);
        history.observe(new PlayerFinderHistory.Sighting(first, "First", mutable, 12), 2);
        check(history.snapshot().size() == 2 && history.snapshot().getLast().id().equals(first), "same identity refreshes its sighting");
        check(!history.observe(new PlayerFinderHistory.Sighting(third, "Old", mutable, 9), 2), "out-of-order data is rejected");
        history.observe(new PlayerFinderHistory.Sighting(third, "Third", mutable, 13), 2);
        check(history.evicted() == 1 && history.snapshot().stream().noneMatch(item -> item.id().equals(second)), "oldest identity is evicted");
        history.expire(22, 10);
        check(history.snapshot().size() == 1 && history.snapshot().getFirst().id().equals(third), "expiration is inclusive");
        history.expire(12, 10);
        check(history.snapshot().size() == 1, "future sightings do not expire early");
        history.clear();
        check(history.snapshot().isEmpty() && history.evicted() == 0, "world reset clears history and counters");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
