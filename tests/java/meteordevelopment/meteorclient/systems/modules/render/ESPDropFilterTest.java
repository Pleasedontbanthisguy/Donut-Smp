/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import java.util.List;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;

public final class ESPDropFilterTest {
    public static void main(String[] args) {
        var config = new ESP.DropConfig(List.of(), "diamond blade", 96, 32, 8, 2, 128, ESP.DropOrigin.Player);
        String[] terms = {"diamond", "blade"};
        String id = "minecraft:diamond_sword";
        check(ESP.dropMatchesCurrent(id, id, "Blue Blade", 2, 96 * 96, -8, config, terms),
            "a matching stack remains visible at the range and height boundaries");
        check(!ESP.dropMatchesCurrent(id, id, "Blue Blade", 1, 1600, 0, config, terms),
            "a stack that falls below the minimum no longer matches");
        check(!ESP.dropMatchesCurrent(id, id, "Blue Sword", 2, 1600, 0, config, terms),
            "a rename that no longer matches the search removes the marker");
        check(!ESP.dropMatchesCurrent(id, id, "Blue Blade", 2, 96 * 96 + 1, 0, config, terms),
            "a stack outside the configured range no longer matches");
        check(!ESP.dropMatchesCurrent(id, id, "Blue Blade", 2, 1600, 8.01, config, terms),
            "a stack outside the height filter no longer matches");
        check(!ESP.dropMatchesCurrent(id, "minecraft:diamond_axe", "Blue Blade", 2, 1600, 0, config, terms),
            "a different item cannot inherit a sampled entity's marker");
        check(!ESP.dropMatchesCurrent(id, id, "Blue Blade", 2, Double.NaN, 0, config, terms),
            "invalid coordinates cannot produce markers");
        check(ESP.dropMatchesCurrent(id, id, "Blue Blade", 2, 32 * 32, 0, config, terms),
            "a stack at the minimum distance remains eligible");
        check(!ESP.dropMatchesCurrent(id, id, "Blue Blade", 2, 32 * 32 - 1, 0, config, terms),
            "nearby stacks do not crowd out farther matches");
        check(!ESP.dropFinderInRange(100, 0, 50, 60, 0), "a minimum beyond the maximum matches nothing");
        var unrestricted = new ESP.DropConfig(List.of(), "", 0, 0, 0, 1, 128, ESP.DropOrigin.Player);
        check(ESP.dropMatchesCurrent(id, id, "", 1, 1_000_000, 2000, unrestricted, new String[0]),
            "zero range and height preserve unlimited matching");
        check(ESP.dropFinderInRange(1_000_000, 0, 0, 512, 0),
            "unlimited range also supports a minimum distance");
        refreshedSampleUsesLiveState();
        cameraOriginUsesCameraRangeAndHeight();
        markerPriorityUsesLiveState();
        screenAndEdgePassesDoNotDuplicateLabels();
    }

    private static void screenAndEdgePassesDoNotDuplicateLabels() {
        var onScreen = ESP.DropLabelPass.OnScreen;
        var edge = ESP.DropLabelPass.Edge;
        var all = ESP.DropLabelPass.All;
        check(onScreen.accepts(true, false) && !edge.accepts(true, false),
            "a projected on-screen drop is handled in the first pass only");
        check(!onScreen.accepts(true, true) && edge.accepts(true, true),
            "a projected point near the edge is deferred to the arrow pass");
        check(!onScreen.accepts(false, true) && edge.accepts(false, true),
            "a drop behind the camera can still have an edge arrow");
        check(!all.accepts(false, false), "an unprojectable drop without an arrow uses no slot");
        check(all.accepts(true, false) && all.accepts(false, true), "default order still draws both types");
    }

    private static void markerPriorityUsesLiveState() {
        var first = new ESP.DropRenderEntry(null, new UUID(0, 1), 100, "Zebra", 20);
        var second = new ESP.DropRenderEntry(null, new UUID(0, 2), 4, "apple", 10);
        var tied = new ESP.DropRenderEntry(null, new UUID(0, 3), 4, "Apple", 10);
        var entries = new ArrayList<>(List.of(first, tied, second));
        ESP.orderDropRenderEntries(entries, ESP.DropOrder.Nearest);
        check(entries.equals(List.of(second, tied, first)), "nearest marker uses live distance and stable ties");
        ESP.orderDropRenderEntries(entries, ESP.DropOrder.Name);
        check(entries.equals(List.of(second, tied, first)), "name marker uses current name with distance ties");
        ESP.orderDropRenderEntries(entries, ESP.DropOrder.Count);
        check(entries.equals(List.of(first, second, tied)), "count marker uses current stack count and stable ties");
        var moved = new ESP.DropRenderEntry(null, first.uuid(), 1, "Aardvark", 20);
        entries = new ArrayList<>(List.of(second, moved));
        for (var order : ESP.DropOrder.values()) {
            ESP.orderDropRenderEntries(entries, order);
            check(entries.getFirst() == moved, "updated position, name and count change marker priority for " + order);
        }
    }

