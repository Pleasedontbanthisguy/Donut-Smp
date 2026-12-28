/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.misc;

import meteordevelopment.meteorclient.utils.misc.PacketShapeDiagnostics;
import meteordevelopment.meteorclient.utils.misc.PacketObservationOrder;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/** Absolute packet positions for IDs not currently tracked; IDs do not identify an entity type. */
final class UntrackedEntityPositions {
    static final int CAPACITY = 256;
    private static final double COORDINATE_LIMIT = 30_000_000;
    enum Source {
        SYNC("position sync"), TELEPORT("teleport");
        final String label;
        Source(String label) { this.label = label; }
    }
    record Report(int id, Vec3 pos, long time, Source source) {}

    private final LinkedHashMap<Integer, Report> reports = new LinkedHashMap<>();
    private final PacketShapeDiagnostics diagnostics;
    private final PacketObservationOrder observationOrder = new PacketObservationOrder(CAPACITY * 2);
    private long evicted;

    UntrackedEntityPositions() {
        diagnostics = new PacketShapeDiagnostics("Unparsed player position packet shape");
    }

    UntrackedEntityPositions(Consumer<String> shapeLogger) {
        diagnostics = new PacketShapeDiagnostics(shapeLogger);
    }

    void accept(Packet<ClientGamePacketListener> packet, boolean untracked, long now) {
        if (packet == null) { diagnose("packet=null"); return; }
        switch (packet) {
            case ClientboundEntityPositionSyncPacket sync -> observe(sync, untracked, now);
            case ClientboundTeleportEntityPacket teleport -> observe(teleport, untracked, now);
            case ClientboundAddEntityPacket added -> {
                if (acceptTime(added.getId(), now, "spawn")) resolve(added.getId());
            }
            case ClientboundRemoveEntitiesPacket removed -> {
                for (int id : removed.entityIds()) if (acceptTime(id, now, "remove")) resolve(id);
            }
            default -> diagnose(packet.getClass().getSimpleName() + "{unsupported-packet}");
        }
    }

    void observe(ClientboundEntityPositionSyncPacket packet, boolean untracked, long now) {
        if (packet == null) { diagnose("sync=null"); return; }
        int id = packet.id();
        if (!acceptTime(id, now, "sync")) return;
        if (!untracked) {
            reports.remove(id);
            return;
        }
        remember(id, packet.position() == null ? null : packet.position().endPosition(), now, Source.SYNC);
    }

    void observe(ClientboundTeleportEntityPacket packet, boolean untracked, long now) {
        if (packet == null) { diagnose("teleport=null"); return; }
        int id = packet.id();
        if (!acceptTime(id, now, "teleport")) return;
        if (!untracked) {
            reports.remove(id);
            return;
        }
        var relatives = packet.relatives();
        if (relatives == null) { diagnose("teleport{relative-flags=missing}"); return; }
        if (relatives.contains(Relative.X) || relatives.contains(Relative.Y) || relatives.contains(Relative.Z)) {
            diagnose("teleport{relative-position=" + (relatives.contains(Relative.X) ? "X" : "")
                + (relatives.contains(Relative.Y) ? "Y" : "") + (relatives.contains(Relative.Z) ? "Z" : "") + "}");
            return;
        }
        remember(id, packet.change() == null ? null : packet.change().position(), now, Source.TELEPORT);
    }

    private void remember(int id, Vec3 pos, long now, Source source) {
        if (!valid(pos)) { diagnose(source.label + "{position=" + (pos == null ? "missing" : "invalid-vector") + "}"); return; }
        reports.remove(id);
        boolean reorder = !reports.isEmpty() && reports.lastEntry().getValue().time() > now;
        reports.put(id, new Report(id, pos, now, source));
        if (reorder) sortByTime();
        if (reports.size() > CAPACITY) {
            reports.pollFirstEntry();
            if (evicted < Long.MAX_VALUE) evicted++;
        }
    }

    private void sortByTime() {
        var sorted = new ArrayList<>(reports.values());
        sorted.sort(Comparator.comparingLong(Report::time));
        reports.clear();
        for (var report : sorted) reports.put(report.id(), report);
    }

    private boolean acceptTime(int id, long time, String shape) {
        Report previous = reports.get(id);
        if ((previous != null && time < previous.time()) || !observationOrder.accept(id, time)) {
            diagnose(shape + "{timestamp=out-of-order}");
            return false;
        }
        return true;
    }

    static boolean valid(Vec3 pos) {
        return pos != null && Double.isFinite(pos.x) && Double.isFinite(pos.y) && Double.isFinite(pos.z)
            && Math.abs(pos.x) <= COORDINATE_LIMIT && Math.abs(pos.y) <= COORDINATE_LIMIT
            && Math.abs(pos.z) <= COORDINATE_LIMIT;
    }

    void resolve(int id) { reports.remove(id); }

    void expire(long now, long lifetime) {
        if (lifetime < 0) throw new IllegalArgumentException("Invalid lifetime");
        while (!reports.isEmpty()) {
            Report first = reports.firstEntry().getValue();
            long elapsed = now - first.time();
            if (now < first.time() || elapsed >= 0 && elapsed < lifetime) break;
            reports.pollFirstEntry();
        }
    }

    boolean contains(Report report) { return report != null && report.equals(reports.get(report.id())); }
    List<Report> newestFirst() { return List.copyOf(reports.sequencedValues().reversed()); }
    int size() { return reports.size(); }
    long evicted() { return evicted; }
    private void diagnose(String shape) { diagnostics.report(shape); }

    void clear() {
        reports.clear();
        diagnostics.clear();
        observationOrder.clear();
        evicted = 0;
    }
}
