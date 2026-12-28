/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.world.entity.EntityTypes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

/** Short-lived spawn observations; a packet does not establish the current position or item stack. */
final class DropPacketReports {
    static final int LIMIT = 256;
    static final long LIFETIME = 100;
    record Report(int id, UUID uuid, double x, double y, double z, long tick) {}
    private final LinkedHashMap<Integer, Report> reports = new LinkedHashMap<>();

    void observe(ClientboundAddEntityPacket packet, long tick) {
        reports.remove(packet.getId()); // Runtime IDs can be reused by any entity type.
        if (packet.getType() != EntityTypes.ITEM || packet.getUUID() == null
            || !Double.isFinite(packet.getX()) || !Double.isFinite(packet.getY()) || !Double.isFinite(packet.getZ())) return;
        reports.values().removeIf(report -> report.uuid().equals(packet.getUUID()));
        reports.put(packet.getId(), new Report(packet.getId(), packet.getUUID(), packet.getX(), packet.getY(), packet.getZ(), tick));
        while (reports.size() > LIMIT) reports.pollFirstEntry();
    }

    List<Report> recent(long tick) {
        reports.values().removeIf(report -> tick < report.tick() || tick - report.tick() >= LIFETIME);
        return new ArrayList<>(reports.reversed().values());
    }

    void forget(int id, UUID uuid) {
        Report report = reports.get(id);
        if (report != null && report.uuid().equals(uuid)) reports.remove(id);
    }

    void clear() { reports.clear(); }
}
