/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client/).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.utils.network;

import meteordevelopment.meteorclient.mixininterface.IPlayPing;
import net.minecraft.client.multiplayer.ClientPacketListener;

import static meteordevelopment.meteorclient.MeteorClient.mc;

public final class ConnectionLatency {
    public static final Reading UNKNOWN = new Reading(-1, false, 0);

    private ConnectionLatency() {}

    /** Only request a sample when a consumer in the client asks for latency. */
    public static Reading read() {
        ClientPacketListener listener = mc.getConnection();
        if (!mc.isSameThread() || mc.player == null || mc.level == null || mc.isLocalServer()
            || listener == null || !listener.isAcceptingMessages()) return UNKNOWN;

        var sample = ((IPlayPing) listener).meteor$samplePlayPing();
        if (sample != null) return new Reading(sample.millis(), true, sample.id());

        var entry = listener.getPlayerInfo(mc.player.getUUID());
        return entry == null || entry.getLatency() < 0 ? UNKNOWN : new Reading(entry.getLatency(), false, 0);
    }

    public record Reading(int millis, boolean measured, long sampleId) {
        public String format() {
            return millis < 0 ? "--" : millis + " ms";
        }

        public boolean isReported() {
            return millis >= 0 && !measured;
        }
    }
}
