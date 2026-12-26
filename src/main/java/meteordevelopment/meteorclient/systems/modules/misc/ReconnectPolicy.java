/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.misc;

import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.concurrent.TimeUnit;

public final class ReconnectPolicy {
    private static final long STABLE_SESSION = TimeUnit.SECONDS.toNanos(30);
    private static final double MAX_BACKOFF_SECONDS = 60;
    private int attempts;
    private boolean joined;
    private long joinedAt;

    public void reset() {
        attempts = 0;
        joined = false;
    }

    public void onJoin(long now) {
        if (joined) return;
        joined = true;
        joinedAt = now;
    }

    public void onDisconnect(long now) {
        if (joined && now - joinedAt >= STABLE_SESSION) attempts = 0;
        joined = false;
    }

    public void onAutomaticAttempt() {
        if (attempts < Integer.MAX_VALUE) attempts++;
    }

    public boolean canRetry(int limit) {
        return limit == 0 || attempts < limit;
    }

    public long delayNanos(double seconds) {
        double base = Double.isFinite(seconds) && seconds >= 0 ? seconds : 3.5;
        if (attempts == 0) return (long) (base * TimeUnit.SECONDS.toNanos(1));

        // Even an immediate first retry backs off if the server stays unavailable.
        double backedOff = Math.scalb(Math.max(1, base), Math.min(attempts, 6));
        return (long) (Math.min(Math.max(base, MAX_BACKOFF_SECONDS), backedOff) * TimeUnit.SECONDS.toNanos(1));
    }

    public static boolean isRetryable(DisconnectionDetails details, boolean connectionFailed) {
        if (details.report().isPresent() || details.bugReportLink().isPresent()) return false;
        if (!(details.reason().getContents() instanceof TranslatableContents reason)
            || !details.reason().getSiblings().isEmpty()) return false;

        return switch (reason.getKey()) {
            case "disconnect.timeout", "disconnect.endOfStream", "multiplayer.disconnect.server_shutdown" -> true;
            // The vanilla connection screen wraps socket setup failures in this component.
            case "disconnect.genericReason" -> connectionFailed;
            default -> false;
        };
    }
}
