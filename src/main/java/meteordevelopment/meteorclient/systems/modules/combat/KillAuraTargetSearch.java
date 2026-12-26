/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

/** Tracks one useful rejection while the normal target scan is already in progress. */
final class KillAuraTargetSearch<T> {
    static final double DIAGNOSTIC_RANGE = 32;

    enum Reason {
        OutOfRange("Outside attack range", "The entity is outside the configured Range."),
        TypeNotSelected("Entity type not selected", "Select this entity type under Targeting > Entities."),
        Named("Named entity excluded", "Ignore Named excludes this entity."),
        Obstructed("Sight blocked", "The entity is outside Walls Range and the tested sight lines are blocked."),
        Owned("Owned mob excluded", "Ignore Tamed excludes this entity."),
        Passive("Passive mob excluded", "Ignore Passive excludes this entity."),
        Creative("Creative player excluded", "Creative players are excluded from targeting."),
        Friend("Friend excluded", "Friend protection excludes this player."),
        Blocking("Shielding player excluded", "Shield Mode is set to Ignore."),
        NoHit("Protected fake player", "This fake player is marked as not attackable."),
        Age("Mob age excluded", "The mob age filter excludes this entity."),
        Unavailable("Entity unavailable", "The entity is dead or no longer available.");

        final String label;
        final String explanation;

        Reason(String label, String explanation) {
            this.label = label;
            this.explanation = explanation;
        }
    }

    private T candidate;
    private Reason reason;
    private double distanceSquared;
    private boolean aimed;

    void reset() {
        candidate = null;
        reason = null;
        distanceSquared = Double.POSITIVE_INFINITY;
        aimed = false;
    }

    void consider(T candidate, Reason reason, double distanceSquared, boolean aimed) {
        if (candidate == null || reason == null || !Double.isFinite(distanceSquared) || distanceSquared < 0
            || distanceSquared > DIAGNOSTIC_RANGE * DIAGNOSTIC_RANGE) return;
        if (this.candidate != null && (this.aimed && !aimed
            || this.aimed == aimed && this.distanceSquared <= distanceSquared)) return;
        this.candidate = candidate;
        this.reason = reason;
        this.distanceSquared = distanceSquared;
        this.aimed = aimed;
    }

    T candidate() {
        return candidate;
    }

    Reason reason() {
        return reason;
    }
}
