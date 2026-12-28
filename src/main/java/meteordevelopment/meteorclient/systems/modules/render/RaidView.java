/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.world.ChunkInsights;
import meteordevelopment.meteorclient.systems.modules.world.ClearedAreas;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.nbt.CompoundTag;

import java.util.Objects;

/** Temporary, reversible coordination of existing client-side observation features. */
public final class RaidView extends Module {
    private final Setting<Boolean> freecam = settings.getDefaultGroup().add(new BoolSetting.Builder()
        .name("enable-freecam").description("Enter Freecam when activating the raid view.")
        .defaultValue(true).build());
    private final Setting<Boolean> followPlayer = settings.getDefaultGroup().add(new BoolSetting.Builder()
        .name("follow-player").description("Move Freecam with your player while preserving the camera offset.")
        .defaultValue(true).build());
    private final Setting<Boolean> hideTerrainClues = settings.getDefaultGroup().add(new BoolSetting.Builder()
        .name("hide-terrain-clues").description("Hide Chunk Insights and Cleared Areas while Raid View is active. Storage markers stay on. Takes effect the next time Raid View is enabled.")
        .defaultValue(false).build());
    private final Setting<Boolean> clearedAreas = settings.getDefaultGroup().add(new BoolSetting.Builder()
        .name("scan-cleared-areas").description("Scan nearby received chunks for possible floors and shafts, and include floors in base leads.")
        .defaultValue(true).visible(() -> !hideTerrainClues.get()).build());
    private RaidViewSession session;

    public RaidView() {
        super(Categories.Render, "raid-view", "Temporarily coordinate chunk clues, storage markers, Xray, and Freecam.");
    }

    boolean followsPlayer() {
        return isActive() && followPlayer.get();
    }

    @Override
    public void onActivate() {
        if (session != null) return;
        Modules modules = Modules.get();
        ChunkInsights insights = modules.get(ChunkInsights.class);
        StorageESP storage = modules.get(StorageESP.class);
        Xray xray = modules.get(Xray.class);
        WallHack wallHack = modules.get(WallHack.class);
        Freecam camera = modules.get(Freecam.class);
        ClearedAreas cleared = modules.get(ClearedAreas.class);
        RaidViewSession next = new RaidViewSession();
        try {
            boolean showClues = !hideTerrainClues.get();
            if (showClues) {
                setting(next, insights, "view", ChunkInsights.View.class, ChunkInsights.View.Activity);
                setting(next, insights, "activity-grid", Boolean.class, true);
                setting(next, insights, "base-leads", Boolean.class, true);
                if (freecam.get()) setting(next, insights, "prioritize-camera-scans", Boolean.class, true);
                if (clearedAreas.get() && freecam.get()) {
                    setting(next, cleared, "scan-origin", ClearedAreas.ScanOrigin.class, ClearedAreas.ScanOrigin.Camera);
                }
            }
            setting(next, storage, "storage-groups", Boolean.class, true);
            setting(next, storage, "individual-beams", Boolean.class, true);
            // Xray's existing behavior gives an active Wall Hack precedence over its whitelist.
            module(next, wallHack, false);
            module(next, xray, true);
            module(next, storage, true);
            module(next, insights, showClues);
            if (!showClues || clearedAreas.get()) module(next, cleared, showClues);
            if (freecam.get()) module(next, camera, true);
            session = next;
        } catch (RuntimeException error) {
            try { next.restore(); } catch (RuntimeException restoreError) { error.addSuppressed(restoreError); }
            error("Raid view could not start: %s", error.getMessage());
            mc.execute(this::disable);
        }
    }

    @Override
    public void onDeactivate() {
        RaidViewSession previous = session;
        session = null;
        if (previous == null) return;
        try { previous.restore(); }
        catch (RuntimeException error) { warning("Some raid-view settings could not be restored: %s", error.getMessage()); }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onLeave(GameLeftEvent event) {
        // Restore while the current world is still available and do not carry the preset to a new server.
        if (isActive()) toggle();
    }

    @Override
    public CompoundTag toTag() {
        CompoundTag tag = super.toTag();
        if (tag != null) tag.putBoolean("active", false);
        return tag;
    }

    private static <T> void setting(RaidViewSession session, Module module, String name, Class<T> type, T value) {
        Setting<T> setting = Objects.requireNonNull(module.settings.get(name, type), "Missing setting: " + name);
        session.set(setting::get, setting::set, value);
    }

    private static void module(RaidViewSession session, Module module, boolean active) {
        Objects.requireNonNull(module, "Missing raid-view module");
        session.set(module::isActive, value -> { if (value) module.enable(); else module.disable(); }, active);
    }
}
