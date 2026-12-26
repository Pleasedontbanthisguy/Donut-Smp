/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

import java.util.List;

/** Keeps a primary target while it remains eligible and the configured hold has not expired. */
final class KillAuraTargetRetention<T> {
    private T target;
    private int heldTicks;

    T target() {
        return target;
    }

    int heldTicks() {
        return heldTicks;
    }

    void clear() {
        target = null;
        heldTicks = 0;
    }

    /**
     * Candidates are already filtered and ranked by the caller. A retained target replaces the
     * lowest-ranked candidate when necessary; it never expands the configured target limit.
     */
    void apply(List<T> candidates, boolean targetStillEligible, int holdTicks, int limit) {
        if (limit < 1) {
            candidates.clear();
            clear();
            return;
        }
        boolean withinHold = holdTicks == 0 || heldTicks < Math.max(1, holdTicks);
        if (target != null && targetStillEligible && withinHold) {
            for (int i = candidates.size() - 1; i >= 0; i--) {
                if (candidates.get(i) == target) candidates.remove(i);
            }
            candidates.addFirst(target);
            if (candidates.size() > limit) candidates.subList(limit, candidates.size()).clear();
            if (heldTicks < Integer.MAX_VALUE) heldTicks++;
            return;
        }
        target = candidates.isEmpty() ? null : candidates.getFirst();
        heldTicks = target == null ? 0 : 1;
        if (candidates.size() > limit) candidates.subList(limit, candidates.size()).clear();
    }
}
