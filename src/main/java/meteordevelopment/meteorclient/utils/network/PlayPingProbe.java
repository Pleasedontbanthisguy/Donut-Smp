/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client/).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.utils.network;

import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/** One probe stream per play listener. Polls come from the HUD, and replies arrive on the network thread. */
public final class PlayPingProbe {
    private static final long INTERVAL = Duration.ofSeconds(3).toNanos();
    private static final long TIMEOUT = Duration.ofSeconds(5).toNanos();
    private static final long MAX_AGE = Duration.ofSeconds(8).toNanos();
    // Reserve a disjoint range for each listener, far outside vanilla's millisecond timestamps.
    private static final AtomicLong NEXT_NAMESPACE = new AtomicLong(Long.MIN_VALUE);

    public static final long NO_REQUEST = 0;

    private final long namespace = NEXT_NAMESPACE.getAndAdd(1L << 32);
    private long token = namespace;
    private long sentAt, receivedAt;
    private boolean pending;
    private @Nullable Sample last;

    public synchronized long poll(long now) {
        if (pending && now - sentAt < TIMEOUT) return NO_REQUEST;
        if (token != namespace && now - sentAt < INTERVAL) return NO_REQUEST;

        pending = true;
        sentAt = now;
        return ++token;
    }

    /** Consume our late or duplicate replies as well, so the vanilla chart never treats a token as a timestamp. */
    public synchronized boolean receive(long reply, long now) {
        if (reply <= namespace || reply > token) return false;
        if (pending && reply == token) {
            pending = false;
            long elapsed = now - sentAt;
            if (elapsed >= 0 && elapsed < TIMEOUT) {
                last = new Sample(reply, (int) TimeUnit.NANOSECONDS.toMillis(elapsed));
                receivedAt = now;
            }
        }
        return true;
    }

    public synchronized @Nullable Sample latest(long now) {
        return now - receivedAt < MAX_AGE ? last : null;
    }

    public record Sample(long id, int millis) {}
}
