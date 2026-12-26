/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.world.entity.Pose;

public final class ESPFocusStatusTest {
    public static void main(String[] args) {
        check(ESPFocusStatus.hazards(300, 300, false, 0, 140).isEmpty(), "Full air and no flags are uneventful");
        check(ESPFocusStatus.hazards(101, 300, false, 0, 140).isEmpty(), "Low air starts at one third");
        check(ESPFocusStatus.hazards(100, 300, true, 70, 140).equals("Air 33% · On fire · Cold 50%"),
            "Simultaneous signals stay visible with low air first");
        check(ESPFocusStatus.hazards(-20, 300, false, 141, 140).equals("Air 0% · Frozen"),
            "Out of range air and freezing values are clamped to useful states");
        check(ESPFocusStatus.hazards(0, 0, false, 140, 0).isEmpty(), "Missing capacities don't imply hazards");
        check(ESPFocusStatus.hazards(300, 300, false, 0, 140).isEmpty(), "Cleared flags don't retain an old warning");

        check(ESPFocusStatus.activity(Pose.STANDING, true, null, false, "Spyglass").equals("Sprinting"),
            "A held item doesn't imply active use");
        check(ESPFocusStatus.activity(Pose.CROUCHING, false, "Oak Boat", true, "Spyglass")
            .equals("Riding Oak Boat · Using Spyglass"), "Mount context and confirmed item use can coexist");
        check(ESPFocusStatus.activity(Pose.SWIMMING, false, null, true, null)
            .equals("Swimming pose · Using an item"), "Avoid guessing the active item while equipment is unavailable");
        check(ESPFocusStatus.activity(Pose.FALL_FLYING, false, null, false, null).equals("Gliding"),
            "The fall-flying pose is labeled as gliding");
        check(ESPFocusStatus.activity(Pose.DIGGING, false, null, false, null).equals("Digging"),
            "Special mob poses remain readable");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
