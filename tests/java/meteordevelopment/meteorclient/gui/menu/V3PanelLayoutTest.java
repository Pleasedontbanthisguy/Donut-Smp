/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.menu;

import java.util.Arrays;

public final class V3PanelLayoutTest {
    public static void main(String[] args) {
        check(new double[] {100, 20}, V3PanelLayout.contentLimits(new double[] {10, 10}, new double[] {100, 20}, 200, 4));
        check(new double[] {76, 20}, V3PanelLayout.contentLimits(new double[] {10, 10}, new double[] {200, 20}, 120, 4));
        check(new double[] {48, 48}, V3PanelLayout.contentLimits(new double[] {10, 10}, new double[] {100, 100}, 120, 4));
        check(new double[0], V3PanelLayout.contentLimits(new double[0], new double[0], 0, 4));
        if (V3PanelLayout.contentLimits(new double[] {10, 10}, new double[] {50, 50}, 21, 0) != null) throw new AssertionError("Unreachable frame space must use the fallback");
        try {
            V3PanelLayout.contentLimits(new double[] {10}, new double[] {Double.NaN}, 100, 0);
            throw new AssertionError("Nonfinite content must be rejected");
        } catch (IllegalArgumentException expected) {
        }
    }

    private static void check(double[] expected, double[] actual) {
        if (!Arrays.equals(expected, actual)) throw new AssertionError("Expected " + Arrays.toString(expected) + " but got " + Arrays.toString(actual));
    }
}
