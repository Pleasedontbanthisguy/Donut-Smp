/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

import meteordevelopment.meteorclient.events.entity.player.AttackEntityEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Delays one selected entity's received movement, on the client thread. */
public final class Backtrack extends Module {
    private static final int MAX_PACKETS = 128;
    private final SettingGroup visuals = settings.createGroup("Visuals");

    private final Setting<Integer> delay = settings.getDefaultGroup().add(new IntSetting.Builder()
        .name("delay-ms").description("How long to delay the target's incoming movement updates.")
        .defaultValue(150).range(0, 500).sliderRange(0, 500).build());
    private final Setting<Integer> hold = settings.getDefaultGroup().add(new IntSetting.Builder()
        .name("target-timeout-ms").description("Release the target this long after the last attack or aim selection.")
        .defaultValue(2000).range(250, 10000).sliderRange(250, 5000).build());
    private final Setting<TargetMode> targetMode = settings.getDefaultGroup().add(new EnumSetting.Builder<TargetMode>()
        .name("target-mode").description("Select a target when attacked, or start tracking an aimed target before attacking.")
        .defaultValue(TargetMode.Attacked).build());
    private final Setting<Double> range = settings.getDefaultGroup().add(new DoubleSetting.Builder()
        .name("target-range").description("Release the target if its displayed position moves beyond this distance.")
        .defaultValue(6).range(1, 16).sliderRange(1, 10).build());
    private final Setting<Boolean> playersOnly = settings.getDefaultGroup().add(new BoolSetting.Builder()
        .name("players-only").description("Only backtrack other players.")
        .defaultValue(true).build());
    private final Setting<Boolean> smartRelease = settings.getDefaultGroup().add(new BoolSetting.Builder()
        .name("smart-release").description("Catch up when the latest received position is closer than the delayed hitbox.")
        .defaultValue(false).build());

    private final Setting<Boolean> targetBox = visuals.add(new BoolSetting.Builder()
        .name("target-box").description("Show the tracked target's current client hitbox in orange.")
        .defaultValue(true).build());
    private final Setting<Boolean> latestBox = visuals.add(new BoolSetting.Builder()
        .name("latest-received-box").description("Show the latest received position in cyan, using the current hitbox dimensions.")
        .defaultValue(true).build());
    private final Setting<Boolean> boxThroughWalls = visuals.add(new BoolSetting.Builder()
        .name("box-through-walls").description("Show the target box through blocks; attacks still need a valid server hit.")
        .defaultValue(true).visible(() -> targetBox.get() || latestBox.get()).build());
    private final Setting<ShapeMode> boxShape = visuals.add(new EnumSetting.Builder<ShapeMode>()
        .name("box-shape").description("How to draw the tracked target box.")
        .defaultValue(ShapeMode.Both).visible(targetBox::get).build());
    private final Setting<SettingColor> boxLine = visuals.add(new ColorSetting.Builder()
        .name("box-line-color").description("Color of the target box outline.")
        .defaultValue(new SettingColor(255, 105, 55, 255)).visible(targetBox::get).build());
    private final Setting<SettingColor> boxFill = visuals.add(new ColorSetting.Builder()
        .name("box-fill-color").description("Color of the target box fill.")
        .defaultValue(new SettingColor(255, 105, 55, 32)).visible(targetBox::get).build());
    private final Setting<SettingColor> latestLine = visuals.add(new ColorSetting.Builder()
        .name("latest-received-color").description("Outline color for the latest received position.")
        .defaultValue(new SettingColor(40, 220, 255, 255)).visible(latestBox::get).build());

    private final BacktrackBuffer<Packet<ClientGamePacketListener>> buffer = new BacktrackBuffer<>(MAX_PACKETS);
    private final BacktrackPositionTracker positions = new BacktrackPositionTracker();
    private ClientLevel targetLevel;
    private ClientPacketListener targetConnection;
    private LivingEntity target;
    private long lastInteraction;
    private boolean replaying;

    public Backtrack() {
        super(Categories.Combat, "backtrack", "Briefly delays a selected entity's received movement.");
    }

    @Override
    public void onActivate() {
        clear();
    }

