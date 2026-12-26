/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.movement;

/** Warn once for a missing supply until a usable block becomes available again. */
final class ScaffoldSupplyAlert {
    private boolean warned;

    boolean update(boolean enabled, boolean placementNeeded, boolean available) {
        if (!enabled || available) {
            warned = false;
            return false;
        }
        if (!placementNeeded || warned) return false;
        warned = true;
        return true;
    }

    void clear() {
        warned = false;
    }
}
