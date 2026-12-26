/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Groups a bounded finder sample into one marker per observed block position. */
final class ReceivedItemMarkers {
    record Marker(BlockPos pos, ReceivedItemFinder.Source source, String itemName, int count, int stacks) {
        Marker {
            pos = pos.immutable();
        }
    }

    private static final class Group {
        final ReceivedItemFinder.Entry first;
        int stacks = 1;

        Group(ReceivedItemFinder.Entry first) { this.first = first; }
    }

    static List<Marker> build(ReceivedItemFinder.Snapshot snapshot) {
        Map<BlockPos, Group> groups = new LinkedHashMap<>();
        // Finder entries are already sorted by distance, so insertion order keeps the nearest first.
        for (ReceivedItemFinder.Entry entry : snapshot.entries()) {
            Group group = groups.get(entry.pos());
            if (group == null) groups.put(entry.pos(), new Group(entry));
            else group.stacks++;
        }
        List<Marker> markers = new ArrayList<>(groups.size());
        for (Group group : groups.values()) {
            var first = group.first;
            markers.add(new Marker(first.pos(), first.source(), first.itemName(), first.count(), group.stacks));
        }
        return List.copyOf(markers);
    }

    static String label(Marker marker, ReceivedItemFinder.Snapshot snapshot, long now) {
        String first = marker.itemName() + (marker.count() > 1 ? " ×" + marker.count() : "");
        int additional = marker.stacks() - 1;
        String extra = additional > 0 ? " +" + additional + (additional == 1 ? " other stack here" : " other stacks here") : "";
        return prefix(snapshot, now) + marker.source().label + ": " + first + extra;
    }

    static String compactLabel(Marker marker, ReceivedItemFinder.Snapshot snapshot, long now) {
        return prefix(snapshot, now) + marker.source().label + ": " + marker.itemName();
    }

    private static String prefix(ReceivedItemFinder.Snapshot snapshot, long now) {
        long age = Math.max(0, now - snapshot.observedAt()) / 1_000_000_000L;
        String partial = snapshot.partial() || snapshot.omittedMatches() > 0 ? "Partial · " : "";
        return partial + "Observed " + age + "s ago: ";
    }

    private ReceivedItemMarkers() {}
}
