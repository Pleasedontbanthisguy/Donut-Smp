/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.misc;

import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

public final class ReconnectPolicyTest {
    public static void main(String[] args) {
        consecutiveFailuresSlowDown();
        onlyStableSessionsResetBackoff();
        explicitDisconnectReasonsDoNotRetry();
    }

    private static void consecutiveFailuresSlowDown() {
        var retry = new ReconnectPolicy();
        check(retry.delayNanos(3.5) == TimeUnit.MILLISECONDS.toNanos(3500), "first delay is user configured");
        check(retry.delayNanos(0) == 0, "immediate first retry still works");
        retry.onAutomaticAttempt();
        check(retry.delayNanos(0) > 0, "a zero setting cannot cause a tight retry loop");
        check(retry.delayNanos(3.5) == TimeUnit.SECONDS.toNanos(7), "second retry backs off");
        check(!retry.canRetry(1) && retry.canRetry(2), "limit counts attempts rather than failed screens");
        for (int i = 0; i < 100; i++) retry.onAutomaticAttempt();
        check(retry.canRetry(0), "unlimited mode keeps trying");
        check(retry.delayNanos(3.5) == TimeUnit.MINUTES.toNanos(1), "retry interval is capped");
        check(retry.delayNanos(120) >= TimeUnit.MINUTES.toNanos(2), "backoff never shortens a configured long delay");
    }

    private static void onlyStableSessionsResetBackoff() {
        var retry = new ReconnectPolicy();
        retry.onAutomaticAttempt();
        long start = TimeUnit.SECONDS.toNanos(100);
        retry.onJoin(start);
        retry.onDisconnect(start + TimeUnit.SECONDS.toNanos(29));
        check(!retry.canRetry(1), "brief reconnect keeps the previous attempts");
        retry.onJoin(start);
        retry.onJoin(start + TimeUnit.SECONDS.toNanos(29));
        retry.onDisconnect(start + TimeUnit.SECONDS.toNanos(30));
        check(retry.canRetry(1), "stable session starts a new retry sequence even after a duplicate join event");
        retry.onAutomaticAttempt();
        retry.reset();
        check(retry.canRetry(1), "a manual connection starts fresh");
    }

    private static void explicitDisconnectReasonsDoNotRetry() {
        check(eligible("disconnect.timeout", false), "a timeout can recover on retry");
        check(eligible("disconnect.endOfStream", false), "a dropped stream can recover on retry");
        check(eligible("multiplayer.disconnect.server_shutdown", false), "orderly shutdown can recover after a restart");
        check(eligible("disconnect.genericReason", true), "vanilla socket setup failure is temporary");
        check(!eligible("disconnect.genericReason", false), "generic in-game errors require manual review");
        check(!eligible("multiplayer.disconnect.kicked", true), "operator kicks do not automatically retry");
        check(!eligible("multiplayer.disconnect.banned", true), "bans do not automatically retry");
        check(!eligible("disconnect.loginFailedInfo", true), "login rejection does not automatically retry");
        check(!ReconnectPolicy.isRetryable(new DisconnectionDetails(Component.literal("Timed out")), false),
            "server text cannot opt into retry by resembling the localized message");
        check(!ReconnectPolicy.isRetryable(new DisconnectionDetails(Component.translatable("disconnect.timeout"),
            Optional.of(Path.of("report.txt")), Optional.empty()), false), "protocol reports require manual review");
    }

    private static boolean eligible(String key, boolean connectionFailed) {
        return ReconnectPolicy.isRetryable(new DisconnectionDetails(Component.translatable(key)), connectionFailed);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
