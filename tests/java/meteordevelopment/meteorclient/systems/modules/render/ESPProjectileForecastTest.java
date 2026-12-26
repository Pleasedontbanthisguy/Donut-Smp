/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class ESPProjectileForecastTest {
    public static void main(String[] args) {
        selectionAndBounds();
        incompleteAndContactSummary();
        journalTransitions();
        journalIsBounded();
        exportsAreEscaped();
    }

    private static ESP.ProjectilePoint point(int id, double distance, double closing, boolean self) {
        return new ESP.ProjectilePoint(new UUID(0, id), id, "arrow", "owner", self, self,
            id, 70, 0, distance * distance, closing);
    }

    private static ESP.ForecastPath path(ESP.ProjectilePoint point, ESP.ForecastOutcome outcome, int ticks) {
        return new ESP.ForecastPath(point, outcome, ticks, new Vec3(0, 70, 0), List.of(new Vec3(0, 70, 0)));
    }

    private static ESP.ForecastConfig config(int ticks, int limit, boolean ignoreOwn, ESP.ForecastOrder order) {
        return new ESP.ForecastConfig(ticks, limit, ignoreOwn, true, order, 10);
    }

    private static void selectionAndBounds() {
        var own = point(1, 1, 9, true);
        var near = point(2, 2, 1, false);
        var fast = point(3, 5, 4, false);
        var invalid = point(4, Double.NaN, 0, false);
        var bounded = config(100, 100, true, ESP.ForecastOrder.Closing);
        check(bounded.ticks() == 40 && bounded.limit() == 16, "work limits are clamped");
        check(config(-1, 0, false, null).ticks() == 2, "minimum simulation ticks");
        check(config(-1, 0, false, null).limit() == 1, "minimum sample limit");
        var candidates = ESP.forecastCandidates(List.of(own, near, fast, invalid), bounded);
        check(candidates.equals(List.of(fast, near)), "closing priority, own and invalid filters");
        candidates = ESP.forecastCandidates(List.of(fast, near, own), config(20, 8, false, ESP.ForecastOrder.Nearest));
        check(candidates.equals(List.of(own, near, fast)), "nearest priority includes own when configured");
        check(!path(near, ESP.ForecastOutcome.Horizon, -1).valid(), "negative forecast ticks rejected");
    }

    private static void incompleteAndContactSummary() {
        var near = point(1, 2, 1, false);
        var far = point(2, 4, 3, false);
        var unknown = path(near, ESP.ForecastOutcome.Unknown, 3);
        var contact = path(far, ESP.ForecastOutcome.PlayerContact, 8);
        var earlier = path(near, ESP.ForecastOutcome.PlayerContact, 2);
        var config = config(20, 8, true, ESP.ForecastOrder.Closing);
        var none = new ESP.ForecastSnapshot(null, config, 2, List.of(), 0, 0, 0, false);
        check(ESP.forecastSummary(none).contains("No projectiles"), "empty sample is distinguished");
        var emptyPartial = new ESP.ForecastSnapshot(null, config, 2, List.of(), 0, 0, 0, true);
        check(ESP.forecastSummary(emptyPartial).contains("partial"),
            "a truncated sample remains partial when every sampled projectile is filtered out");
        var unavailable = new ESP.ForecastSnapshot(null, config, 2, List.of(unknown), 2, 1, 2, false);
        check(unavailable.unknown() == 2 && unavailable.incomplete(), "unknown and unsupported count as incomplete");
        check(ESP.forecastSummary(unavailable).contains("No complete"), "unknown paths do not imply safety");
        var partial = new ESP.ForecastSnapshot(null, config, 2, List.of(path(near, ESP.ForecastOutcome.Horizon, 20)), 1, 0, 4, true);
        check(ESP.forecastSummary(partial).contains("partial"), "truncated sample is explicitly partial");
        var contacts = new ESP.ForecastSnapshot(null, config, 2, List.of(contact, earlier), 2, 0, 2, false);
        check(contacts.contacts() == 2 && contacts.earliestContact() == earlier, "earliest possible contact wins");
        check(ESP.forecastSummary(contacts).contains("2 ticks"), "summary uses earliest estimate");
    }

    private static void journalTransitions() {
        var journal = new ESP.ForecastJournal();
        var arrow = point(1, 2, 1, false);
        var distant = path(arrow, ESP.ForecastOutcome.PlayerContact, 12);
        var contact = path(arrow, ESP.ForecastOutcome.PlayerContact, 5);
        var unknown = path(arrow, ESP.ForecastOutcome.Unknown, 2);
        var horizon = path(arrow, ESP.ForecastOutcome.Horizon, 20);
        journal.observe(List.of(distant), 1, 10);
        check(journal.newContacts() == 0, "contact outside alert threshold is quiet");
        journal.observe(List.of(contact, contact), 2, 10);
        check(journal.newContacts() == 1 && journal.recent().size() == 1, "first contact recorded once");
        journal.observe(List.of(unknown), 3, 10);
        journal.observe(List.of(), 4, 10);
        journal.observe(List.of(contact), 5, 10);
        check(journal.newContacts() == 0, "unknown and omitted samples do not create repeat alerts");
        journal.observe(List.of(horizon), 6, 10);
        journal.observe(List.of(contact), 7, 10);
        check(journal.newContacts() == 1 && journal.recent().size() == 2, "known exit then reentry records a contact");
        journal.clearEvents();
        journal.observe(List.of(contact), 8, 10);
        check(journal.recent().isEmpty() && journal.newContacts() == 0, "clearing history preserves alert baseline");
        journal.observe(List.of(contact), 208, 10);
        check(journal.newContacts() == 1, "old omitted identities eventually expire");
        journal.clear();
        check(journal.recent().isEmpty(), "world reset clears history");
    }

    private static void journalIsBounded() {
        var journal = new ESP.ForecastJournal();
        var observations = new ArrayList<ESP.ForecastPath>();
        for (int i = 1; i <= 160; i++) {
            observations.add(path(point(i, i, 1, false), ESP.ForecastOutcome.PlayerContact, 1));
        }
        journal.observe(observations, 1, 10);
        check(journal.recent().size() == 64, "event history remains bounded");
        check(journal.recent().getFirst().uuid().equals(new UUID(0, 160)), "history is newest first");
    }

    private static void exportsAreEscaped() {
        var point = new ESP.ProjectilePoint(new UUID(0, 3), 3, "arrow", "=owner", true, false,
            1, 2, 3, 4, 5);
        var sample = path(point, ESP.ForecastOutcome.PlayerContact, 2);
        var snapshot = new ESP.ForecastSnapshot(null, config(20, 8, true, ESP.ForecastOrder.Closing),
            10, List.of(sample), 1, 0, 1, false);
        var report = ESP.buildForecastReport(snapshot, "test", 12);
        check(report.rows() == 1 && report.content().contains("\"'=owner\""), "CSV escapes spreadsheet formulas");
        check(report.content().contains("PlayerContact"), "CSV records forecast outcome");
        var journal = new ESP.ForecastJournal();
        journal.observe(List.of(sample), 10, 10);
        var history = ESP.buildForecastHistoryReport(journal.recent(), "test", 12);
        check(history.rows() == 1 && history.content().contains("\"'=owner\""), "history CSV escapes labels");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
