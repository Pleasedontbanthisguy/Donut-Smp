/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

import java.util.ArrayList;
import java.util.List;

public final class KillAuraTargetRetentionTest {
    public static void main(String[] args) {
        retainsPrimaryWhenRankingChanges();
        releasesWhenIneligible();
        reconsidersAtConfiguredBoundary();
        unlimitedRetentionAndClear();
        respectsMultipleTargetLimit();
    }

    private static void retainsPrimaryWhenRankingChanges() {
        var first = new Object();
        var second = new Object();
        var retention = new KillAuraTargetRetention<Object>();
        var candidates = list(first);
        retention.apply(candidates, false, 20, 1);
        check(candidates.equals(List.of(first)) && retention.heldTicks() == 1, "first candidate becomes primary");
        candidates = list(second);
        retention.apply(candidates, true, 20, 1);
        check(candidates.equals(List.of(first)) && retention.heldTicks() == 2,
            "an eligible primary survives a ranking change even when not in the truncated list");
    }

    private static void releasesWhenIneligible() {
        var old = new Object();
        var replacement = new Object();
        var retention = new KillAuraTargetRetention<Object>();
        retention.apply(list(old), false, 0, 1);
        var candidates = list(replacement);
        retention.apply(candidates, false, 0, 1);
        check(candidates.equals(List.of(replacement)) && retention.target() == replacement,
            "a removed, invalid or out-of-range primary must be replaced immediately");
        candidates.clear();
        retention.apply(candidates, false, 0, 1);
        check(candidates.isEmpty() && retention.target() == null && retention.heldTicks() == 0,
            "losing all targets clears the lock");
    }

    private static void reconsidersAtConfiguredBoundary() {
        var first = new Object();
        var second = new Object();
        var retention = new KillAuraTargetRetention<Object>();
        retention.apply(list(first), false, 2, 1);
        var candidates = list(second);
        retention.apply(candidates, true, 2, 1);
        check(candidates.getFirst() == first, "a two-tick hold includes the next sample");
        candidates = list(second);
        retention.apply(candidates, true, 2, 1);
        check(candidates.getFirst() == second && retention.heldTicks() == 1,
            "priority is reconsidered immediately after the hold expires");
        candidates = list(first);
        retention.apply(candidates, true, 1, 1);
        check(candidates.getFirst() == first, "one-tick hold reconsiders on the next sample");
    }

    private static void unlimitedRetentionAndClear() {
        var first = new Object();
        var other = new Object();
        var retention = new KillAuraTargetRetention<Object>();
        retention.apply(list(first), false, 0, 1);
        for (int i = 0; i < 1000; i++) {
            var candidates = list(other);
            retention.apply(candidates, true, 0, 1);
            check(candidates.getFirst() == first, "zero holds an eligible target without a time limit");
        }
        retention.clear();
        var candidates = list(other);
        retention.apply(candidates, true, 0, 1);
        check(candidates.getFirst() == other && retention.heldTicks() == 1, "clear ends retention across pauses");
    }

    private static void respectsMultipleTargetLimit() {
        var first = new Object();
        var second = new Object();
        var third = new Object();
        var retention = new KillAuraTargetRetention<Object>();
        retention.apply(list(first, second), false, 10, 2);
        var candidates = list(second, first, third);
        retention.apply(candidates, true, 10, 2);
        check(candidates.equals(List.of(first, second)), "retained primary is not duplicated and lower ranks are trimmed");
        candidates = list(first, first, second);
        retention.apply(candidates, true, 10, 3);
        check(candidates.equals(List.of(first, second)), "duplicate primary entries are removed by identity");
        retention.apply(candidates, true, 10, 0);
        check(candidates.isEmpty() && retention.target() == null, "invalid target limit clears the result safely");
    }

    @SafeVarargs
    private static <T> ArrayList<T> list(T... values) {
        return new ArrayList<>(List.of(values));
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
