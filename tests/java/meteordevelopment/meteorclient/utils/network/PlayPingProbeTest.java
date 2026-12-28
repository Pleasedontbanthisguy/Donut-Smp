/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.utils.network;

import java.util.concurrent.TimeUnit;

public final class PlayPingProbeTest {
    public static void main(String[] args) {
        PlayPingProbe probe = new PlayPingProbe();
        long start = ms(-1000); // A monotonic clock need not start at zero.
        check(probe.latest(start) == null, "no RTT before a reply");
        long first = probe.poll(start);
        check(first != PlayPingProbe.NO_REQUEST && probe.poll(start) == PlayPingProbe.NO_REQUEST,
            "multiple readers share a single pending probe");
        check(!probe.receive(123456, start + ms(20)), "vanilla timestamp is left for the debug chart");
        check(probe.latest(start + ms(20)) == null, "unrelated replies cannot set RTT");
        check(probe.receive(first, start + ms(63)), "own reply is consumed");
        check(probe.latest(start + ms(63)).millis() == 63, "measures elapsed time instead of interpreting the token");
        check(probe.receive(first, start + ms(90)) && probe.latest(start + ms(90)).millis() == 63,
            "duplicates don't replace the original reading");
        check(probe.poll(start + ms(2999)) == PlayPingProbe.NO_REQUEST, "successful probes are rate limited");

        long second = probe.poll(start + ms(3000));
        check(second != PlayPingProbe.NO_REQUEST && second != first, "the next probe gets a new token");
        check(probe.poll(start + ms(7999)) == PlayPingProbe.NO_REQUEST, "pending probes wait until timeout");
        check(probe.receive(second, start + ms(8000)) && probe.latest(start + ms(8000)).millis() == 63,
            "a reply at the timeout cannot replace a recent measurement");
        check(probe.latest(start + ms(8063)) == null, "stale readings expire");
        long third = probe.poll(start + ms(8100));
        check(third != PlayPingProbe.NO_REQUEST && probe.receive(third, start + ms(8212)), "probing recovers after a timeout");
        check(probe.latest(start + ms(8212)).millis() == 112, "updates to the new RTT");

        PlayPingProbe replacement = new PlayPingProbe();
        long lost = replacement.poll(start + ms(8300));
        check(!replacement.receive(third, start + ms(8310)) && replacement.latest(start + ms(8310)) == null,
            "a new listener inherits neither pending requests nor readings");
        long retry = replacement.poll(start + ms(13300));
        check(retry != PlayPingProbe.NO_REQUEST && retry != lost, "a missing reply does not stop later probes");
    }

    private static long ms(long millis) {
        return TimeUnit.MILLISECONDS.toNanos(millis);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