    @Override
    public void onDeactivate() {
        release();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onAttack(AttackEntityEvent event) {
        if (event.isCancelled() || mc.level == null || mc.player == null || mc.getConnection() == null) return;
        if (!(event.entity instanceof LivingEntity candidate) || !eligible(candidate)) return;
        select(candidate, System.nanoTime());
    }

    private void select(LivingEntity candidate, long now) {
        if (candidate != target || targetLevel != mc.level || targetConnection != mc.getConnection()) {
            release();
            target = candidate;
            targetLevel = mc.level;
            targetConnection = mc.getConnection();
            positions.reset(candidate.getPositionCodec().getBase());
        }
        lastInteraction = now;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        long now = System.nanoTime();
        if (targetMode.get() == TargetMode.Aimed && mc.player != null && mc.level != null && mc.getConnection() != null
            && mc.crosshairPickEntity instanceof LivingEntity candidate && eligible(candidate)) select(candidate, now);
        if (target == null) return;
        if (!validTarget()) {
            clear();
            return;
        }
        if (!withinTrackingLimits(now)) {
            release();
            return;
        }
        drainReady(now, delay.get() * 1_000_000L);
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if ((!targetBox.get() && !latestBox.get()) || delay.get() == 0 || !validTarget() || !withinTrackingLimits(System.nanoTime())) return;
        // The client's targeting code reads the current bounding box. Interpolating it
        // toward the rendered model would move this guide away from that box.
        var renderer = boxThroughWalls.get() ? event.renderer : event.depthRenderer;
        if (targetBox.get()) renderer.box(target.getBoundingBox(), boxFill.get(), boxLine.get(), boxShape.get(), 0);
        Vec3 latest = positions.latest();
        if (latestBox.get() && latest != null && target.position().distanceToSqr(latest) > 0.0001) {
            renderer.box(target.getBoundingBox().move(latest.subtract(target.position())), latestLine.get(), latestLine.get(), ShapeMode.Lines, 0);
        }
    }

    private boolean eligible(LivingEntity candidate) {
        return candidate != mc.player && !candidate.isRemoved() && candidate.isAlive() && candidate.level() == mc.level
            && (!playersOnly.get() || candidate instanceof Player) && mc.player.distanceToSqr(candidate) <= range.get() * range.get();
    }

    private boolean withinTrackingLimits(long now) {
        return target.isAlive() && (!playersOnly.get() || target instanceof Player)
            && mc.player.distanceToSqr(target) <= range.get() * range.get()
            && now - lastInteraction < hold.get() * 1_000_000L;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onLeave(GameLeftEvent event) {
        clear();
    }

    /** Called only after vanilla has moved packet handling onto the client thread. */
    public boolean defer(Entity entity, Packet<ClientGamePacketListener> packet, ClientLevel level, ClientPacketListener connection) {
        if (!isActive() || replaying || target == null || entity != target || level != targetLevel
            || connection != targetConnection || !validTarget()) return false;
        // 26.4.1 also represents large teleports as absolute position syncs. Flush
        // earlier relative deltas before applying a discontinuity to their codec base.
        if (packet instanceof ClientboundEntityPositionSyncPacket sync
            && largePositionChange(entity.position(), sync.position().endPosition())) {
            release();
            return false;
        }
        if (delay.get() == 0) {
            release();
            return false;
        }
        if (!buffer.offer(packet, System.nanoTime())) {
            // Release in order before vanilla applies this packet; never discard a relative move.
            release();
            return false;
        }
        boolean decoded = true;
        try {
            if (packet instanceof ClientboundMoveEntityPacket move && move.hasPosition()) decoded = positions.relative(move.getPositionDelta());
            else if (packet instanceof ClientboundEntityPositionSyncPacket sync) decoded = positions.absolute(sync.position().endPosition());
        } catch (RuntimeException ignored) {
            // Let vanilla handle malformed movement after replaying earlier packets in order.
            decoded = false;
        }
        if (!decoded) {
            release();
            return true;
        }
        if (smartRelease.get() && positions.latest() != null && BacktrackPositionTracker.shouldCatchUp(
            target.getBoundingBox(), target.position(), positions.latest(), mc.player.getEyePosition(), 0.25)) flush();
        return true;
    }

    /** Flush before a teleport, removal, or ID reuse can invalidate relative movement. */
    public void boundary(int entityId, ClientLevel level, ClientPacketListener connection) {
        if (!replaying && target != null && target.getId() == entityId && targetLevel == level && targetConnection == connection) release();
    }

    static boolean largePositionChange(Vec3 current, Vec3 incoming) {
        double distanceSquared = current.distanceToSqr(incoming);
        return !Double.isFinite(distanceSquared) || distanceSquared > 64;
    }

    private boolean validTarget() {
        return mc.player != null && targetLevel != null && mc.level == targetLevel && mc.getConnection() == targetConnection
            && target != null && !target.isRemoved() && targetLevel.getEntity(target.getId()) == target;
    }

    private void drainReady(long now, long delayNanos) {
        replaying = true;
        try {
            Packet<ClientGamePacketListener> packet;
            while ((packet = buffer.pollReady(now, delayNanos)) != null) packet.handle(targetConnection);
        } finally {
            replaying = false;
        }
    }

    private void release() {
        if (validTarget()) {
            try {
                flush();
            } finally {
                clear();
            }
        } else clear();
    }

    private void flush() {
        replaying = true;
        try {
            Packet<ClientGamePacketListener> packet;
            while ((packet = buffer.poll()) != null) packet.handle(targetConnection);
        } finally {
            replaying = false;
        }
    }

    private void clear() {
        buffer.clear();
        target = null;
        positions.clear();
        targetLevel = null;
        targetConnection = null;
        lastInteraction = 0;
    }

    @Override
    public String getInfoString() {
        return target == null ? null : target.getName().getString() + " | " + buffer.size();
    }

    public enum TargetMode {
        Attacked,
        Aimed
    }
}
