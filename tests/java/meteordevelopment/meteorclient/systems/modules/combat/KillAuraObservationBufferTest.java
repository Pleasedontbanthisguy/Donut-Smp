/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

public final class KillAuraObservationBufferTest {
    private record Sample(int id, double distanceSquared, boolean aimed) {}

    public static void main(String[] args) {
        nearestCandidatesWin();
        aimedEntityHasPriority();
        equalDistancesAreStable();
        rangeBoundaryAndInvalidData();
        reportsPartialSnapshots();
        snapshotsCannotBeChanged();
        rejectsInvalidConfiguration();
        compareAgainstSortedReference();
    }

    private static void nearestCandidatesWin() {
        var buffer = new KillAuraObservationBuffer<String>(3, 32);
        buffer.consider("far", 200, false);
        buffer.consider("near", 4, false);
        buffer.consider("middle", 20, false);
        buffer.consider("closer", 1, false);
        var list = buffer.snapshot();
        check(list.size() == 3 && names(list).equals(List.of("closer", "near", "middle")),
            "only the nearest observations remain in distance order");
        check(buffer.partial(), "omitting a valid observation marks the snapshot partial");
    }

    private static void aimedEntityHasPriority() {
        var buffer = new KillAuraObservationBuffer<String>(2, 32);
        buffer.consider("near", 1, false);
        buffer.consider("nearer", 0, false);
        buffer.consider("aimed", 900, true);
        check(names(buffer.snapshot()).equals(List.of("aimed", "nearer")),
            "the aimed entity takes priority over an un-aimed entity");
        buffer.consider("closer aimed", 100, true);
        check(names(buffer.snapshot()).equals(List.of("closer aimed", "aimed")),
            "the nearest aimed observations win when the bound is exceeded");
    }

    private static void equalDistancesAreStable() {
        var buffer = new KillAuraObservationBuffer<String>(2, 32);
        buffer.consider("first", 4, false);
        buffer.consider("second", 4, false);
        buffer.consider("third", 4, false);
        check(names(buffer.snapshot()).equals(List.of("first", "second")),
            "equal candidates preserve scan order rather than flickering");
        buffer.consider("aimed", 4, true);
        check(names(buffer.snapshot()).equals(List.of("aimed", "first")),
            "aim priority replaces the latest equally distant candidate");
    }

    private static void rangeBoundaryAndInvalidData() {
        var buffer = new KillAuraObservationBuffer<String>(3, 32);
        buffer.consider(null, 1, true);
        buffer.consider("negative", -1, true);
        buffer.consider("not a number", Double.NaN, true);
        buffer.consider("infinite", Double.POSITIVE_INFINITY, true);
        buffer.consider("outside", Math.nextUp(1024), true);
        check(buffer.snapshot().isEmpty() && !buffer.partial(), "invalid or distant data is excluded");
        buffer.consider("boundary", 1024, false);
        check(names(buffer.snapshot()).equals(List.of("boundary")), "the diagnostic range is inclusive");
    }

    private static void reportsPartialSnapshots() {
        var buffer = new KillAuraObservationBuffer<String>(1, 32);
        buffer.consider("first", 1, false);
        buffer.consider("outside", 2000, true);
        check(!buffer.partial(), "entities outside the diagnostic range do not imply a truncated list");
        buffer.consider("second", 2, false);
        check(buffer.partial(), "an omitted in-range entity makes the snapshot partial");
        check(names(buffer.snapshot()).equals(List.of("first")), "an inferior candidate cannot displace the best one");
    }

    private static void snapshotsCannotBeChanged() {
        var buffer = new KillAuraObservationBuffer<String>(2, 32);
        buffer.consider("one", 1, false);
        var first = buffer.snapshot();
        try {
            first.clear();
            throw new AssertionError("snapshot must be immutable");
        } catch (UnsupportedOperationException expected) {
            // The displayed snapshot cannot mutate the buffer.
        }
        buffer.consider("two", 2, false);
        check(names(first).equals(List.of("one")), "earlier snapshots do not change after a later observation");
        check(names(buffer.snapshot()).equals(List.of("one", "two")), "a fresh snapshot includes the new observation");
    }

    private static void rejectsInvalidConfiguration() {
        invalid(0, 32);
        invalid(-1, 32);
        invalid(1, -1);
        invalid(1, Double.NaN);
        invalid(1, Double.POSITIVE_INFINITY);
        invalid(1, Double.MAX_VALUE);
        var zeroRange = new KillAuraObservationBuffer<String>(1, 0);
        zeroRange.consider("same position", 0, false);
        zeroRange.consider("farther", 0.01, true);
        check(names(zeroRange.snapshot()).equals(List.of("same position")), "zero range includes only zero distance");
    }

    private static void invalid(int limit, double range) {
        try {
            new KillAuraObservationBuffer<>(limit, range);
            throw new AssertionError("invalid collector configuration must be rejected");
        } catch (IllegalArgumentException expected) {
            // Invalid configuration is never accepted.
        }
    }

    private static void compareAgainstSortedReference() {
        Random random = new Random(26041);
        Comparator<Sample> ranking = Comparator.comparing(Sample::aimed).reversed()
            .thenComparingDouble(Sample::distanceSquared).thenComparingInt(Sample::id);
        for (int run = 0; run < 1000; run++) {
            int limit = 1 + random.nextInt(20);
            var buffer = new KillAuraObservationBuffer<Integer>(limit, 32);
            List<Sample> valid = new ArrayList<>();
            int count = random.nextInt(100);
            for (int i = 0; i < count; i++) {
                double distance = random.nextInt(1500);
                boolean aimed = random.nextInt(20) == 0;
                buffer.consider(i, distance, aimed);
                if (distance <= 1024) valid.add(new Sample(i, distance, aimed));
            }
            valid.sort(ranking);
            var actual = buffer.snapshot();
            check(actual.size() == Math.min(limit, valid.size()), "snapshot size matches the bounded reference");
            check(buffer.partial() == (valid.size() > limit), "partial flag matches the number of in-range candidates");
            for (int i = 0; i < actual.size(); i++) {
                var expected = valid.get(i);
                var observed = actual.get(i);
                check(observed.entity() == expected.id()
                        && observed.distanceSquared() == expected.distanceSquared()
                        && observed.aimed() == expected.aimed(),
                    "bounded heap agrees with the fully sorted reference");
            }
        }
    }

    private static List<String> names(List<KillAuraObservationBuffer.Observation<String>> observations) {
        return observations.stream().map(KillAuraObservationBuffer.Observation::entity).toList();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
