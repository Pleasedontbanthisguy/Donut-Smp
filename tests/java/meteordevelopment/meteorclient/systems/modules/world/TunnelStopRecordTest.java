/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

public final class TunnelStopRecordTest {
    public static void main(String[] args) {
        var record = new TunnelStopRecord();
        Object world = new Object();
        check(record.message(world) == null, "no stop exists before the first automatic stop");
        record.record(world, "Stopped: chunk did not load after %s seconds.", 30);
        check("Stopped: chunk did not load after 30 seconds.".equals(record.message(world)), "parameters are retained");
        check(record.message(new Object()) == null && record.message(null) == null,
            "a stop from another world cannot be shown after a disconnect");
        record.record(world, "Stopped: the server moved your player.");
        check("Stopped: the server moved your player.".equals(record.message(world)), "new stops replace older ones");
        record.clear();
        check(record.message(world) == null, "clearing discards the previous stop");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
