/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.utils.world;

/** Rolling estimate from elapsed server game ticks and monotonic arrival times. */
final class ServerTickSamples {
    private static final int WINDOW = 20;
    private static final long JOIN_GRACE_NANOS = 4_000_000_000L;
    private final long[] ticks = new long[WINDOW];
    private final long[] elapsed = new long[WINDOW];
    private int next;
    private int count;
    private double tickTotal;
    private double elapsedTotal;
    private long joinedAt, lastArrival, sampledAt, sampledTick;
    private boolean started, hasBaseline;

    void start(long now) {
        started = true;
        joinedAt = lastArrival = now;
        hasBaseline = false;
        clearWindow();
    }

    void stop() {
        started = false;
        hasBaseline = false;
        clearWindow();
    }

    void receive(long gameTick, long now) {
        if (!started || gameTick < 0 || now - lastArrival < 0) return;
        lastArrival = now;

        if (!hasBaseline || gameTick < sampledTick) {
            clearWindow();
            hasBaseline = true;
        } else {
            long duration = now - sampledAt;
            if (gameTick == sampledTick || duration <= 0) return;
            if (count == WINDOW) {
                tickTotal -= ticks[next];
                elapsedTotal -= elapsed[next];
            } else count++;
            ticks[next] = gameTick - sampledTick;
            elapsed[next] = duration;
            tickTotal += ticks[next];
            elapsedTotal += elapsed[next];
            next = (next + 1) % WINDOW;
        }

        sampledAt = now;
        sampledTick = gameTick;
    }

    boolean hasEstimate() {
        return count > 0 && elapsedTotal > 0;
    }

    float rate() {
        // Existing timing consumers treat 20 TPS as the upper bound.
        return hasEstimate() ? (float) Math.min(20, tickTotal * 1_000_000_000 / elapsedTotal) : 20;
    }

    float secondsSinceUpdate(long now) {
        if (!started || now - joinedAt < JOIN_GRACE_NANOS) return 0;
        return Math.max(0, now - lastArrival) / 1_000_000_000f;
    }

    private void clearWindow() {
        next = count = 0;
        tickTotal = elapsedTotal = 0;
    }
}
