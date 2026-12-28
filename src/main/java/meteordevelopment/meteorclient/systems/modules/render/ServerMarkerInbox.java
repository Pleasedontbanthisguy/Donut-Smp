/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import meteordevelopment.markers.ServerMarkerPayload;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.TimeUnit;

/** Retains only the latest server marker, scoped to the world that received it. */
final class ServerMarkerInbox {
    private @Nullable Object world;
    private ServerMarkerPayload.@Nullable Marker marker;
    private long receivedAt;

    void receive(Object world, Identifier dimension, ServerMarkerPayload payload, long now) {
        var incoming = payload.marker().orElse(null);
        if (incoming == null) {
            clear();
        } else if (incoming.dimension().equals(dimension)) {
            this.world = world;
            marker = incoming;
            receivedAt = now;
        }
    }

    ServerMarkerPayload.@Nullable Marker current(@Nullable Object world, long now) {
        var value = marker;
        if (value == null) return null;
        if (this.world != world || now - receivedAt >= TimeUnit.SECONDS.toNanos(value.lifetimeSeconds())) {
            clear();
            return null;
        }
        return value;
    }

    void clear() {
        world = null;
        marker = null;
    }
}
