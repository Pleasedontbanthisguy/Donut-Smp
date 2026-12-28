/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import meteordevelopment.markers.ServerMarkerPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;

public final class ServerMarkerInboxTest {
    public static void main(String[] args) {
        var overworld = Identifier.withDefaultNamespace("overworld");
        var nether = Identifier.withDefaultNamespace("the_nether");
        var world = new Object();
        var nextWorld = new Object();
        var inbox = new ServerMarkerInbox();
        var marker = new ServerMarkerPayload.Marker(overworld, new BlockPos(-32, -48, 255), "Trail entrance", 30);
        var show = roundTrip(ServerMarkerPayload.show(marker));
        var clear = roundTrip(ServerMarkerPayload.clear());
        check(show.marker().orElseThrow().equals(marker), "preserves the authorized marker across encoding, including negative coordinates");
        check(clear.marker().isEmpty(), "preserves the clear message");

        check(inbox.current(world, 0) == null, "never creates markers from blanks");
        inbox.receive(world, overworld, show, 0);
        check(marker.equals(inbox.current(world, 29_999_999_999L)), "the marker is live up to its expiry");
        check(inbox.current(world, 30_000_000_000L) == null, "client expires an old marker even without any more packets");
        inbox.receive(world, nether, show, 0);
        check(inbox.current(world, 0) == null, "rejects an announcement for the wrong dimension");

        inbox.receive(world, overworld, show, 0);
        check(inbox.current(nextWorld, 0) == null && inbox.current(world, 0) == null,
            "marker does not survive switching worlds or reconnecting");
        inbox.receive(world, overworld, show, 0);
        var replacement = new ServerMarkerPayload.Marker(overworld, BlockPos.ZERO, "Spawn", 20);
        inbox.receive(world, overworld, roundTrip(ServerMarkerPayload.show(replacement)), 1);
        check(replacement.equals(inbox.current(world, 1)), "a new marker replaces the old one");
        inbox.receive(world, overworld, clear, 2);
        check(inbox.current(world, 2) == null, "the server may explicitly remove its marker");

        check(!ServerMarkerPayload.validLabel("a".repeat(65)) && !ServerMarkerPayload.validLabel(" ")
            && !ServerMarkerPayload.validLabel("bad\nlabel") && !ServerMarkerPayload.validLabel("fake\u2028line\u202e")
            && !ServerMarkerPayload.validLabel("§cColor"), "rejects oversized, invisible and formatted labels");
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            buf.writeBoolean(true);
            Identifier.STREAM_CODEC.encode(buf, overworld);
            buf.writeBlockPos(BlockPos.ZERO);
            buf.writeUtf("Waypoint");
            buf.writeByte(61);
            try {
                ServerMarkerPayload.CODEC.decode(buf);
                throw new AssertionError("out-of-range lifetime must not be accepted");
            } catch (DecoderException expected) {
                // Invalid application payloads must not create any client state.
            }
        } finally {
            buf.release();
        }
    }

    private static ServerMarkerPayload roundTrip(ServerMarkerPayload payload) {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            ServerMarkerPayload.CODEC.encode(buf, payload);
            var decoded = ServerMarkerPayload.CODEC.decode(buf);
            check(!buf.isReadable(), "uses the whole payload");
            return decoded;
        } finally {
            buf.release();
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
