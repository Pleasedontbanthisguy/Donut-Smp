/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.hud.elements;

import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.hud.Hud;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.network.ConnectionLatency;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.meteorclient.utils.world.TickRate;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Locale;

import static meteordevelopment.meteorclient.MeteorClient.mc;

public final class StatusPanelHud extends HudElement {
    public static final HudElementInfo<StatusPanelHud> INFO = new HudElementInfo<>(Hud.GROUP, "status-panel",
        "Shows FPS, observed server TPS, connection latency, and horizontal speed.", StatusPanelHud::new);

    private final SettingGroup general = settings.getDefaultGroup();
    private final Setting<Boolean> showFps = metric("fps", "Show frames per second.");
    private final Setting<Boolean> showTps = metric("tps", "Show the estimated server tick rate when available.");
    private final Setting<Boolean> showPing = metric("ping", "Show measured round-trip latency, or the reported player-list value if no recent measurement is available.");
    private final Setting<Boolean> showSpeed = metric("speed", "Show horizontal player speed in blocks per second.");
    private final Setting<Boolean> showCoordinates = optionalMetric("camera-coordinates", "Show the camera's block coordinates.");
    private final Setting<Boolean> showFacing = optionalMetric("camera-facing", "Show the camera's horizontal facing.");
    private final Setting<Boolean> showArmor = optionalMetric("armor-durability", "Show the lowest remaining durability of damageable equipped armor.");
    private final Setting<Boolean> showTotems = optionalMetric("totems", "Count totems in the player inventory and offhand.");
    private final Setting<Integer> columns = general.add(new IntSetting.Builder().name("columns")
        .description("Number of metric cards per row.").defaultValue(2).range(1, 3).sliderRange(1, 3).build());
    private final Setting<Double> scale = general.add(new DoubleSetting.Builder().name("scale")
        .description("Panel scale relative to the HUD text scale.").defaultValue(1).range(0.5, 3).sliderRange(0.5, 2).build());
    private final Setting<SettingColor> accent = general.add(new ColorSetting.Builder().name("accent")
        .description("Panel heading and accent color.").defaultValue(new SettingColor(0, 215, 160)).build());
    private final Setting<SettingColor> text = general.add(new ColorSetting.Builder().name("text")
        .description("Color of metric values.").defaultValue(new SettingColor(255, 255, 255)).build());
    private final Setting<SettingColor> labels = general.add(new ColorSetting.Builder().name("labels")
        .description("Color of metric names.").defaultValue(new SettingColor(175, 185, 190)).build());
    private final Setting<SettingColor> background = general.add(new ColorSetting.Builder().name("background")
        .description("Panel background color.").defaultValue(new SettingColor(10, 17, 20, 205)).build());
    private final Setting<SettingColor> cardBackground = general.add(new ColorSetting.Builder().name("card-background")
        .description("Background color for each metric card.").defaultValue(new SettingColor(255, 255, 255, 14)).build());

    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private StatusPanelValues.Snapshot snapshot = unavailable(0);

    public StatusPanelHud() {
        super(INFO);
        setSize(160, 50);
    }

    private Setting<Boolean> metric(String name, String description) {
        return general.add(new BoolSetting.Builder().name(name).description(description).defaultValue(true).build());
    }

    private Setting<Boolean> optionalMetric(String name, String description) {
        return general.add(new BoolSetting.Builder().name(name).description(description).defaultValue(false).build());
    }

    private static StatusPanelValues.Snapshot unavailable(int fps) {
        return new StatusPanelValues.Snapshot(fps, -1, ConnectionLatency.UNKNOWN, -1, null, null, null, null, -1, -1);
    }

    @Override
    public void tick(HudRenderer renderer) {
        int fps = mc.getFps();
        if (mc.player == null || mc.level == null) {
            snapshot = unavailable(fps);
            return;
        }
        var ping = showPing.get() ? ConnectionLatency.read() : ConnectionLatency.UNKNOWN;
        double tps = TickRate.INSTANCE.getObservedTickRate().orElse(-1);
        var camera = mc.gameRenderer.mainCamera();
        var position = camera.position();
        String facing = Direction.fromYRot(camera.yRot()).getName().toUpperCase(Locale.ROOT);
        int lowestArmor = -1;
        if (showArmor.get()) {
            for (EquipmentSlot slot : ARMOR) {
                var stack = mc.player.getItemBySlot(slot);
                if (stack.isEmpty() || !stack.isDamageableItem()) continue;
                int durability = CombatTelemetryStats.durabilityPercent(stack.getDamageValue(), stack.getMaxDamage());
                if (durability >= 0 && (lowestArmor < 0 || durability < lowestArmor)) lowestArmor = durability;
            }
        }
        int totems = -1;
        if (showTotems.get()) {
            totems = 0;
            var inventory = mc.player.getInventory();
            for (int i = 0; i < Math.min(36, inventory.getContainerSize()); i++) {
                var stack = inventory.getItem(i);
                if (stack.is(Items.TOTEM_OF_UNDYING)) totems += stack.getCount();
            }
            var offhand = mc.player.getOffhandItem();
            if (offhand.is(Items.TOTEM_OF_UNDYING)) totems += offhand.getCount();
        }
        snapshot = new StatusPanelValues.Snapshot(fps, tps, ping, Utils.getPlayerSpeed().horizontalDistance(),
            Mth.floor(position.x), Mth.floor(position.y), Mth.floor(position.z), facing, lowestArmor, totems);
    }

    @Override
    public void render(HudRenderer renderer) {
        StatusPanelValues.Snapshot current = mc.player == null || mc.level == null
            ? unavailable(mc.getFps()) : snapshot;
        List<StatusPanelValues.Metric> values = StatusPanelValues.metrics(current, showFps.get(), showTps.get(), showPing.get(), showSpeed.get(),
            showCoordinates.get(), showFacing.get(), showArmor.get(), showTotems.get());
        double textScale = Hud.get().getTextScale() * scale.get();
        double labelScale = textScale * 0.8;
        double headerHeight = renderer.textHeight(true, labelScale);
        double labelHeight = renderer.textHeight(true, labelScale);
        double valueHeight = renderer.textHeight(true, textScale);
        double maxTextWidth = 0;
        for (var value : values) {
            maxTextWidth = Math.max(maxTextWidth, renderer.textWidth(value.label(), true, labelScale));
            maxTextWidth = Math.max(maxTextWidth, renderer.textWidth(value.value(), true, textScale));
        }
        var layout = StatusPanelLayout.create(values.size(), columns.get(), textScale,
            renderer.textWidth("CLIENT STATUS", true, labelScale), maxTextWidth, headerHeight, labelHeight, valueHeight);
        setSize(layout.width(), layout.height());
        updatePos();

        double padding = 6 * textScale, inset = 5 * textScale;
        renderer.quad(x, y, layout.width(), layout.height(), background.get());
        renderer.quad(x, y, layout.width(), Math.max(1, textScale), accent.get());
        renderer.text("CLIENT STATUS", x + padding, y + padding, accent.get(), true, labelScale);
        for (int i = 0; i < values.size(); i++) {
            StatusPanelValues.Metric metric = values.get(i);
            double cardX = x + layout.cellX(i), cardY = y + layout.cellY(i);
            renderer.quad(cardX, cardY, layout.cellWidth(), layout.cellHeight(), cardBackground.get());
            renderer.text(metric.label(), cardX + inset, cardY + inset, labels.get(), true, labelScale);
            renderer.text(metric.value(), cardX + inset, cardY + inset + labelHeight + 2 * textScale, text.get(), true, textScale);
        }
    }
}
