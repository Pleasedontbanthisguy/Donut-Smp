/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;

/** Short-lived observations; a report does not prove a block or player is still present. */
final class ServerBreakReports {
    static void record(ServerSignalBuffer buffer, ClientboundBlockDestructionPacket packet, String trackedActor,
                       boolean loaded, long now, long lifetime) {
        int stage = packet.getProgress();
        // Clear packets remove progress by actor ID; their position is not used by vanilla.
        if (stage < 0 || stage > 9) return;
        String state = "stage " + stage + "/9";
        String actor = trackedActor == null ? "actor ID " + packet.getId() : "tracked actor " + trackedActor;
        String label = "Recent break report: " + state + " | " + actor + (loaded ? "" : " | chunk unloaded");
        BlockPos pos = packet.getPos();
        buffer.expire(now, lifetime);
        buffer.add(label, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, now);
    }

    private ServerBreakReports() {}
}
