/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.render.WorldMarkerHudSpace;
import meteordevelopment.meteorclient.utils.render.WorldMarkerLabel;
import meteordevelopment.meteorclient.utils.render.WorldMarkerLabelLayout;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.meteorclient.utils.world.StorageBlocks;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class ChunkStorageScanner extends Module {
    private final Setting<Integer> minimumStorage = settings.getDefaultGroup().add(new IntSetting.Builder()
        .name("minimum-storage")
        .description("Minimum observed storage blocks in a chunk to include in the report.")
        .defaultValue(4).min(1).sliderRange(1, 64).build());
    private final SettingGroup display = settings.createGroup("Display");
    private final Setting<Boolean> outlines = display.add(new BoolSetting.Builder()
        .name("chunk-outlines").description("Outline matching loaded chunks at player height.")
        .defaultValue(true).build());
    private final Setting<Boolean> labels = display.add(new BoolSetting.Builder()
        .name("chunk-labels").description("Show counts and horizontal facings for up to 64 nearby chunks.")
        .defaultValue(true).build());
    private final Setting<Integer> renderDistance = display.add(new IntSetting.Builder()
        .name("render-distance").description("Maximum horizontal distance to chunk markers in blocks.")
        .defaultValue(256).range(16, 1024).sliderRange(16, 512).build());
    private final Setting<SettingColor> color = display.add(new ColorSetting.Builder()
        .name("marker-color").description("Color of chunk outlines and labels.")
        .defaultValue(new SettingColor(80, 255, 145, 220)).build());

    private List<ChunkRecord> live = List.of();
    private final WorldMarkerLabelLayout labelLayout = new WorldMarkerLabelLayout();
    private final Vector3d labelPoint = new Vector3d();
    private ClientLevel level;
    private int ticks;

    public ChunkStorageScanner() {
        super(Categories.World, "chunk-storage-scanner", "Summarizes observed storage blocks in loaded chunks.");
    }

    @Override public void onActivate() { clear(); }
    @Override public void onDeactivate() { clear(); }
    @EventHandler private void onLeave(GameLeftEvent event) { clear(); }

    private void clear() {
        level = null;
        live = List.of();
        ticks = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (level != mc.level) {
            clear();
            level = mc.level;
        }
        if (level != null && ticks-- <= 0) {
            scan();
            ticks = 19;
        }
    }

    private void scan() {
        if (level == null || level != mc.level) return;
        List<ChunkRecord> observations = new ArrayList<>();
        for (ChunkAccess access : Utils.chunks()) {
            if (!(access instanceof LevelChunk chunk)) continue;
            int storage = 0;
            int[] directions = new int[4];
            for (var entity : chunk.getBlockEntities().values()) {
                if (entity.isRemoved()) continue;
                var state = chunk.getBlockState(entity.getBlockPos());
                if (entity.getType().isValid(state) && StorageBlocks.isChunkEvidence(state)) {
                    storage++;
                    int index = directionIndex(state);
                    if (index >= 0) directions[index]++;
                }
            }
            if (storage > 0) observations.add(new ChunkRecord(chunk.getPos(), storage,
                new Facings(directions[0], directions[1], directions[2], directions[3])));
        }
        live = List.copyOf(observations);
    }

    record Facings(int north, int east, int south, int west) {
        int total() { return north + east + south + west; }
        String text() { return "N " + north + " E " + east + " S " + south + " W " + west; }
    }
    record ChunkRecord(ChunkPos pos, int storage, Facings facings) {}
    record Summary(int count, ChunkRecord most) {}

    static int directionIndex(BlockState state) {
        Direction direction;
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) direction = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        else if (state.hasProperty(BlockStateProperties.FACING)) direction = state.getValue(BlockStateProperties.FACING);
        else return -1;
        return switch (direction) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> -1;
        };
    }

    private boolean visible(ChunkRecord record) {
        if (record.storage() < minimumStorage.get() || mc.player == null || level == null || level != mc.level) return false;
        if (level.getChunkSource().getChunk(record.pos().x(), record.pos().z(), ChunkStatus.FULL, false) == null) return false;
        double dx = record.pos().getMiddleBlockX() - mc.player.getX();
        double dz = record.pos().getMiddleBlockZ() - mc.player.getZ();
        return dx * dx + dz * dz <= (double) renderDistance.get() * renderDistance.get();
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (!outlines.get() || mc.player == null || level == null || level != mc.level) return;
        double y = mc.player.getY();
        for (ChunkRecord record : live) {
            if (!visible(record)) continue;
            double x = record.pos().getMinBlockX(), z = record.pos().getMinBlockZ();
            event.renderer.line(x, y, z, x + 16, y, z, color.get());
            event.renderer.line(x + 16, y, z, x + 16, y, z + 16, color.get());
            event.renderer.line(x + 16, y, z + 16, x, y, z + 16, color.get());
            event.renderer.line(x, y, z + 16, x, y, z, color.get());
        }
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (!labels.get() || mc.player == null || level == null || level != mc.level) return;
        labelLayout.clear();
        WorldMarkerHudSpace.reserve(labelLayout, event.graphics);
        List<ChunkRecord> nearby = new ArrayList<>();
        for (ChunkRecord record : live) if (visible(record)) nearby.add(record);
        nearby.sort(Comparator.comparingDouble(record -> {
            double dx = record.pos().getMiddleBlockX() - mc.player.getX();
            double dz = record.pos().getMiddleBlockZ() - mc.player.getZ();
            return dx * dx + dz * dz;
        }));
        for (int i = 0; i < Math.min(64, nearby.size()); i++) {
            ChunkRecord record = nearby.get(i);
            labelPoint.set(record.pos().getMiddleBlockX(), mc.player.getY() + 0.5, record.pos().getMiddleBlockZ());
            String text = "Storage " + record.storage();
            if (record.facings().total() > 0) text += " | " + record.facings().text();
            WorldMarkerLabel.drawCondensed(event.graphics, labelPoint, text, color.get(), labelLayout);
        }
    }

    static Summary summarize(List<ChunkRecord> records, int minimum) {
        int count = 0;
        ChunkRecord most = null;
        for (ChunkRecord record : records) {
            if (record.storage() < minimum) continue;
            count++;
            if (most == null || record.storage() > most.storage()) most = record;
        }
        return new Summary(count, most);
    }

    @Override
    public WWidget getWidget(GuiTheme theme) {
        var list = theme.verticalList();
        WTable table = list.add(theme.table()).widget();
        var refresh = list.add(theme.button("Refresh report")).widget();
        refresh.action = () -> {
            if (isActive() && level == mc.level && level != null) scan();
            fillReport(theme, table);
        };
        fillReport(theme, table);
        return list;
    }

    private void fillReport(GuiTheme theme, WTable table) {
        table.clear();
        if (!isActive() || level == null || level != mc.level) {
            table.add(theme.label("Enable the scanner in a world, then refresh."));
            return;
        }
        Summary summary = summarize(live, minimumStorage.get());
        table.add(theme.label(summary.count() + " chunks have " + minimumStorage.get() + "+ observed storage blocks."));
        table.row();
        if (summary.most() != null) {
            ChunkRecord most = summary.most();
            table.add(theme.label("Most storage: chunk (" + most.pos().x() + ", " + most.pos().z() + ") with " + most.storage() + " blocks."));
            table.row();
            if (most.facings().total() > 0) {
                table.add(theme.label("Horizontal facings: " + most.facings().text()));
                table.row();
            }
        }
        table.add(theme.label("Loaded block entities only; some storage may be missing."));
    }

    @Override
    public String getInfoString() {
        return Integer.toString(summarize(live, minimumStorage.get()).count());
    }
}
