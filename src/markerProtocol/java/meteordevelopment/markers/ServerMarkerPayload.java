/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.markers;

import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Objects;
import java.util.Optional;

/** One server-owned waypoint for the addressed player. An empty payload clears it. */
public record ServerMarkerPayload(Optional<Marker> marker) implements CustomPacketPayload {
    public static final int MAX_LABEL_LENGTH = 64;
    public static final int MAX_LIFETIME_SECONDS = 60;
    public static final Type<ServerMarkerPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("meteor_markers", "marker_v1"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ServerMarkerPayload> CODEC =
        CustomPacketPayload.codec(ServerMarkerPayload::write, ServerMarkerPayload::read);

    public ServerMarkerPayload {
        Objects.requireNonNull(marker);
    }

    public record Marker(Identifier dimension, BlockPos pos, String label, int lifetimeSeconds) {
        public Marker {
            Objects.requireNonNull(dimension);
            pos = Objects.requireNonNull(pos).immutable();
            if (!validLabel(label)) throw new IllegalArgumentException("Use a visible label up to 64 characters, without formatting codes.");
            if (lifetimeSeconds < 1 || lifetimeSeconds > MAX_LIFETIME_SECONDS) throw new IllegalArgumentException("Invalid marker lifetime.");
        }
    }

    public static boolean validLabel(String label) {
        return label != null && !label.isBlank() && label.length() <= MAX_LABEL_LENGTH
            && label.codePoints().noneMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT || c == '§');
    }

    public static ServerMarkerPayload show(Marker marker) {
        return new ServerMarkerPayload(Optional.of(marker));
    }

    public static ServerMarkerPayload clear() {
        return new ServerMarkerPayload(Optional.empty());
    }

    private static ServerMarkerPayload read(RegistryFriendlyByteBuf buf) {
        if (!buf.readBoolean()) return clear();
        Identifier dimension = Identifier.STREAM_CODEC.decode(buf);
        BlockPos pos = buf.readBlockPos();
        String label = buf.readUtf(MAX_LABEL_LENGTH);
        int lifetime = buf.readUnsignedByte();
        if (!validLabel(label) || lifetime < 1 || lifetime > MAX_LIFETIME_SECONDS) throw new DecoderException("Invalid server marker.");
        return show(new Marker(dimension, pos, label, lifetime));
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeBoolean(marker.isPresent());
        marker.ifPresent(value -> {
            Identifier.STREAM_CODEC.encode(buf, value.dimension());
            buf.writeBlockPos(value.pos());
            buf.writeUtf(value.label(), MAX_LABEL_LENGTH);
            buf.writeByte(value.lifetimeSeconds());
        });
    }

    @Override
    public Type<ServerMarkerPayload> type() {
        return TYPE;
    }
}
