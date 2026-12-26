/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.core.BlockPos;

import java.util.List;

public final class ReceivedItemMarkersTest {
    public static void main(String[] args) {
        var mutable = new BlockPos.MutableBlockPos(1, 2, 3);
        var near = new ReceivedItemFinder.Entry(ReceivedItemFinder.Source.Shelf, mutable, "minecraft:diamond", "Diamond", 4, 1);
        var same = new ReceivedItemFinder.Entry(ReceivedItemFinder.Source.Campfire, mutable, "minecraft:bread", "Bread", 2, 1);
        var far = new ReceivedItemFinder.Entry(ReceivedItemFinder.Source.ShulkerItem, new BlockPos(-9, 4, 5), "minecraft:iron_ingot", "Iron Ingot", 1, 100);
        var sample = new ReceivedItemFinder.Snapshot(List.of(near, same, far), 3, 0, false, 5_000_000_000L);
        mutable.set(99, 99, 99);

        var markers = ReceivedItemMarkers.build(sample);
        check(markers.size() == 2, "stacks at one position share a marker");
        check(markers.getFirst().pos().equals(new BlockPos(1, 2, 3)), "captured positions are immutable");
        check(markers.getFirst().stacks() == 2, "all observed stacks are counted");
        check(markers.getLast().pos().equals(far.pos()), "nearest sample order is preserved");
        check(ReceivedItemMarkers.label(markers.getFirst(), sample, 7_000_000_000L)
            .equals("Observed 2s ago: Shelf: Diamond ×4 +1 other stack here"), "label identifies observation, source and age");

        var partial = new ReceivedItemFinder.Snapshot(List.of(near), 1, 0, true, 5_000_000_000L);
        var omitted = new ReceivedItemFinder.Snapshot(List.of(near), 1, 1, false, 5_000_000_000L);
        check(ReceivedItemMarkers.label(markers.getFirst(), partial, 5_000_000_000L).startsWith("Partial · "), "partial scan is visible");
        check(ReceivedItemMarkers.label(markers.getFirst(), omitted, 5_000_000_000L).startsWith("Partial · "), "result limit is visible");
        check(ReceivedItemMarkers.compactLabel(markers.getFirst(), partial, 7_000_000_000L)
            .equals("Partial · Observed 2s ago: Shelf: Diamond"), "compact label keeps partial state, age, source, and item");
        check(ReceivedItemMarkers.compactLabel(markers.getLast(), sample, 7_000_000_000L).contains("Shulker item: Iron Ingot"),
            "moving item observations are identified separately from block contents");
        check(ReceivedItemMarkers.build(new ReceivedItemFinder.Snapshot(List.of(), 0, 0, false, 0)).isEmpty(), "empty sample has no markers");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
