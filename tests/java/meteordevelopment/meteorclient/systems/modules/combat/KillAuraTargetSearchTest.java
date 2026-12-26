/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

public final class KillAuraTargetSearchTest {
    private record Candidate(int id, KillAuraTargetSearch.Reason reason, double distanceSquared, boolean aimed) {}

    public static void main(String[] args) {
        choosesNearestRejectedEntity();
        aimedEntityHasPriority();
        rejectsInvalidObservations();
        boundaryAndStableTies();
        resetDropsPreviousWorldState();
        randomizedReferenceComparison();
        explainsEachFilter();
    }

    private static void choosesNearestRejectedEntity() {
        var search = new KillAuraTargetSearch<String>();
        search.reset();
        search.consider("distant", KillAuraTargetSearch.Reason.OutOfRange, 100, false);
        search.consider("nearby", KillAuraTargetSearch.Reason.TypeNotSelected, 4, false);
        search.consider("middle", KillAuraTargetSearch.Reason.Obstructed, 25, false);
        check("nearby".equals(search.candidate()), "nearest rejected entity is selected");
        check(search.reason() == KillAuraTargetSearch.Reason.TypeNotSelected,
            "the selected entity and its reason stay together");
    }

    private static void aimedEntityHasPriority() {
        var search = new KillAuraTargetSearch<String>();
        search.reset();
        search.consider("nearest", KillAuraTargetSearch.Reason.Friend, 1, false);
        search.consider("aimed", KillAuraTargetSearch.Reason.TypeNotSelected, 100, true);
        search.consider("nearer", KillAuraTargetSearch.Reason.Age, 0.25, false);
        check("aimed".equals(search.candidate()), "the aimed entity takes priority over nearer rejections");
        check(search.reason() == KillAuraTargetSearch.Reason.TypeNotSelected, "its own reason is reported");
        search.consider("closer aimed", KillAuraTargetSearch.Reason.Obstructed, 25, true);
        check("closer aimed".equals(search.candidate()), "nearer aimed candidate wins if several are supplied");
        check(search.reason() == KillAuraTargetSearch.Reason.Obstructed, "replacement updates the reason");
    }

    private static void rejectsInvalidObservations() {
        var search = new KillAuraTargetSearch<String>();
        search.reset();
        search.consider(null, KillAuraTargetSearch.Reason.Friend, 1, true);
        search.consider("eligible", null, 1, true);
        search.consider("negative", KillAuraTargetSearch.Reason.OutOfRange, -1, true);
        search.consider("nan", KillAuraTargetSearch.Reason.OutOfRange, Double.NaN, true);
        search.consider("infinity", KillAuraTargetSearch.Reason.OutOfRange, Double.POSITIVE_INFINITY, true);
        search.consider("too far", KillAuraTargetSearch.Reason.OutOfRange, 1025, true);
        check(search.candidate() == null && search.reason() == null, "invalid observations cannot become a diagnosis");
        search.consider("valid", KillAuraTargetSearch.Reason.Friend, 9, false);
        search.consider("invalid replacement", KillAuraTargetSearch.Reason.Age, Double.NEGATIVE_INFINITY, true);
        check("valid".equals(search.candidate()), "invalid later input cannot replace a valid diagnosis");
    }

    private static void boundaryAndStableTies() {
        var search = new KillAuraTargetSearch<String>();
        search.reset();
        double boundary = KillAuraTargetSearch.DIAGNOSTIC_RANGE * KillAuraTargetSearch.DIAGNOSTIC_RANGE;
        search.consider("boundary", KillAuraTargetSearch.Reason.OutOfRange, boundary, false);
        check("boundary".equals(search.candidate()), "the diagnostic boundary is inclusive");
        search.consider("outside", KillAuraTargetSearch.Reason.Friend, Math.nextUp(boundary), true);
        check("boundary".equals(search.candidate()), "even an aimed observation beyond the bound is not reported");
        search.consider("same distance", KillAuraTargetSearch.Reason.Age, boundary, false);
        check("boundary".equals(search.candidate()), "ties preserve the first observed entity");
        search.consider("same distance aimed", KillAuraTargetSearch.Reason.Age, boundary, true);
        check("same distance aimed".equals(search.candidate()), "aim priority applies at equal distance");
    }

    private static void resetDropsPreviousWorldState() {
        var search = new KillAuraTargetSearch<Object>();
        Object oldEntity = new Object();
        search.reset();
        search.consider(oldEntity, KillAuraTargetSearch.Reason.Owned, 4, true);
        check(search.candidate() == oldEntity, "the initial observation is retained during the scan");
        search.reset();
        check(search.candidate() == null && search.reason() == null, "reset removes old entity and reason");
        Object nextEntity = new Object();
        search.consider(nextEntity, KillAuraTargetSearch.Reason.Creative, 100, false);
        check(search.candidate() == nextEntity && search.reason() == KillAuraTargetSearch.Reason.Creative,
            "a later scan starts independently of the previous aimed candidate");
    }

    private static void randomizedReferenceComparison() {
        Random random = new Random(20261223);
        var reasons = KillAuraTargetSearch.Reason.values();
        Comparator<Candidate> ranking = Comparator.comparing(Candidate::aimed).reversed()
            .thenComparingDouble(Candidate::distanceSquared).thenComparingInt(Candidate::id);
        for (int round = 0; round < 1000; round++) {
            var search = new KillAuraTargetSearch<Integer>();
            search.reset();
            List<Candidate> candidates = new ArrayList<>();
            int count = random.nextInt(40);
            for (int i = 0; i < count; i++) {
                double distance = random.nextInt(1500);
                boolean aimed = random.nextInt(20) == 0;
                var reason = reasons[random.nextInt(reasons.length)];
                search.consider(i, reason, distance, aimed);
                if (distance <= 1024) candidates.add(new Candidate(i, reason, distance, aimed));
            }
            Candidate expected = candidates.stream().min(ranking).orElse(null);
            check((expected == null && search.candidate() == null)
                    || (expected != null && Integer.valueOf(expected.id()).equals(search.candidate())
                        && expected.reason() == search.reason()),
                "bounded one-pass selection matches a sorted reference");
        }
    }

    private static void explainsEachFilter() {
        for (var reason : KillAuraTargetSearch.Reason.values()) {
            check(!reason.label.isBlank(), "every rejection has a short overlay label");
            check(!reason.explanation.isBlank(), "every rejection has a detailed explanation");
        }
        check(KillAuraTargetSearch.Reason.TypeNotSelected.explanation.contains("Entities"),
            "an excluded entity type points to the relevant setting");
        check(KillAuraTargetSearch.Reason.Friend.explanation.contains("protection"),
            "friend rejection is explained without silently changing protection");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
