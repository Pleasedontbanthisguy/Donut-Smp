/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.UUID;

public final class DropPickupReportsTest {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var reports = new DropPickupReports();
        var first = report(1, 64, 7, -54, 10);
        check(reports.observe(first), "known item and positive packet amount are accepted");
        check(reports.recent(10).getFirst().amount() == 7 && reports.recent(10).getFirst().y() == -54,
            "pickup amount and position are preserved separately from stack size");
        check(!reports.observe(report(2, 3, 0, 0, 10)) && !reports.observe(report(3, 3, 1, Double.NaN, 10)),
            "zero amounts and invalid positions cannot produce a report");
        check(reports.observe(report(1, 10, 2, 0, 11)) && reports.recent(11).size() == 1,
            "a newer pickup replaces the old report for the same item entity");
        check(reports.recent(110).size() == 1 && reports.recent(111).isEmpty(), "reports expire at the five-second boundary");
        for (int i = 1; i <= DropPickupReports.LIMIT + 1; i++) reports.observe(report(i, 1, 1, 0, 200));
        check(reports.recent(200).size() == DropPickupReports.LIMIT && reports.recent(200).getLast().id() == 2,
            "the pickup cache evicts its oldest entry at capacity");
        reports.clear();
        check(reports.recent(200).isEmpty(), "world cleanup clears pickup reports");

        var filtered = new ESP.DropConfig(List.of(Items.DIAMOND), "diamond", 0, 0, 0, 10, 128, ESP.DropOrigin.Player);
        check(ESP.dropPickupReportMatches(first, filtered, new String[]{"diamond"}, 1_000_000, -1000),
            "matching pickup reports can be found at unrestricted distance and height");
        check(!ESP.dropPickupReportMatches(first, filtered, new String[]{"gold"}, 1, 0), "pickup names honor search terms");
        var other = new ESP.DropConfig(List.of(Items.GOLD_INGOT), "", 0, 0, 0, 1, 128, ESP.DropOrigin.Player);
        check(!ESP.dropPickupReportMatches(first, other, new String[0], 1, 0), "pickup reports honor the item filter");
        var bounded = new ESP.DropConfig(List.of(), "", 10, 0, 3, 65, 128, ESP.DropOrigin.Player);
        check(!ESP.dropPickupReportMatches(first, bounded, new String[0], 1, 0), "minimum stack applies to the observed stack, not the pickup amount");
        var range = new ESP.DropConfig(List.of(), "", 10, 0, 3, 1, 128, ESP.DropOrigin.Player);
        check(!ESP.dropPickupReportMatches(first, range, new String[0], 121, 0)
            && !ESP.dropPickupReportMatches(first, range, new String[0], 1, 4), "pickup reports respect range and height filters");
    }

    private static DropPickupReports.Report report(int id, int stack, int amount, double y, long tick) {
        return new DropPickupReports.Report(new UUID(0, id), id, Items.DIAMOND, "minecraft:diamond", "Diamond", stack, amount, 0, y, 0, tick);
    }

    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
