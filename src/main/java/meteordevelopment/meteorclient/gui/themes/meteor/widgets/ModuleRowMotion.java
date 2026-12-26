/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.themes.meteor.widgets;

/** Presentation state only; rendering never delays a click or module state change. */
final class ModuleRowMotion {
    private double hover;
    private double active;
    private double press;

    ModuleRowMotion(boolean active) {
        this.active = active ? 1 : 0;
    }

    void update(double seconds, boolean animate, boolean hovered, boolean enabled, boolean pressed) {
        if (!animate) {
            hover = hovered ? 1 : 0;
            active = enabled ? 1 : 0;
            press = pressed ? 1 : 0;
        } else if (Double.isFinite(seconds) && seconds > 0) {
            hover = advance(hover, hovered, seconds / (hovered ? 0.14 : 0.19));
            active = advance(active, enabled, seconds / 0.22);
            press = advance(press, pressed, seconds / (pressed ? 0.055 : 0.13));
        }
    }

    double hover() {
        return ease(hover);
    }

    double active() {
        return ease(active);
    }

    double press() {
        return ease(press);
    }

    private static double advance(double progress, boolean forward, double step) {
        return Math.clamp(progress + (forward ? step : -step), 0, 1);
    }

    private static double ease(double progress) {
        return progress * progress * (3 - 2 * progress);
    }
}
