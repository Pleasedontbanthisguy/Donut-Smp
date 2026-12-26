/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.misc;

import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Counts observed packet classes without retaining packets or their contents. */
final class TroubleshootingPackets {
    static final int TYPE_LIMIT = 128;
    static final int TIMELINE_LIMIT = 96;
    private static final Set<Class<?>> TIMELINE_TYPES = Set.of(
        ClientboundContainerSetContentPacket.class, ClientboundEntityPositionSyncPacket.class,
        ClientboundPlayerPositionPacket.class, ClientboundSetEntityMotionPacket.class,
        ClientboundTeleportEntityPacket.class, ServerboundAttackPacket.class, ServerboundInteractPacket.class,
        ServerboundPlayerActionPacket.class
    );

    enum Direction { Incoming, OutgoingAttempt, OutgoingDispatch }

    record Count(String type, long count) {}
    record Summary(List<Count> types, long other) {}
    record Event(long timeMillis, Direction direction, String type) {}
    record Timeline(List<Event> events, long omitted) {}

    private static final class Counter {
        long value = 1;
    }

    private static final class Bucket {
        final Map<Class<?>, Counter> counts = new HashMap<>();
        long other;
    }

    private final EnumMap<Direction, Bucket> buckets = new EnumMap<>(Direction.class);
    private final ArrayDeque<Event> timeline = new ArrayDeque<>();
    private long omittedEvents;

    TroubleshootingPackets() {
        for (Direction direction : Direction.values()) buckets.put(direction, new Bucket());
    }

    synchronized void record(Direction direction, Class<?> type) {
        if (direction == null || type == null) return;
        Bucket bucket = buckets.get(direction);
        Counter count = bucket.counts.get(type);
        if (count != null) count.value = increment(count.value);
        else if (bucket.counts.size() < TYPE_LIMIT) bucket.counts.put(type, new Counter());
        else bucket.other = increment(bucket.other);
        if (TIMELINE_TYPES.contains(type)) {
            if (timeline.size() == TIMELINE_LIMIT) {
                timeline.removeFirst();
                omittedEvents = increment(omittedEvents);
            }
            timeline.addLast(new Event(System.currentTimeMillis(), direction, type.getSimpleName()));
        }
    }

    synchronized Summary snapshot(Direction direction) {
        Bucket bucket = buckets.get(direction);
        if (bucket == null) return new Summary(List.of(), 0);
        List<Count> counts = new ArrayList<>(bucket.counts.size());
        bucket.counts.forEach((type, count) -> counts.add(new Count(type.getName(), count.value)));
        counts.sort(Comparator.comparingLong(Count::count).reversed().thenComparing(Count::type));
        return new Summary(List.copyOf(counts), bucket.other);
    }

    synchronized void clear() {
        for (Bucket bucket : buckets.values()) {
            bucket.counts.clear();
            bucket.other = 0;
        }
        timeline.clear();
        omittedEvents = 0;
    }

    synchronized Timeline timeline() {
        return new Timeline(List.copyOf(timeline), omittedEvents);
    }

    private static long increment(long count) {
        return count == Long.MAX_VALUE ? count : count + 1;
    }
}
