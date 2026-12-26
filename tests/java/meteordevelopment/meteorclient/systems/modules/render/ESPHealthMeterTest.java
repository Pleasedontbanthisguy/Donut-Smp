/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

public final class ESPHealthMeterTest {
    public static void main(String[] args) {
        double[] meter = new double[5];
        check(ESPOverlay.healthMeter(20, 10, 40, 90, 100, 100, .5, meter), "visible half-health box");
        check(meter[0] == 14 && meter[1] == 10 && meter[2] == 90 && meter[3] == 50 && meter[4] == 90,
            "track is left of the box and filled from the bottom");
        check(ESPOverlay.healthMeter(-5, 10, 25, 90, 100, 100, .25, meter) && meter[0] == 27,
            "use the other side when the left edge is offscreen");
        check(ESPOverlay.healthMeter(20, -50, 40, 150, 100, 100, .5, meter)
            && meter[1] == 0 && meter[2] == 100 && meter[3] == 50,
            "clipping keeps the fraction of the full projected box");
        check(ESPOverlay.healthMeter(20, 10, 40, 90, 100, 100, 0, meter) && meter[3] == meter[4],
            "zero health keeps an empty track");
        check(ESPOverlay.healthMeter(20, 10, 40, 90, 100, 100, 2, meter) && meter[3] == meter[1],
            "overfull values are clamped");
        check(!ESPOverlay.healthMeter(20, 10, 40, 90, 100, 100, Double.NaN, meter), "unknown health is omitted");
        check(!ESPOverlay.healthMeter(20, 10, 40, 15, 100, 100, .5, meter), "tiny projections are omitted");
        check(!ESPOverlay.healthMeter(-5, 10, 99, 90, 100, 100, .5, meter), "no room outside either edge");
        check(!ESPOverlay.healthMeter(20, -Double.MAX_VALUE, 40, Double.MAX_VALUE, 100, 100, 0, meter),
            "overflowing projections are omitted");
        check(!ESPOverlay.healthMeter(20, 110, 40, 120, 100, 100, .5, meter), "offscreen projections are omitted");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
