/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import meteordevelopment.meteorclient.renderer.Renderer3D;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Incremental camera-centered scan. All chunk access stays on the client thread. */
final class FreecamTunnelOverlay {
    private static final int CELLS_PER_TICK = 8192, MARKER_LIMIT = 768, VERTICAL_SECTIONS = 2;
    private static final long TIME_LIMIT_NS = 2_000_000;
    private static final Color SIDE = new Color(52, 205, 235, 46), LINE = new Color(94, 228, 255, 235);
    private static final IntArrayList EMPTY = new IntArrayList();

    private record Section(int x, int y, int z) {
        static Section of(BlockPos pos) {
            return new Section(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
        }

        long distanceSquared(Section other) {
            long dx = (long) x - other.x, dy = (long) y - other.y, dz = (long) z - other.z;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    private static final class Work {
        final Section section;
        final IntArrayList hits = new IntArrayList();
        int offset;

        Work(Section section) { this.section = section; }
    }

    private final Map<Section, IntArrayList> results = new HashMap<>();
    private List<Section> nearby = List.of();
    private ClientLevel world;
    private Section center;
    private int radius;
    private int refreshTicks;
    private boolean columnsChanged;
    private Work work;

    void clear() {
        world = null;
        center = null;
        nearby = List.of();
        refreshTicks = 0;
        columnsChanged = false;
        results.clear();
        work = null;
    }

    void scan(ClientLevel level, BlockPos camera, int range) {
        if (world != level) {
            clear();
            world = level;
        }
        Section focus = Section.of(camera);
        if (!focus.equals(center) || radius != range || columnsChanged || ++refreshTicks >= 20) {
            recenter(level, focus, range);
        }

        long start = System.nanoTime();
        int remaining = CELLS_PER_TICK;
        FreecamTunnelShape.Terrain terrain = (x, y, z) -> read(level, x, y, z);

        for (Section s : nearby) {
            if (results.containsKey(s)) continue;
            if (remaining == 0 || System.nanoTime() - start >= TIME_LIMIT_NS) break;
            var chunk = level.getChunkSource().getChunk(s.x, s.z, ChunkStatus.FULL, false);
            if (chunk == null) continue;
            var section = chunk.getSections()[chunk.getSectionIndex(s.y * 16)];
            if (section.hasOnlyAir() || !section.maybeHas(BlockState::isAir)) {
                results.put(s, EMPTY);
                if (work != null && work.section.equals(s)) work = null;
                continue;
            }

            if (work == null || !work.section.equals(s)) work = new Work(s);
            while (work.offset < 4096 && remaining > 0) {
                if ((work.offset & 63) == 0 && System.nanoTime() - start >= TIME_LIMIT_NS) break;
                int index = work.offset++;
                remaining--;
                int x = index & 15, y = index >> 8, z = index >> 4 & 15;
                if (section.getBlockState(x, y, z).isAir()
                    && FreecamTunnelShape.matches(terrain, s.x * 16 + x, s.y * 16 + y, s.z * 16 + z)) {
                    work.hits.add(index);
                }
            }
            if (work.offset < 4096) break;
            results.put(s, work.hits);
            work = null;
        }
    }

    private void recenter(ClientLevel level, Section focus, int range) {
        center = focus;
        radius = range;
        refreshTicks = 0;
        columnsChanged = false;

        List<Section> next = new ArrayList<>();
        for (var candidate : Utils.chunks()) {
            if (!(candidate instanceof LevelChunk chunk)) continue;
            ChunkPos column = chunk.getPos();
            if (!includesColumn(column, focus.x, focus.z, range)
                || level.getChunkSource().getChunk(column.x(), column.z(), ChunkStatus.FULL, false) != chunk) continue;
            for (int y = focus.y - VERTICAL_SECTIONS; y <= focus.y + VERTICAL_SECTIONS; y++) {
                if (!level.isOutsideBuildHeight(y * 16)) next.add(new Section(column.x(), y, column.z()));
            }
        }
        next.sort(Comparator.comparingLong(focus::distanceSquared)
            .thenComparingInt(Section::x).thenComparingInt(Section::z).thenComparingInt(Section::y));
        nearby = next;
        var visibleSections = new HashSet<>(next);
        results.keySet().retainAll(visibleSections);
        if (work != null && !visibleSections.contains(work.section)) work = null;
    }

    static boolean includesColumn(ChunkPos column, int cameraChunkX, int cameraChunkZ, int range) {
        return range == 0 || Math.abs((long) column.x() - cameraChunkX) <= range
            && Math.abs((long) column.z() - cameraChunkZ) <= range;
    }

    private static int read(ClientLevel level, int x, int y, int z) {
        if (level.isOutsideBuildHeight(y)) return 0;
        var chunk = level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
        if (chunk == null) return 0;
        return classify(chunk.getSections()[chunk.getSectionIndex(y)].getBlockState(x & 15, y & 15, z & 15));
    }

    private static int classify(BlockState state) {
        if (state.isAir()) return FreecamTunnelShape.AIR;
        return state.isSolidRender() && state.getFluidState().isEmpty() ? FreecamTunnelShape.SOLID : 0;
    }

    void blockChanged(ClientLevel level, BlockPos pos, BlockState before, BlockState after) {
        if (world != level || before == null || classify(before) == classify(after)) return;
        // Each candidate probes up to two cells along the passage and three above its floor.
        for (int y = (pos.getY() - 3) >> 4; y <= (pos.getY() + 1) >> 4; y++) {
            for (int z = (pos.getZ() - 3) >> 4; z <= (pos.getZ() + 3) >> 4; z++) {
                for (int x = (pos.getX() - 3) >> 4; x <= (pos.getX() + 3) >> 4; x++) {
                    Section section = new Section(x, y, z);
                    results.remove(section);
                    if (work != null && work.section.equals(section)) work = null;
                }
            }
        }
    }

    void chunkChanged(ClientLevel level, int x, int z) {
        if (world != level) return;
        columnsChanged = true;
        results.keySet().removeIf(s -> nearColumn(s, x, z));
        if (work != null && nearColumn(work.section, x, z)) work = null;
    }

    private static boolean nearColumn(Section section, int x, int z) {
        return Math.abs(section.x - x) <= 1 && Math.abs(section.z - z) <= 1;
    }

    void render(ClientLevel level, Renderer3D renderer) {
        if (world != level) return;
        int remaining = MARKER_LIMIT;
        for (Section section : nearby) {
            IntArrayList hits = results.get(section);
            if (hits == null || hits.isEmpty() || !level.getChunkSource().hasChunk(section.x, section.z)) continue;
            for (int i = 0; i < hits.size(); i++) {
                int cell = hits.getInt(i);
                double x = section.x * 16 + (cell & 15);
                double y = section.y * 16 + (cell >> 8) + 0.01;
                double z = section.z * 16 + (cell >> 4 & 15);
                renderer.box(x + 0.12, y, z + 0.12, x + 0.88, y + 0.12, z + 0.88, SIDE, LINE, ShapeMode.Both, 0);
                if (--remaining == 0) return;
            }
        }
    }
}
