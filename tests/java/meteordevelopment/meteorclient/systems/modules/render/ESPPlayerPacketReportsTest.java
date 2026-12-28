/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.SharedConstants;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.PositionPath;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;

public final class ESPPlayerPacketReportsTest {
    private static final UUID SELF = new UUID(0, 1), OTHER = new UUID(0, 2);

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var reports = new ESPPlayerPacketReports();
        var deep = new Vec3(-20.5, -61, 19.5);
        reports.spawn(spawn(10, OTHER, EntityTypes.PLAYER, deep), false, 1, SELF, 100);
        var first = reports.newestFirst().getFirst();
        check(first.id() == 10 && first.uuid().equals(OTHER) && first.pos().equals(deep)
            && first.source() == ESPPlayerPacketReports.Source.SPAWN, "untracked player spawn preserves the server claim");
        check(reports.newestFirst() == reports.newestFirst(), "unchanged snapshots are reused");
        reports.sync(sync(99, Vec3.ZERO), false, 101);
        check(reports.newestFirst().size() == 1, "untyped positions alone cannot create a player report");
        var moved = deep.add(3, 0, 1);
        reports.sync(sync(10, moved), false, 102);
        check(reports.newestFirst().getFirst().pos().equals(moved) && !reports.contains(first), "absolute sync updates the report");
        for (var axis : new Relative[]{Relative.X, Relative.Y, Relative.Z}) {
            reports.teleport(teleport(10, Vec3.ZERO, Set.of(axis)), false, 103);
            check(reports.newestFirst().getFirst().pos().equals(moved), "relative coordinates do not fabricate a position");
        }
        reports.teleport(teleport(10, deep, Set.of(Relative.Y_ROT)), false, 104);
        check(reports.newestFirst().getFirst().pos().equals(deep)
            && reports.newestFirst().getFirst().source() == ESPPlayerPacketReports.Source.TELEPORT,
            "absolute position with relative rotation is accepted");
        reports.teleport(teleport(10, new Vec3(Double.NaN, 0, 0), Set.of()), false, 105);
        check(reports.newestFirst().getFirst().pos().equals(deep), "nonfinite updates are ignored");
        reports.sync(sync(10, Vec3.ZERO), true, 106);
        check(reports.isEmpty(), "a now-tracked entity clears its packet report");
        reports.spawn(spawn(1, OTHER, EntityTypes.PLAYER, deep), false, 1, SELF, 107);
        reports.spawn(spawn(11, SELF, EntityTypes.PLAYER, deep), false, 1, SELF, 108);
        reports.spawn(spawn(12, OTHER, EntityTypes.PLAYER, new Vec3(Double.POSITIVE_INFINITY, 0, 0)), false, 1, SELF, 109);
        reports.spawn(spawn(13, OTHER, EntityTypes.PLAYER, new Vec3(30_000_001, 0, 0)), false, 1, SELF, 110);
        check(reports.isEmpty(), "self and invalid positions are excluded");
        reports.spawn(spawn(14, OTHER, EntityTypes.PLAYER, deep), true, 1, SELF, 111);
        check(reports.isEmpty(), "a normally tracked player does not create a report");
        reports.spawn(spawn(15, OTHER, EntityTypes.PLAYER, deep), false, 1, SELF, 112);
        reports.spawn(spawn(15, OTHER, EntityTypes.PIG, deep), false, 1, SELF, 113);
        check(reports.isEmpty(), "entity ID reuse by a non-player clears the old report");
        reports.spawn(spawn(16, OTHER, EntityTypes.PLAYER, deep), false, 1, SELF, 114);
        reports.remove(new ClientboundRemoveEntitiesPacket(16));
        check(reports.isEmpty(), "server removal clears a report even without a client entity");
        for (int i = 0; i <= ESPPlayerPacketReports.CAPACITY; i++) {
            reports.spawn(spawn(100 + i, OTHER, EntityTypes.PLAYER, deep), false, 1, SELF, 200 + i);
        }
        check(reports.newestFirst().size() == ESPPlayerPacketReports.CAPACITY
            && reports.newestFirst().getLast().id() == 101, "capacity evicts the oldest report");
        reports.expire(200 + ESPPlayerPacketReports.CAPACITY, 10);
        check(reports.newestFirst().size() == 10, "expiration removes reports at its boundary");
        reports.expire(0, 10);
        check(reports.newestFirst().size() == 10, "future reports do not expire early");
        reports.clear();
        check(reports.isEmpty(), "world reset clears reports");
        unparsedShapes();
        independentTimestampOrder();
    }

    private static void independentTimestampOrder() {
        var reports = new ESPPlayerPacketReports(_ -> {});
        reports.spawn(spawn(10, OTHER, EntityTypes.PLAYER, new Vec3(1, 2, 3)), false, 1, SELF, 200);
        reports.spawn(spawn(11, OTHER, EntityTypes.PLAYER, new Vec3(4, 5, 6)), false, 1, SELF, 100);
        check(reports.newestFirst().size() == 2 && reports.newestFirst().getFirst().id() == 10,
            "older player spawns for another entity are retained in timestamp order");
        reports.sync(sync(11, new Vec3(7, 8, 9)), false, 150);
        reports.spawn(spawn(11, OTHER, EntityTypes.PLAYER, Vec3.ZERO), false, 1, SELF, 149);
        check(reports.newestFirst().getLast().pos().equals(new Vec3(7, 8, 9)),
            "an older spawn does not replace a newer report for the same entity");
        reports.expire(260, 100);
        check(reports.newestFirst().size() == 1 && reports.newestFirst().getFirst().id() == 10,
            "expiry still removes the oldest observation first");
        for (int i = 0; i <= ESPPlayerPacketReports.CAPACITY * 2; i++) {
            reports.sync(sync(1000 + i, Vec3.ZERO), false, 300 + i);
        }
        reports.sync(sync(10, Vec3.ZERO), false, 199);
        check(reports.newestFirst().getFirst().pos().equals(new Vec3(1, 2, 3)),
            "active reports remain protected after their observation clock is evicted");
        reports.clear();
        for (int i = 1; i <= ESPPlayerPacketReports.CAPACITY; i++) {
            reports.spawn(spawn(100 + i, OTHER, EntityTypes.PLAYER, Vec3.ZERO), false, 1, SELF, 1000 + i);
        }
        reports.spawn(spawn(999, OTHER, EntityTypes.PLAYER, Vec3.ZERO), false, 1, SELF, 1);
        check(reports.newestFirst().size() == ESPPlayerPacketReports.CAPACITY && reports.newestFirst().getLast().id() == 101,
            "a late oldest spawn cannot evict a newer report at capacity");
    }

    private static void unparsedShapes() {
        var shapes = new ArrayList<String>();
        var reports = new ESPPlayerPacketReports(shapes::add);
        var position = new Vec3(-22222, -61, 3);
        reports.spawn(spawn(987654, OTHER, EntityTypes.PLAYER, position), false, 1, SELF, 100);
        reports.teleport(teleport(987654, Vec3.ZERO, Set.of(Relative.X, Relative.Z)), false, 101);
        reports.teleport(teleport(987654, Vec3.ZERO, Set.of(Relative.X, Relative.Z)), false, 102);
        reports.sync(sync(987654, new Vec3(Double.NaN, 0, 0)), false, 103);
        reports.sync(sync(987654, Vec3.ZERO), false, 102);
        reports.sync(sync(987655, Vec3.ZERO), false, 104);
        check(shapes.size() == 4, "unusable shapes are diagnosed once");
        check(shapes.get(0).contains("relative-position=XZ") && shapes.get(1).contains("invalid-vector")
            && shapes.get(2).contains("out-of-order") && shapes.get(3).contains("player-anchor=missing"),
            "diagnostics describe packet structures and missing context");
        check(shapes.stream().noneMatch(shape -> shape.contains("987654") || shape.contains("-22222")
            || shape.contains(OTHER.toString())), "diagnostics contain no IDs, coordinates or UUIDs");
        reports.clear();
        reports.teleport(teleport(987654, Vec3.ZERO, Set.of(Relative.X, Relative.Z)), false, 1);
        check(shapes.size() == 5, "world reset permits diagnostics for the next session");
    }

    private static ClientboundAddEntityPacket spawn(int id, UUID uuid, EntityType<?> type, Vec3 pos) {
        return new ClientboundAddEntityPacket(id, uuid, pos.x, pos.y, pos.z, 0, 0, type, 0, Vec3.ZERO, 0);
    }

    private static ClientboundEntityPositionSyncPacket sync(int id, Vec3 pos) {
        return new ClientboundEntityPositionSyncPacket(id, PositionPath.of(pos), 0, 0, 0, false);
    }

    private static ClientboundTeleportEntityPacket teleport(int id, Vec3 pos, Set<Relative> relative) {
        return new ClientboundTeleportEntityPacket(id, new PositionMoveRotation(pos, Vec3.ZERO, 0, 0), relative, false);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
