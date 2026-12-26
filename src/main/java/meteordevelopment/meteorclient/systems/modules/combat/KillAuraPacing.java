/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

/** Optional extra delay starts after a sent attack and runs only while the base cooldown is ready. */
final class KillAuraPacing {
    private int remainingTicks;
    private long lastAttackGeneration = Long.MIN_VALUE;

    void reset() {
        remainingTicks = 0;
        lastAttackGeneration = Long.MIN_VALUE;
    }

    void sent(int extraTicks, long generation) {
        remainingTicks = Math.max(0, extraTicks);
        lastAttackGeneration = generation;
    }

    boolean waitTick() {
        if (remainingTicks <= 0) return false;
        remainingTicks--;
        return true;
    }

    boolean canSend(long generation) {
        return generation != lastAttackGeneration;
    }
}
