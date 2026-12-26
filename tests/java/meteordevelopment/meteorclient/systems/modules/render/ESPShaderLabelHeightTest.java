/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

public final class ESPShaderLabelHeightTest {
    public static void main(String[] args) {
        check(" · 12 above", ESP.shaderLabelHeightSuffix(76.1, 64), "above camera");
        check(" · 12 below", ESP.shaderLabelHeightSuffix(51.9, 64), "below camera");
        check(" · 1 above", ESP.shaderLabelHeightSuffix(64.5, 64), "round up above");
        check(" · 1 below", ESP.shaderLabelHeightSuffix(63.5, 64), "round up below");
        check("", ESP.shaderLabelHeightSuffix(64.4, 64), "same height");
        check("", ESP.shaderLabelHeightSuffix(63.6, 64), "same height below");
        check("", ESP.shaderLabelHeightSuffix(Double.NaN, 64), "unknown entity height");
        check("", ESP.shaderLabelHeightSuffix(64, Double.POSITIVE_INFINITY), "unknown camera height");
    }

    private static void check(String expected, String actual, String scenario) {
        if (!expected.equals(actual)) throw new AssertionError(scenario + ": expected " + expected + ", got " + actual);
    }
}
