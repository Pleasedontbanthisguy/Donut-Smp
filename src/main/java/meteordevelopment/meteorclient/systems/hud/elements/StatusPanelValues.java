/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.hud.elements;

import meteordevelopment.meteorclient.utils.network.ConnectionLatency;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class StatusPanelValues {
    private StatusPanelValues() {}

    record Snapshot(int fps, double tps, ConnectionLatency.Reading ping, double speed, Integer x, Integer y, Integer z,
                    String facing, int armor, int totems) {}
    record Metric(String label, String value) {}

    static List<Metric> metrics(Snapshot snapshot, boolean fps, boolean tps, boolean ping, boolean speed,
                                boolean coordinates, boolean facing, boolean armor, boolean totems) {
        List<Metric> values = new ArrayList<>(10);
        if (fps) values.add(new Metric("FPS", snapshot.fps() < 0 ? "--" : Integer.toString(snapshot.fps())));
        if (tps) values.add(new Metric("TPS", decimal(snapshot.tps(), "")));
        if (ping) values.add(new Metric(snapshot.ping().isReported() ? "PING (REPORTED)" : "PING", snapshot.ping().format()));
        if (speed) values.add(new Metric("SPEED", decimal(snapshot.speed(), " b/s")));
        if (coordinates) {
            values.add(new Metric("CAMERA X", coordinate(snapshot.x())));
            values.add(new Metric("CAMERA Y", coordinate(snapshot.y())));
            values.add(new Metric("CAMERA Z", coordinate(snapshot.z())));
        }
        if (facing) values.add(new Metric("FACING", snapshot.facing() == null ? "--" : snapshot.facing()));
        if (armor) values.add(new Metric("ARMOR", snapshot.armor() < 0 ? "--" : snapshot.armor() + "%"));
        if (totems) values.add(new Metric("TOTEMS", snapshot.totems() < 0 ? "--" : Integer.toString(snapshot.totems())));
        return values;
    }

    private static String coordinate(Integer coordinate) { return coordinate == null ? "--" : coordinate.toString(); }

    private static String decimal(double value, String suffix) {
        return !Double.isFinite(value) || value < 0 ? "--" : String.format(Locale.ROOT, "%.1f%s", value, suffix);
    }
}