    private static void cameraOriginUsesCameraRangeAndHeight() {
        Vec3 player = new Vec3(0, 64, 0);
        Vec3 camera = new Vec3(100, 80, 0);
        Vec3 item = new Vec3(103, 82, 0);
        Vec3 playerOrigin = ESP.dropOrigin(ESP.DropOrigin.Player, player, camera);
        Vec3 cameraOrigin = ESP.dropOrigin(ESP.DropOrigin.Camera, player, camera);
        check(playerOrigin == player && cameraOrigin == camera, "origin setting selects the intended viewpoint");
        check(!ESP.dropFinderInRange(item.distanceToSqr(playerOrigin), item.y - playerOrigin.y, 16, 0, 8),
            "a distant camera item is outside the player-based search");
        check(ESP.dropFinderInRange(item.distanceToSqr(cameraOrigin), item.y - cameraOrigin.y, 16, 0, 8),
            "the same loaded item is included from the camera");
        check(ESP.dropOrigin(ESP.DropOrigin.Camera, player, null) == player
            && ESP.dropOrigin(ESP.DropOrigin.Camera, player, new Vec3(Double.NaN, 0, 0)) == player,
            "an unavailable or invalid camera falls back to the player");
        var bodyConfig = new ESP.DropConfig(List.of(), "", 16, 0, 8, 1, 128, ESP.DropOrigin.Player);
        var cameraConfig = new ESP.DropConfig(List.of(), "", 16, 0, 8, 1, 128, ESP.DropOrigin.Camera);
        check(!bodyConfig.equals(cameraConfig), "changing origin invalidates the old sample");
    }

    private static void refreshedSampleUsesLiveState() {
        UUID first = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID second = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID third = UUID.fromString("00000000-0000-0000-0000-000000000003");
        UUID fourth = UUID.fromString("00000000-0000-0000-0000-000000000004");
        var oldFirst = point(first, 1, "minecraft:diamond", "Diamond", 64, 1);
        var oldSecond = point(second, 2, "minecraft:diamond", "Diamond", 4, 2);
        var oldThird = point(third, 3, "minecraft:diamond", "Diamond", 8, 3);
        var oldFourth = point(fourth, 4, "minecraft:diamond", "Diamond", 3, 4);
        var moved = point(first, 1, "minecraft:diamond", "Renamed diamond", 11, 10);
        var surviving = point(fourth, 4, "minecraft:diamond", "Diamond", 2, 8);

        var refreshed = ESP.refreshSampledDrops(List.of(oldFirst, oldSecond, oldThird, oldFourth), sampled -> {
            if (sampled == oldFirst) return moved;
            if (sampled == oldSecond) return null; // Unloaded or no longer matching.
            if (sampled == oldThird) return point(third, 99, "minecraft:diamond", "Diamond", 8, 3);
            return surviving;
        });
        check(refreshed.equals(List.of(moved, surviving)), "refresh removes unavailable and replaced entities");
        check(ESP.sameSampledDrop(oldFirst, moved), "movement, renamed stacks and counts preserve the sampled identity");
        check(!ESP.sameSampledDrop(oldFirst, point(first, 1, "minecraft:stone", "Stone", 1, 1)),
            "an entity holding a different item cannot inherit a sampled action");
        check(!ESP.sameSampledDrop(oldFirst, point(second, 1, "minecraft:diamond", "Diamond", 1, 1)),
            "a reused runtime ID cannot inherit a different entity's action");
        var groups = ESP.groupDrops(refreshed, ESP.DropGroupMode.Item);
        check(groups.size() == 1 && groups.getFirst().count() == 13,
            "summary counts use the refreshed stack amounts");
        check(groups.getFirst().stacks().getFirst().equals(surviving),
            "summary ordering uses refreshed positions");
        var invalid = point(first, 1, "minecraft:diamond", "Diamond", 1, Double.NaN);
        check(ESP.refreshSampledDrops(List.of(oldFirst), ignored -> invalid).isEmpty(),
            "invalid current positions do not enter the live view");
    }

    private static ESP.DropPoint point(UUID uuid, int id, String item, String name, int count, double x) {
        return new ESP.DropPoint(uuid, id, item, name, count, x, 64, 0,
            x - 0.125, 64, -0.125, x + 0.125, 64.25, 0.125, x * x);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
