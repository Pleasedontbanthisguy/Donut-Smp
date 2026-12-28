/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import meteordevelopment.meteorclient.utils.misc.PacketShapeDiagnostics;
import meteordevelopment.meteorclient.utils.misc.PacketObservationOrder;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Bounded server claims for player spawns that did not create a client entity. */
final class ESPPlayerPacketReports {
    static final int CAPACITY = 128;
    private static final double COORDINATE_LIMIT = 30_000_000;

    enum Source {
        SPAWN("spawn"), SYNC("position sync"), TELEPORT("teleport");
        final String label;
        Source(String label) { this.label = label; }
    }
    record Report(int id, UUID uuid, Vec3 pos, long time, Source source) {}

    private final LinkedHashMap<Integer, Report> reports = new LinkedHashMap<>();
    private final PacketShapeDiagnostics diagnostics;
    private final PacketObservationOrder observationOrder = new PacketObservationOrder(CAPACITY * 2);
    private List<Report> snapshot = List.of();

    ESPPlayerPacketReports() {
        diagnostics = new PacketShapeDiagnostics("Unparsed ESP player packet shape");
    }

    ESPPlayerPacketReports(Consumer<String> shapeLogger) {
        diagnostics = new PacketShapeDiagnostics(shapeLogger);
    }

    void spawn(ClientboundAddEntityPacket packet, boolean tracked, int selfId, UUID selfUuid, long now) {
        if (packet == null) { diagnostics.report("spawn=null"); return; }
        if (!acceptTime(packet.getId(), now, "spawn")) return;
        forget(packet.getId());
        Vec3 pos = new Vec3(packet.getX(), packet.getY(), packet.getZ());
        if (tracked || packet.getType() != EntityTypes.PLAYER || packet.getId() == selfId) return;
        if (packet.getUUID() == null) { diagnostics.report("spawn{player-identity=missing}"); return; }
        if (packet.getUUID().equals(selfUuid)) return;
        if (!valid(pos)) { diagnostics.report("spawn{position=invalid-vector}"); return; }
        remember(new Report(packet.getId(), packet.getUUID(), pos, now, Source.SPAWN));
    }

    void sync(ClientboundEntityPositionSyncPacket packet, boolean tracked, long now) {
        if (packet == null) { diagnostics.report("sync=null"); return; }
        if (!acceptTime(packet.id(), now, "sync")) return;
        if (tracked) { forget(packet.id()); return; }
        update(packet.id(), packet.position() == null ? null : packet.position().endPosition(), now, Source.SYNC);
    }

    void teleport(ClientboundTeleportEntityPacket packet, boolean tracked, long now) {
        if (packet == null) { diagnostics.report("teleport=null"); return; }
        if (!acceptTime(packet.id(), now, "teleport")) return;
        if (tracked) { forget(packet.id()); return; }
        var relatives = packet.relatives();
        if (relatives == null) { diagnostics.report("teleport{relative-flags=missing}"); return; }
        if (relatives.contains(Relative.X) || relatives.contains(Relative.Y) || relatives.contains(Relative.Z)) {
            diagnostics.report("teleport{relative-position=" + (relatives.contains(Relative.X) ? "X" : "")
                + (relatives.contains(Relative.Y) ? "Y" : "") + (relatives.contains(Relative.Z) ? "Z" : "") + "}");
            return;
        }
        update(packet.id(), packet.change() == null ? null : packet.change().position(), now, Source.TELEPORT);
    }

    private void update(int id, Vec3 pos, long now, Source source) {
        Report previous = reports.get(id);
        if (previous == null) { diagnostics.report(source.label + "{player-anchor=missing}"); return; }
        if (!valid(pos)) { diagnostics.report(source.label + "{position=" + (pos == null ? "missing" : "invalid-vector") + "}"); return; }
        remember(new Report(id, previous.uuid(), pos, now, source));
    }

    private void remember(Report report) {
        reports.remove(report.id());
        boolean reorder = !reports.isEmpty() && reports.lastEntry().getValue().time() > report.time();
        reports.put(report.id(), report);
        if (reorder) {
            var sorted = new ArrayList<>(reports.values());
            sorted.sort(Comparator.comparingLong(Report::time));
            reports.clear();
            for (var entry : sorted) reports.put(entry.id(), entry);
        }
        if (reports.size() > CAPACITY) reports.pollFirstEntry();
        snapshot = null;
    }

    private boolean acceptTime(int id, long time, String shape) {
        Report previous = reports.get(id);
        if ((previous != null && time < previous.time()) || !observationOrder.accept(id, time)) {
            diagnostics.report(shape + "{timestamp=out-of-order}");
            return false;
        }
        return true;
    }

    void remove(ClientboundRemoveEntitiesPacket packet) {
        if (packet != null) for (int id : packet.entityIds()) forget(id);
    }

    void forget(int id) { if (reports.remove(id) != null) snapshot = null; }

    void expire(long now, long lifetime) {
        if (lifetime < 0) throw new IllegalArgumentException("Invalid lifetime");
        while (!reports.isEmpty()) {
            Report first = reports.firstEntry().getValue();
            long elapsed = now - first.time();
            if (now < first.time() || elapsed >= 0 && elapsed < lifetime) break;
            reports.pollFirstEntry();
            snapshot = null;
        }
    }

    private static boolean valid(Vec3 pos) {
        return pos != null && Double.isFinite(pos.x) && Double.isFinite(pos.y) && Double.isFinite(pos.z)
            && Math.abs(pos.x) <= COORDINATE_LIMIT && Math.abs(pos.y) <= COORDINATE_LIMIT && Math.abs(pos.z) <= COORDINATE_LIMIT;
    }

    boolean contains(Report report) { return report != null && report.equals(reports.get(report.id())); }
    boolean isEmpty() { return reports.isEmpty(); }
    List<Report> newestFirst() {
        if (snapshot == null) snapshot = List.copyOf(reports.sequencedValues().reversed());
        return snapshot;
    }
    void clear() { reports.clear(); diagnostics.clear(); observationOrder.clear(); snapshot = List.of(); }
}
