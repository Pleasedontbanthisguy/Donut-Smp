/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.themes.meteor.widgets;

public final class ModuleRowMotionTest {
    public static void main(String[] args) {
        elapsedTimeControlsTransitions();
        reversalsAndBadFramesKeepContinuity();
        firstFrameAndReducedMotionUseRealState();
    }

    private static void elapsedTimeControlsTransitions() {
        ModuleRowMotion few = new ModuleRowMotion(false);
        ModuleRowMotion many = new ModuleRowMotion(false);
        for (int i = 0; i < 3; i++) few.update(0.02, true, true, true, true);
        for (int i = 0; i < 12; i++) many.update(0.005, true, true, true, true);
        near(few.active(), many.active(), "Activation advances by elapsed time");
        near(few.hover(), many.hover(), "Hover advances by elapsed time");
        near(few.press(), many.press(), "Press advances by elapsed time");
        check(few.press() == 1 && few.hover() < 1 && few.active() < 1, "Press is the most responsive track");
        few.update(0.4, true, true, true, false);
        check(few.hover() == 1 && few.active() == 1 && few.press() == 0, "A long frame settles without overshooting");
    }

    private static void reversalsAndBadFramesKeepContinuity() {
        ModuleRowMotion motion = new ModuleRowMotion(false);
        motion.update(0.09, true, true, true, false);
        double before = motion.active();
        double hovered = motion.hover();
        motion.update(Double.NaN, true, false, false, true);
        motion.update(-0.5, true, false, false, true);
        check(motion.active() == before && motion.hover() == hovered && motion.press() == 0,
            "Bad frame times cannot move the transition");
        motion.update(0.005, true, false, false, false);
        check(motion.active() < before && motion.active() > before - 0.08, "Rapid toggles reverse without jumping to zero");
        check(motion.hover() < hovered && motion.hover() > hovered - 0.08, "Hover reversal stays continuous");
    }

    private static void firstFrameAndReducedMotionUseRealState() {
        ModuleRowMotion motion = new ModuleRowMotion(true);
        check(motion.active() == 1 && motion.hover() == 0 && motion.press() == 0,
            "A newly opened row starts at the actual module state");
        motion.update(0, false, true, false, true);
        check(motion.active() == 0 && motion.hover() == 1 && motion.press() == 1,
            "Disabled animation snaps all tracks even without an elapsed frame");
    }

    private static void near(double expected, double actual, String message) {
        check(Math.abs(expected - actual) < 1e-9, message);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
