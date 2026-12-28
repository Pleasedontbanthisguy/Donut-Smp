/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.misc;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Merges identities only by UUID and preserves the precision of each server report. */
final class PlayerFinderIndex {
    enum LocatorKind { Position, Chunk, Bearing }
    record Profile(UUID id, String name, boolean listed) {}
    record Tracked(UUID id, String name, BlockPos position) {
        Tracked { position = position.immutable(); }
    }
    record Locator(UUID id, LocatorKind kind, BlockPos position, ChunkPos chunk, double bearing) {
        Locator { if (position != null) position = position.immutable(); }
    }
    record Row(UUID id, String name, boolean profile, boolean listed, BlockPos tracked,
               Locator locator, PlayerFinderHistory.Sighting lastSeen) {}
    record Result(List<Row> rows, int total) {
        Result { rows = List.copyOf(rows); }
        boolean truncated() { return rows.size() < total; }
    }

    private static final class Builder {
        final UUID id;
        String name;
        boolean profile;
        boolean listed;
        BlockPos tracked;
        Locator locator;
        PlayerFinderHistory.Sighting lastSeen;

        Builder(UUID id) { this.id = id; }
        Row finish() {
            return new Row(id, name == null || name.isBlank() ? "Unidentified waypoint" : name,
                profile, listed, tracked, locator, lastSeen);
        }
    }

    private PlayerFinderIndex() {}

    static Result build(List<Profile> profiles, List<Tracked> tracked, List<Locator> locators,
                        List<PlayerFinderHistory.Sighting> history, UUID self, String query, int limit) {
        if (limit < 1) throw new IllegalArgumentException("Invalid result limit");
        Map<UUID, Builder> entries = new HashMap<>();
        for (Profile item : profiles) {
            if (item == null || item.id() == null || item.id().equals(self)) continue;
            Builder row = entries.computeIfAbsent(item.id(), Builder::new);
            row.profile = true;
            row.listed |= item.listed();
            if (item.name() != null && !item.name().isBlank()) row.name = safeName(item.name());
        }
        for (PlayerFinderHistory.Sighting item : history) {
            if (item == null || item.id().equals(self)) continue;
            Builder row = entries.computeIfAbsent(item.id(), Builder::new);
            if (row.name == null) row.name = safeName(item.name());
            if (row.lastSeen == null || item.time() > row.lastSeen.time()) row.lastSeen = item;
        }
        for (Tracked item : tracked) {
            if (item == null || item.id() == null || item.id().equals(self)) continue;
            Builder row = entries.computeIfAbsent(item.id(), Builder::new);
            row.tracked = item.position();
            if (!row.profile && item.name() != null && !item.name().isBlank()) row.name = safeName(item.name());
        }
        for (Locator item : locators) {
            if (!valid(item) || item.id().equals(self)) continue;
            Builder row = entries.computeIfAbsent(item.id(), Builder::new);
            if (row.locator == null || compareLocators(item, row.locator) < 0) row.locator = item;
        }
        String needle = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        List<Row> matches = new ArrayList<>();
        for (Builder builder : entries.values()) {
            Row row = builder.finish();
            if (row.name().toLowerCase(Locale.ROOT).contains(needle) || row.id().toString().contains(needle)) matches.add(row);
        }
        matches.sort(Comparator.comparingInt(PlayerFinderIndex::rank)
            .thenComparing(Row::name, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(row -> row.id().toString()));
        int total = matches.size();
        return new Result(matches.subList(0, Math.min(limit, total)), total);
    }

    private static int rank(Row row) {
        if (row.tracked() != null) return 0;
        if (row.locator() != null) return 1;
        if (row.lastSeen() != null) return 2;
        return 3;
    }

    private static boolean valid(Locator locator) {
        if (locator == null || locator.id() == null || locator.kind() == null) return false;
        return switch (locator.kind()) {
            case Position -> locator.position() != null;
            case Chunk -> locator.chunk() != null;
            case Bearing -> Double.isFinite(locator.bearing());
        };
    }

    private static int compareLocators(Locator a, Locator b) {
        int kind = Integer.compare(a.kind().ordinal(), b.kind().ordinal());
        if (kind != 0) return kind;
        return switch (a.kind()) {
            case Position -> comparePosition(a.position(), b.position());
            case Chunk -> {
                int x = Integer.compare(a.chunk().x(), b.chunk().x());
                yield x != 0 ? x : Integer.compare(a.chunk().z(), b.chunk().z());
            }
            case Bearing -> Double.compare(a.bearing(), b.bearing());
        };
    }

    private static int comparePosition(BlockPos a, BlockPos b) {
        int x = Integer.compare(a.getX(), b.getX());
        if (x != 0) return x;
        int y = Integer.compare(a.getY(), b.getY());
        return y != 0 ? y : Integer.compare(a.getZ(), b.getZ());
    }

    static String safeName(String name) {
        if (name == null) return "";
        StringBuilder safe = new StringBuilder();
        name.codePoints().filter(c -> !Character.isISOControl(c) && c != 0x00a7).limit(32).forEach(safe::appendCodePoint);
        return safe.toString().strip();
    }
}
