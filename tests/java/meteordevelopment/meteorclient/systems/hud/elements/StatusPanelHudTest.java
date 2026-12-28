/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.hud.elements;

import meteordevelopment.meteorclient.utils.network.ConnectionLatency;

import java.util.List;

public final class StatusPanelHudTest {
    public static void main(String[] args) {
        var snapshot = new StatusPanelValues.Snapshot(144, 19.95, new ConnectionLatency.Reading(42, true, 1), 5.25, -20, 64, 30, "NORTH", 38, 3);
        var values = StatusPanelValues.metrics(snapshot, true, true, true, true, false, false, false, false);
        check(values.equals(List.of(new StatusPanelValues.Metric("FPS", "144"), new StatusPanelValues.Metric("TPS", "20.0"),
            new StatusPanelValues.Metric("PING", "42 ms"), new StatusPanelValues.Metric("SPEED", "5.3 b/s"))), "formats status values");
        var reported = new StatusPanelValues.Snapshot(144, 20, new ConnectionLatency.Reading(1, false, 0),
            5, null, null, null, null, -1, -1);
        check(StatusPanelValues.metrics(reported, false, false, true, false, false, false, false, false)
            .equals(List.of(new StatusPanelValues.Metric("PING (REPORTED)", "1 ms"))), "labels the reported fallback");
        var missing = new StatusPanelValues.Snapshot(-1, Double.NaN, ConnectionLatency.UNKNOWN, -1, null, null, null, null, -1, -1);
        values = StatusPanelValues.metrics(missing, true, true, true, true, true, true, true, true);
        check(values.stream().allMatch(value -> value.value().equals("--")), "unavailable values have placeholders");
        values = StatusPanelValues.metrics(snapshot, false, true, false, true, false, false, false, false);
        check(values.size() == 2 && values.get(0).label().equals("TPS") && values.get(1).label().equals("SPEED"), "visibility settings filter metrics");
        values = StatusPanelValues.metrics(snapshot, false, false, false, false, true, true, true, true);
        check(values.equals(List.of(new StatusPanelValues.Metric("CAMERA X", "-20"), new StatusPanelValues.Metric("CAMERA Y", "64"),
            new StatusPanelValues.Metric("CAMERA Z", "30"), new StatusPanelValues.Metric("FACING", "NORTH"),
            new StatusPanelValues.Metric("ARMOR", "38%"), new StatusPanelValues.Metric("TOTEMS", "3"))), "shows optional camera and inventory information");
        check(StatusPanelValues.metrics(snapshot, false, false, false, false, false, false, false, false).isEmpty(), "all metrics can be hidden");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
