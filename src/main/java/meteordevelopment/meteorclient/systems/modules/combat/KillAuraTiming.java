/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

/** Converts estimated server ticks to client-tick cooldowns. */
final class KillAuraTiming {
    private KillAuraTiming() {}

    static float tickScale(boolean sync, float rate) {
        if (!sync || !Float.isFinite(rate) || rate <= 0) return 1;
        return 20 / Math.clamp(rate, 1, 20);
    }

    static float chargeOffset(boolean sync, float rate, float attackPeriod) {
        if (!Float.isFinite(attackPeriod) || attackPeriod <= 0) return 0.5f;
        return 0.5f - attackPeriod * (tickScale(sync, rate) - 1);
    }

    static boolean waitingForTimeUpdate(boolean enabled, float elapsedSeconds, double timeoutSeconds) {
        return enabled && Float.isFinite(elapsedSeconds) && Double.isFinite(timeoutSeconds)
            && elapsedSeconds >= timeoutSeconds;
    }
}
