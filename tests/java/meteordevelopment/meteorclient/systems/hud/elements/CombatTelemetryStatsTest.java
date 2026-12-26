/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.hud.elements;

public final class CombatTelemetryStatsTest {
    public static void main(String[] args) {
        var stats = new CombatTelemetryStats();
        check(stats.range() == -1, "no samples");
        stats.addPing(-1);
        check(stats.count() == 0, "unknown ping ignored");
        stats.addPing(30);
        check(stats.range() == -1, "single sample has no range");
        stats.addPing(70);
        check(stats.range() == 40, "reported sample range");
        for (int i = 0; i < 8; i++) stats.addPing(50);
        check(stats.count() == 8 && stats.range() == 0, "window evicts old samples");
        stats.clear();
        check(stats.count() == 0 && stats.range() == -1, "session reset");
        check(CombatTelemetryStats.durabilityPercent(10, 100) == 90, "durability");
        check(CombatTelemetryStats.durabilityPercent(101, 100) == 0, "damage clamped");
        check(CombatTelemetryStats.durabilityPercent(-4, 100) == 100, "negative damage clamped");
        check(CombatTelemetryStats.durabilityPercent(0, 0) == -1, "unknown max durability");
        check(CombatTelemetryStats.cooldown(Float.NaN) == 0 && CombatTelemetryStats.cooldown(2) == 1, "invalid cooldown clamped");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
