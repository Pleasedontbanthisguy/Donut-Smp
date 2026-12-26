/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.movement;

public final class ScaffoldSupplyAlertTest {
    public static void main(String[] args) {
        var alert = new ScaffoldSupplyAlert();
        check(!alert.update(true, false, false), "no warning while no placement is needed");
        check(alert.update(true, true, false), "warn when a needed placement has no usable supply");
        check(!alert.update(true, true, false), "do not repeat the same warning every tick");
        check(!alert.update(true, false, false), "waiting on solid ground does not rearm the warning");
        check(!alert.update(true, true, false), "returning to a gap does not repeat an unresolved warning");
        check(!alert.update(true, false, true), "restocking rearms without warning");
        check(alert.update(true, true, false), "a later shortage warns again");
        check(!alert.update(false, true, false), "disabled alerts are silent");
        check(alert.update(true, true, false), "enabling alerts starts a fresh warning");
        alert.clear();
        check(alert.update(true, true, false), "module or world reset clears the latch");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
