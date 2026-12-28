/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.misc;

import meteordevelopment.meteorclient.utils.misc.PacketShapeDiagnostics;
import meteordevelopment.meteorclient.utils.misc.PacketObservationOrder;
import net.minecraft.SharedConstants;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.PositionPath;
import net.minecraft.world.entity.PositionStep;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;

public final class UntrackedEntityPositionsTest {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var reports = new UntrackedEntityPositions();
        var position = new Vec3(-123.25, 64.5, 321.75);
        reports.accept(sync(42, position), true, 100);
        var first = reports.newestFirst().getFirst();
        check(first.id() == 42 && first.pos().equals(position), "absolute packet coordinates are retained");
        check(first.source() == UntrackedEntityPositions.Source.SYNC, "sync source remains identifiable");
        var path = PositionPath.stepped(List.of(new PositionStep(new Vec3(1, 2, 3), 0),
            new PositionStep(new Vec3(4, 5, 6), 1)), false);
        reports.accept(new ClientboundEntityPositionSyncPacket(50, path, 0, 0, 0, false), true, 101);
        check(reports.newestFirst().getFirst().pos().equals(new Vec3(4, 5, 6)), "stepped sync uses its final absolute position");
        reports.accept(new ClientboundRemoveEntitiesPacket(50), true, 102);
        reports.accept(sync(42, new Vec3(10, 70, 20)), true, 110);
        check(!reports.contains(first) && reports.newestFirst().getFirst().pos().equals(new Vec3(10, 70, 20)),
            "new position replaces the stale snapshot");
        reports.accept(sync(43, new Vec3(Double.NaN, 0, 0)), true, 120);
        reports.accept(sync(44, new Vec3(0, Double.POSITIVE_INFINITY, 0)), true, 121);
        reports.accept(sync(45, new Vec3(30_000_001, 0, 0)), true, 122);
        check(reports.size() == 1, "nonfinite and out-of-bound coordinates are ignored");
        reports.accept(sync(42, Vec3.ZERO), true, 109);
        check(reports.size() == 1 && reports.newestFirst().getFirst().pos().equals(new Vec3(10, 70, 20)),
            "older packets for the same entity are ignored");
        reports.accept(sync(42, Vec3.ZERO), false, 123);
        check(reports.size() == 0, "tracked entity positions are not reported as unknown");
        reports.accept(sync(1, Vec3.ZERO), true, 130);
        reports.accept(sync(2, new Vec3(1, 2, 3)), true, 131);
        reports.accept(new ClientboundRemoveEntitiesPacket(1), true, 132);
        check(reports.size() == 1 && reports.newestFirst().getFirst().id() == 2, "remove packet clears that ID");
        var added = new ClientboundAddEntityPacket(2, new UUID(0, 2), 1, 2, 3, 0, 0, EntityTypes.PIG, 0, Vec3.ZERO, 0);
        reports.accept(added, true, 133);
        check(reports.size() == 0, "add packet clears an ID before it can be reused");
        reports.accept(sync(7, position), true, 140);
        reports.expire(139, 10);
        check(reports.size() == 1, "future reports do not expire early");
        reports.expire(150, 10);
        check(reports.size() == 0, "expiration includes its boundary");
        for (int i = 0; i <= UntrackedEntityPositions.CAPACITY; i++) reports.accept(sync(i, Vec3.ZERO), true, 200 + i);
        check(reports.size() == UntrackedEntityPositions.CAPACITY && reports.evicted() == 1,
            "bounded history evicts the oldest ID");
        check(reports.newestFirst().getLast().id() == 1, "oldest position is evicted first");
        reports.clear();
        check(reports.size() == 0 && reports.evicted() == 0, "world reset clears reports and counters");
        var deep = new Vec3(32.5, -61, -12.5);
        reports.accept(teleport(77, deep, Set.of()), true, 1000);
        check(reports.size() == 1 && reports.newestFirst().getFirst().pos().equals(deep),
            "absolute teleport for an untracked ID retains deep coordinates");
        check(reports.newestFirst().getFirst().source() == UntrackedEntityPositions.Source.TELEPORT,
            "teleport source remains identifiable");
        reports.accept(teleport(78, deep, Set.of(Relative.Y_ROT)), true, 1001);
        check(reports.size() == 2, "relative rotation does not make position relative");
        for (var axis : List.of(Relative.X, Relative.Y, Relative.Z)) {
            reports.accept(teleport(79, deep, Set.of(axis)), true, 1002);
            check(reports.size() == 2, "partial relative position cannot locate an unknown entity");
        }
        reports.accept(teleport(80, new Vec3(Double.NaN, -61, 0), Set.of()), true, 1003);
        check(reports.size() == 2, "nonfinite teleport coordinates are ignored");
        reports.accept(teleport(77, Vec3.ZERO, Set.of()), false, 1004);
        check(reports.size() == 1, "tracked IDs do not produce untracked teleport reports");
        reports.accept(new ClientboundRemoveEntitiesPacket(78), true, 1005);
        check(reports.size() == 0, "removal clears an untracked teleport report");
        reports.accept(teleport(81, deep, Set.of()), true, 1006);
        reports.accept(new ClientboundAddEntityPacket(81, new UUID(0, 81), 1, 2, 3, 0, 0,
            EntityTypes.PIG, 0, Vec3.ZERO, 0), true, 1007);
        check(reports.size() == 0, "an add packet clears a teleport report before ID reuse");
        unparsedShapes();
        independentTimestampOrder();
    }

    private static void independentTimestampOrder() {
        var reports = new UntrackedEntityPositions(_ -> {});
        reports.accept(sync(10, new Vec3(1, 2, 3)), true, 200);
        reports.accept(sync(11, new Vec3(4, 5, 6)), true, 100);
        check(reports.size() == 2 && reports.newestFirst().getFirst().id() == 10,
            "older observations for another entity are retained in timestamp order");
        reports.accept(sync(11, Vec3.ZERO), true, 99);
        check(reports.newestFirst().getLast().pos().equals(new Vec3(4, 5, 6)), "older same-entity update is rejected");
        reports.accept(new ClientboundRemoveEntitiesPacket(10, 11), true, 150);
        check(reports.size() == 1 && reports.newestFirst().getFirst().id() == 10,
            "older multi-entity removal only clears reports it supersedes");
        reports.accept(sync(11, Vec3.ZERO), true, 140);
        check(reports.size() == 1, "a retained removal timestamp prevents an older report from reappearing");
        reports.accept(sync(11, Vec3.ZERO), true, 160);
        reports.expire(260, 100);
        check(reports.size() == 1 && reports.newestFirst().getFirst().id() == 10,
            "expiry still removes the oldest observation first");
        for (int i = 0; i <= UntrackedEntityPositions.CAPACITY * 2; i++) {
            reports.accept(new ClientboundRemoveEntitiesPacket(1000 + i), true, 300 + i);
        }
        reports.accept(sync(10, Vec3.ZERO), true, 199);
        check(reports.newestFirst().getFirst().pos().equals(new Vec3(1, 2, 3)),
            "active reports remain protected after their observation clock is evicted");
        var order = new PacketObservationOrder(2);
        check(order.accept(1, 100) && order.accept(2, 20) && !order.accept(1, 99), "clock rejects stale input");
        check(order.accept(3, 30) && order.accept(1, 99), "old clocks are bounded and may be evicted");
        order.clear();
        check(order.accept(2, 1), "clearing clocks allows a fresh session");
        reports.clear();
        for (int i = 1; i <= UntrackedEntityPositions.CAPACITY; i++) reports.accept(sync(i, Vec3.ZERO), true, 1000 + i);
        reports.accept(sync(999, Vec3.ZERO), true, 1);
        check(reports.size() == UntrackedEntityPositions.CAPACITY && reports.newestFirst().getLast().id() == 1
            && reports.evicted() == 1, "a late oldest report cannot evict a newer entity at capacity");
    }

    private static void unparsedShapes() {
        var shapes = new ArrayList<String>();
        var reports = new UntrackedEntityPositions(shapes::add);
        int privateId = 987654;
        reports.accept(sync(privateId, new Vec3(-22222, -61, 3)), true, 100);
        reports.accept(teleport(privateId, Vec3.ZERO, Set.of(Relative.X, Relative.Z)), true, 101);
        reports.accept(teleport(privateId, Vec3.ZERO, Set.of(Relative.X, Relative.Z)), true, 102);
        reports.accept(sync(privateId, new Vec3(Double.NaN, 0, 0)), true, 103);
        reports.accept(sync(privateId, Vec3.ZERO), true, 102);
        reports.accept(new ClientboundBlockDestructionPacket(privateId, new BlockPos(-22222, 0, 0), 1), true, 104);
        check(shapes.size() == 4, "relative, invalid, out-of-order and unsupported shapes are diagnosed once");
        check(shapes.get(0).contains("relative-position=XZ") && shapes.get(1).contains("invalid-vector")
            && shapes.get(2).contains("out-of-order") && shapes.get(3).contains("unsupported-packet"),
            "diagnostics describe the unparsed structures");
        check(shapes.stream().noneMatch(shape -> shape.contains("987654") || shape.contains("-22222")),
            "diagnostics do not include entity IDs or coordinates");
        reports.clear();
        reports.accept(teleport(privateId, Vec3.ZERO, Set.of(Relative.X, Relative.Z)), true, 1);
        check(shapes.size() == 5, "new sessions can report a shape again");
        var bounded = new ArrayList<String>();
        var diagnostics = new PacketShapeDiagnostics(bounded::add);
        for (int i = 0; i < 30; i++) diagnostics.report("shape-" + i);
        check(bounded.size() == 17 && bounded.getLast().contains("suppressed"),
            "diagnostics cap distinct shapes and report suppression once");
        diagnostics.clear();
        diagnostics.report("shape-0");
        check(bounded.size() == 18, "clearing diagnostics resets the cap");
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
