/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.misc;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import java.util.List;
import java.util.UUID;

public final class PlayerFinderIndexTest {
    public static void main(String[] args) {
        UUID self = id(1), trackedId = id(2), listedId = id(3), waypointId = id(4), sameName = id(5);
        var profiles = List.of(new PlayerFinderIndex.Profile(self, "Self", true),
            new PlayerFinderIndex.Profile(trackedId, "Alex", true),
            new PlayerFinderIndex.Profile(listedId, "FarAway", true),
            new PlayerFinderIndex.Profile(sameName, "Alex", false));
        var tracked = List.of(new PlayerFinderIndex.Tracked(trackedId, "Alex", new BlockPos(-1, 64, 2)));
        var history = List.of(new PlayerFinderHistory.Sighting(trackedId, "Alex", new BlockPos(4, 64, 2), 10));
        var position = new PlayerFinderIndex.Locator(trackedId, PlayerFinderIndex.LocatorKind.Position, new BlockPos(8, 60, 8), null, 0);
        var chunk = new PlayerFinderIndex.Locator(waypointId, PlayerFinderIndex.LocatorKind.Chunk, null, new ChunkPos(-3, 7), 0);
        var bearing = new PlayerFinderIndex.Locator(waypointId, PlayerFinderIndex.LocatorKind.Bearing, null, null, 240);
        var invalid = new PlayerFinderIndex.Locator(listedId, PlayerFinderIndex.LocatorKind.Bearing, null, null, Double.NaN);
        var result = PlayerFinderIndex.build(profiles, tracked, List.of(bearing, chunk, position, invalid), history, self, "", 10);
        check(result.total() == 4 && !result.truncated(), "self is omitted while each server identity remains separate");
        var first = result.rows().getFirst();
        check(first.id().equals(trackedId) && first.tracked().equals(new BlockPos(-1, 64, 2)) && first.lastSeen() != null,
            "tracked and historical positions are retained separately");
        check(first.locator().kind() == PlayerFinderIndex.LocatorKind.Position, "server locator is independent from tracked position");
        var unknown = result.rows().stream().filter(row -> row.id().equals(waypointId)).findFirst().orElseThrow();
        check(unknown.name().equals("Unidentified waypoint") && !unknown.profile() && unknown.locator().kind() == PlayerFinderIndex.LocatorKind.Chunk,
            "an unidentified waypoint is not presented as a verified player and does not invent height");
        var listed = result.rows().stream().filter(row -> row.id().equals(listedId)).findFirst().orElseThrow();
        check(listed.listed() && listed.tracked() == null && listed.locator() == null && listed.lastSeen() == null,
            "player list alone provides no position");
        check(result.rows().stream().filter(row -> row.name().equals("Alex")).count() == 2, "matching names do not merge different UUIDs");
        check(PlayerFinderIndex.build(profiles, tracked, List.of(), history, self, "fArAwAy", 10).rows().getFirst().id().equals(listedId),
            "search is case-insensitive");
        check(PlayerFinderIndex.build(profiles, tracked, List.of(), history, self, listedId.toString(), 10).total() == 1,
            "UUID search works");
        var limited = PlayerFinderIndex.build(profiles, tracked, List.of(chunk), history, self, "", 1);
        check(limited.total() == 4 && limited.rows().size() == 1 && limited.truncated(), "truncation is explicit");
        check(PlayerFinderIndex.safeName("A\n§bB").equals("AbB"), "control and formatting codes are removed");
    }

    private static UUID id(long value) { return new UUID(0, value); }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
