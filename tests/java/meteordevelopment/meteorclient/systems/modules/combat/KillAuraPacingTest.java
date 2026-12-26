/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

public final class KillAuraPacingTest {
    public static void main(String[] args) {
        zeroDelayStillLimitsOneAttackPerTick();
        waitsForExactlyTheSelectedTicks();
        canceledAttacksDoNotRestartTheWait();
        resetClearsAllState();
        negativeInputCannotExtendTheWait();
    }

    private static void zeroDelayStillLimitsOneAttackPerTick() {
        var pacing = new KillAuraPacing();
        check(pacing.canSend(1), "a new activation can attack");
        pacing.sent(0, 1);
        check(!pacing.waitTick(), "zero extra ticks introduce no further delay");
        check(!pacing.canSend(1), "a second attack in the same tick is prevented");
        check(pacing.canSend(2), "the next tick may send an attack when the base cooldown permits it");
    }

    private static void waitsForExactlyTheSelectedTicks() {
        var pacing = new KillAuraPacing();
        pacing.sent(3, 7);
        check(pacing.waitTick(), "first extra tick is delayed");
        check(pacing.waitTick(), "second extra tick is delayed");
        check(pacing.waitTick(), "third extra tick is delayed");
        check(!pacing.waitTick() && !pacing.waitTick(), "subsequent checks do not add another delay");
        check(pacing.canSend(8), "the delay does not prevent a later tick from attacking");
    }

    private static void canceledAttacksDoNotRestartTheWait() {
        var pacing = new KillAuraPacing();
        pacing.sent(1, 4);
        check(pacing.waitTick(), "the sent attack schedules a wait");
        check(!pacing.waitTick(), "the wait finishes even if no later attack is sent");
        check(!pacing.waitTick(), "an unsuccessful attempt does not implicitly reschedule pacing");
        pacing.sent(2, 9);
        check(pacing.waitTick() && pacing.waitTick() && !pacing.waitTick(),
            "the next sent attack schedules a fresh delay");
    }

    private static void resetClearsAllState() {
        var pacing = new KillAuraPacing();
        pacing.sent(8, 10);
        pacing.reset();
        check(pacing.canSend(10), "reset releases the previous tick's attack restriction");
        check(!pacing.waitTick(), "reset removes pending delay");
        pacing.sent(1, 11);
        check(pacing.waitTick() && !pacing.waitTick(), "pacing works again after reactivation");
    }

    private static void negativeInputCannotExtendTheWait() {
        var pacing = new KillAuraPacing();
        pacing.sent(-5, 12);
        check(!pacing.waitTick(), "invalid negative extra ticks are treated as zero");
        check(!pacing.canSend(12) && pacing.canSend(13), "the same-tick guard still applies");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
