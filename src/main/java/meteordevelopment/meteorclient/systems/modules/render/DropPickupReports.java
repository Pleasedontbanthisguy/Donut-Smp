/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

/** Bounded recent pickup reports; positions and stack data are historical observations. */
final class DropPickupReports {
    static final int LIMIT = 128;
    static final long LIFETIME = 100;
    record Report(UUID uuid, int id, Item item, String itemId, String name, int stackCount, int amount,
                  double x, double y, double z, long tick) {}
    private final LinkedHashMap<UUID, Report> reports = new LinkedHashMap<>();

    boolean observe(Report report) {
        if (report == null || report.uuid() == null || report.item() == null || report.itemId() == null
            || report.itemId().isBlank() || report.name() == null || report.stackCount() <= 0 || report.amount() <= 0
            || !Double.isFinite(report.x()) || !Double.isFinite(report.y()) || !Double.isFinite(report.z())) return false;
        reports.remove(report.uuid());
        reports.put(report.uuid(), report);
        while (reports.size() > LIMIT) reports.pollFirstEntry();
        return true;
    }

    List<Report> recent(long tick) {
        reports.values().removeIf(report -> tick < report.tick() || tick - report.tick() >= LIFETIME);
        return new ArrayList<>(reports.reversed().values());
    }

    void clear() { reports.clear(); }
}
