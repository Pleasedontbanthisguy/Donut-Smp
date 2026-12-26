/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

import java.util.UUID;

public final class KillAuraDiagnosticsTest {
    public static void main(String[] args) {
        reportsDecisionsWithoutClaimingHits();
        optionalHistoryIsBounded();
        worldAndActivationIsolation();
        sanitizesNamesAndFormatsTicks();
        reportsTargetSearch();
        recordsSearchChanges();
    }

    private static void reportsDecisionsWithoutClaimingHits() {
        Object world = new Object();
        var status = new KillAuraDiagnostics();
        status.begin(world);
        check(status.phase() == KillAuraDiagnostics.Phase.Waiting && status.currentWorld(world), "activation starts waiting");
        status.tick();
        status.transition(KillAuraDiagnostics.Phase.Cooldown, new UUID(0, 7), "Target", true);
        status.transition(KillAuraDiagnostics.Phase.Cooldown, new UUID(0, 7), "Target", true);
        check(status.events().size() == 1, "unchanged decisions do not flood history");
        status.transition(KillAuraDiagnostics.Phase.Cooldown, new UUID(0, 8), "Replacement", true);
        check(status.events().size() == 2 && status.target().equals("Replacement"),
            "a different entity is reported even if its numeric game ID was reused");
        status.transition(KillAuraDiagnostics.Phase.Queued, new UUID(0, 7), "Target", true);
        status.sent(new UUID(0, 7), "Target", true);
        check(status.sent() == 1 && status.canceled() == 0 && status.phase() == KillAuraDiagnostics.Phase.Sent,
            "outgoing attacks are counted as requests");
        status.canceled(KillAuraDiagnostics.Phase.AimChanged, new UUID(0, 7), "Target", true);
        check(status.sent() == 1 && status.canceled() == 1, "canceled attempts have a separate count");
        check(status.phase().label.contains("aim") && status.target().equals("Target"), "the rejection reason and target are available");
    }

    private static void optionalHistoryIsBounded() {
        var status = new KillAuraDiagnostics();
        status.begin(new Object());
        status.transition(KillAuraDiagnostics.Phase.NoTarget, null, "", false);
        check(status.phase() == KillAuraDiagnostics.Phase.NoTarget && status.events().isEmpty(),
            "status remains available when history recording is disabled");
        for (int i = 0; i < KillAuraDiagnostics.HISTORY_LIMIT + 20; i++) {
            status.tick();
            status.transition(i % 2 == 0 ? KillAuraDiagnostics.Phase.Queued : KillAuraDiagnostics.Phase.Cooldown,
                new UUID(0, i), "Entity " + i, true);
        }
        var events = status.events();
        check(events.size() == KillAuraDiagnostics.HISTORY_LIMIT, "history is bounded");
        check(events.getFirst().target().equals("Entity " + (KillAuraDiagnostics.HISTORY_LIMIT + 19)), "newest events appear first");
        try {
            events.clear();
            throw new AssertionError("event snapshot must be immutable");
        } catch (UnsupportedOperationException expected) {
            // Callers cannot alter the stored history.
        }
        status.clearHistory();
        check(status.events().isEmpty() && status.phase() == KillAuraDiagnostics.Phase.Cooldown,
            "clearing history must not reset live status");
    }

    private static void worldAndActivationIsolation() {
        Object first = new Object();
        Object second = new Object();
        var status = new KillAuraDiagnostics();
        status.begin(first);
        Object generation = status.generation();
        check(status.current(generation, first), "current world and activation can read status");
        check(!status.current(generation, second) && !status.current(generation, null),
            "another or missing world cannot read old status");
        status.sent(new UUID(0, 1), "Old target", true);
        status.begin(first);
        check(!status.current(generation, first) && status.sent() == 0 && status.events().isEmpty(),
            "a new activation invalidates old menu actions and clears counters");
    }

    private static void sanitizesNamesAndFormatsTicks() {
        var status = new KillAuraDiagnostics();
        status.begin(new Object());
        for (int i = 0; i < 30; i++) status.tick();
        status.transition(KillAuraDiagnostics.Phase.Sent, new UUID(0, 1), "  A\n" + "x".repeat(100), true);
        var event = status.events().getFirst();
        check(!event.target().contains("\n") && event.target().codePointCount(0, event.target().length()) <= 64,
            "untrusted names are bounded and control characters are removed");
        check(KillAuraDiagnostics.eventText(event).startsWith("1.5s · Attack request sent"),
            "history uses activation-relative ticks and labels outgoing requests accurately");
    }

    private static void reportsTargetSearch() {
        var status = new KillAuraDiagnostics();
        Object firstWorld = new Object();
        status.begin(firstWorld);
        status.searchResult(KillAuraTargetSearch.Reason.TypeNotSelected, "  Cow\n" + "x".repeat(100), false);
        check(status.searchSummary().contains("type"), "the summary identifies the relevant filter");
        check(status.searchDetail().contains("Entities"), "the details identify the relevant control");
        check(!status.searchTarget().contains("\n") && status.searchTarget().length() <= 64,
            "the nearby entity name is bounded and sanitized");
        status.searchResult(null, "old name", true);
        check(status.searchSummary().contains("crosshair") && status.searchTarget().isEmpty(),
            "only-on-look without an aimed entity cannot retain an earlier name");
        status.clearSearch();
        check(status.searchSummary().contains("nearby") && status.searchTarget().isEmpty(),
            "clearing a search restores the general no-observation result");
        status.searchResult(KillAuraTargetSearch.Reason.Friend, "Friend", false);
        status.begin(new Object());
        check(!status.currentWorld(firstWorld) && status.searchTarget().isEmpty()
            && status.searchSummary().contains("nearby"), "a new world or activation clears search diagnostics");
    }

    private static void recordsSearchChanges() {
        var status = new KillAuraDiagnostics();
        status.begin(new Object());
        UUID cow = new UUID(1, 1);
        status.searchResult(KillAuraTargetSearch.Reason.TypeNotSelected, "Cow", false);
        status.transition(KillAuraDiagnostics.Phase.NoTarget, null, "", true);
        status.recordSearch(cow, true);
        check(status.events().size() == 1 && status.events().getFirst().detail().equals("Entity type not selected"),
            "entering No Target keeps the actual rejection without a duplicate generic event");
        status.tick();
        status.recordSearch(cow, true);
        check(status.events().size() == 1, "unchanged observations do not flood history");
        status.searchResult(KillAuraTargetSearch.Reason.OutOfRange, "Cow", false);
        status.recordSearch(cow, true);
        check(status.events().size() == 2 && status.events().getFirst().detail().equals("Outside attack range"),
            "a changed filter is kept even if the overall phase stays No Target");
        status.recordSearch(new UUID(1, 2), true);
        check(status.events().size() == 3, "a different observed entity is a separate decision");
        status.recordSearch(cow, false);
        int before = status.events().size();
        status.recordSearch(cow, false);
        check(status.events().size() == before, "disabled recording does not add events");
        status.recordSearch(cow, true);
        check(status.events().size() == before + 1, "reenabling recording captures the current reason");
        status.clearHistory();
        status.recordSearch(cow, true);
        check(status.events().size() == 1, "clearing history allows the current reason to be recorded again");
        status.transition(KillAuraDiagnostics.Phase.Cooldown, cow, "Cow", true);
        status.transition(KillAuraDiagnostics.Phase.NoTarget, null, "", true);
        status.recordSearch(cow, true);
        check(status.events().getFirst().detail().equals("Outside attack range"),
            "returning to No Target records the reason again");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
