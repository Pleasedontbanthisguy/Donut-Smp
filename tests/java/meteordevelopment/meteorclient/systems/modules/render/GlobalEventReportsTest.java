/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.LevelEvent;

public final class GlobalEventReportsTest {
    public static void main(String[] args) {
        var reports = new GlobalEventReports();
        reports.add(LevelEvent.SOUND_WITHER_BOSS_SPAWN, new BlockPos(32, 70, 0), 0.5, 0.5, 10);
        var east = reports.newestFirst().iterator().next();
        check(east.hasDirection() && east.dx() == 1 && east.dz() == 0, "only the direction is retained");
        check(GlobalEventReports.describe(east, 0, 1_000_000_010L).contains("~Left 90° · 1s · origin ?"),
            "direction follows camera yaw and does not claim a distance");
        check(GlobalEventReports.describe(east, -90, 10).contains("~Ahead"), "camera rotation changes the relative direction");
        reports.add(LevelEvent.SOUND_DRAGON_DEATH, new BlockPos(0, 70, 0), 0.1, 0.1, 20);
        var samePosition = reports.newestFirst().iterator().next();
        check(!samePosition.hasDirection(), "listener-relative reports do not become invented directions");
        check(GlobalEventReports.describe(samePosition, 0, 20).contains("No direction"), "unknown direction is visible");
        check(GlobalEventReports.name(LevelEvent.SOUND_END_PORTAL_SPAWN).equals("End portal opened"), "portal event has a useful name");
        check(GlobalEventReports.name(9999).equals("Global event 9999"), "unknown packet IDs remain identifiable");
        reports.add(1, null, 0, 0, 30);
        reports.add(1, BlockPos.ZERO, Double.NaN, 0, 30);
        check(reports.size() == 2, "invalid inputs are ignored");
        reports.expire(59, 40);
        check(reports.size() == 1 && reports.newestFirst().iterator().next().equals(samePosition),
            "reports expire independently at the configured boundary");
        reports.clear();
        for (int i = 0; i < 10; i++) reports.add(i, new BlockPos(4, 0, 0), 0, 0, i);
        check(reports.size() == 8, "a packet burst is bounded");
        check(reports.newestFirst().iterator().next().name().equals("Global event 9"), "newest reports are displayed first");
        reports.expire(20, 10);
        check(reports.isEmpty(), "old reports expire");
        reports.add(1, BlockPos.ZERO, 0, 0, 21);
        reports.clear();
        check(reports.isEmpty(), "world changes and disabling can clear the reports");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
