/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import java.lang.ref.WeakReference;
import java.util.Locale;

/** Keeps the last automatic stop available after module cleanup. */
final class TunnelStopRecord {
    private String message;
    private WeakReference<Object> world = new WeakReference<>(null);

    void record(Object world, String format, Object... args) {
        this.world = new WeakReference<>(world);
        message = String.format(Locale.ROOT, format, args);
    }

    String message(Object currentWorld) {
        return currentWorld != null && world.get() == currentWorld ? message : null;
    }

    void clear() {
        message = null;
        world.clear();
    }
}
