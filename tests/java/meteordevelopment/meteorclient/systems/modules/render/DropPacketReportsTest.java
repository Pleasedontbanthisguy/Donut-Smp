/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.SharedConstants;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

public final class DropPacketReportsTest {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var reports = new DropPacketReports();
        UUID id = new UUID(0, 7);
        reports.observe(spawn(7, id, EntityTypes.ITEM, -10, -50, 20), 10);
        var report = reports.recent(10).getFirst();
        check(report.id() == 7 && report.uuid().equals(id) && report.y() == -50, "item packets retain exact reported positions even below zero");
        reports.observe(spawn(7, new UUID(0, 8), EntityTypes.PIG, 0, 0, 0), 11);
        check(reports.recent(11).isEmpty(), "a reused entity ID removes an old item report");
        reports.observe(spawn(1, id, EntityTypes.ITEM, 1, 2, 3), 12);
        reports.forget(1, new UUID(0, 9));
        check(reports.recent(12).size() == 1, "a different UUID cannot remove an earlier spawn report");
        reports.forget(1, id);
        check(reports.recent(12).isEmpty(), "a confirmed pickup removes its matching unknown spawn report");
        reports.observe(spawn(1, id, EntityTypes.ITEM, 1, 2, 3), 12);
        reports.observe(spawn(2, id, EntityTypes.ITEM, 4, 5, 6), 13);
        check(reports.recent(13).size() == 1 && reports.recent(13).getFirst().id() == 2, "a repeated UUID replaces its old report");
        reports.observe(spawn(3, new UUID(0, 3), EntityTypes.ITEM, Double.NaN, 0, 0), 13);
        check(reports.recent(13).size() == 1, "invalid coordinates are rejected");
        check(reports.recent(112).size() == 1 && reports.recent(113).isEmpty(), "reports expire after five seconds of ticks");
        for (int i = 0; i <= DropPacketReports.LIMIT; i++) {
            reports.observe(spawn(i, new UUID(1, i), EntityTypes.ITEM, i, 0, 0), 200);
        }
        check(reports.recent(200).size() == DropPacketReports.LIMIT && reports.recent(200).getLast().id() == 1,
            "the oldest report is evicted when the bounded cache fills");
        reports.clear();
        check(reports.recent(200).isEmpty(), "clearing a world removes all reports");

        var all = new ESP.DropConfig(List.of(), "", 0, 0, 0, 1, 128, ESP.DropOrigin.Player);
        check(ESP.dropPacketReportMatches(all, new String[0], false, false, 10_000, -50), "unknown reports honor unrestricted range and height");
        check(!ESP.dropPacketReportMatches(all, new String[0], true, false, 1, 0), "a tracked entity does not duplicate its packet report");
        check(!ESP.dropPacketReportMatches(all, new String[0], false, true, 1, 0), "an earlier sampled marker is not duplicated");
        check(!ESP.dropPacketReportMatches(all, new String[]{"diamond"}, false, false, 1, 0), "an unknown item cannot satisfy a name filter");
        var filtered = new ESP.DropConfig(List.of(Items.DIAMOND), "", 0, 0, 0, 1, 128, ESP.DropOrigin.Player);
        check(!ESP.dropPacketReportMatches(filtered, new String[0], false, false, 1, 0), "an unknown item cannot satisfy an item filter");
        var bounded = new ESP.DropConfig(List.of(), "", 10, 0, 3, 2, 128, ESP.DropOrigin.Player);
        check(!ESP.dropPacketReportMatches(bounded, new String[0], false, false, 1, 0), "an unknown count cannot satisfy a minimum stack filter");
        var range = new ESP.DropConfig(List.of(), "", 10, 0, 3, 1, 128, ESP.DropOrigin.Player);
        check(!ESP.dropPacketReportMatches(range, new String[0], false, false, 121, 0)
            && !ESP.dropPacketReportMatches(range, new String[0], false, false, 1, 4), "packet reports respect distance and height filters");
    }

    private static ClientboundAddEntityPacket spawn(int id, UUID uuid, EntityType<?> type, double x, double y, double z) {
        return new ClientboundAddEntityPacket(id, uuid, x, y, z, 0, 0, type, 0, Vec3.ZERO, 0);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
