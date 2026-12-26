/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.hud.elements;

import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.hud.Hud;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

import static meteordevelopment.meteorclient.MeteorClient.mc;

public final class PvpTelemetryHud extends HudElement {
    public static final HudElementInfo<PvpTelemetryHud> INFO = new HudElementInfo<>(Hud.GROUP, "pvp-telemetry",
        "Shows local cooldown, motion, inventory and server-reported ping snapshots.", PvpTelemetryHud::new);
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final Color TRACK = new Color(0, 0, 0, 150);
    private final SettingGroup general = settings.getDefaultGroup();
    private final Setting<Boolean> showPing = general.add(new BoolSetting.Builder().name("reported-ping")
        .description("Show the player-list ping and the range of up to eight one-second snapshots. This is not a fresh RTT measurement.").defaultValue(true).build());
    private final Setting<Boolean> showMotion = general.add(new BoolSetting.Builder().name("motion-and-blocking")
        .description("Show local movement and blocking state. These do not confirm a critical hit or server shield state.").defaultValue(true).build());
    private final Setting<Boolean> showArmor = general.add(new BoolSetting.Builder().name("armor")
        .description("Show lowest remaining durability among damageable equipped armor and the number of equipped pieces.").defaultValue(true).build());
    private final Setting<Boolean> showTotems = general.add(new BoolSetting.Builder().name("totems")
        .description("Count totems in the client inventory and offhand; open containers and cursor items are excluded.").defaultValue(true).build());
    private final Setting<Integer> armorWarning = general.add(new IntSetting.Builder().name("armor-warning-percent")
        .description("Mark armor at or below this remaining durability as low.").defaultValue(20).range(0, 100).sliderRange(0, 100).build());
    private final Setting<Integer> totemWarning = general.add(new IntSetting.Builder().name("totem-warning-count")
        .description("Mark inventory totems at or below this count as low.").defaultValue(1).range(0, 64).sliderRange(0, 16).build());
    private final Setting<SettingColor> accent = general.add(new ColorSetting.Builder().name("accent")
        .description("Cooldown bar color.").defaultValue(new SettingColor(0, 215, 160)).build());
    private final Setting<SettingColor> textColor = general.add(new ColorSetting.Builder().name("text-color")
        .description("Text color.").defaultValue(new SettingColor(255, 255, 255)).build());
    private final Setting<SettingColor> warningColor = general.add(new ColorSetting.Builder().name("warning-color")
        .description("Color for low armor and totem warnings.").defaultValue(new SettingColor(255, 177, 80)).build());
    private final Setting<SettingColor> background = general.add(new ColorSetting.Builder().name("background")
        .description("Panel background color.").defaultValue(new SettingColor(10, 15, 18, 190)).build());

    private final CombatTelemetryStats history = new CombatTelemetryStats();
    private final List<String> lines = new ArrayList<>(6);
    private ClientPacketListener connection;
    private int ping = -1, ticksUntilSample, lowestArmor = -1, equipped, totems;
    private float cooldown;
    private String horizontalSpeed = "0.0";
    private String motion = "Unknown", blocking = "Unknown";

    public PvpTelemetryHud() {
        super(INFO);
        setSize(160, 80);
    }

    @Override
    public void tick(HudRenderer renderer) {
        if (mc.player == null || mc.level == null || mc.getConnection() == null) {
            connection = null;
            history.clear();
            ping = -1;
            ticksUntilSample = 0;
            return;
        }
        if (connection != mc.getConnection()) {
            connection = mc.getConnection();
            history.clear();
            ping = -1;
            ticksUntilSample = 0;
        }
        if (ticksUntilSample-- <= 0) {
            ticksUntilSample = 19;
            PlayerInfo info = connection.getPlayerInfo(mc.player.getUUID());
            ping = mc.isLocalServer() || info == null ? -1 : info.getLatency();
            if (ping < 0) history.clear();
            else history.addPing(ping);
        }

        cooldown = CombatTelemetryStats.cooldown(mc.player.getAttackStrengthScale(0));
        var velocity = mc.player.getDeltaMovement();
        horizontalSpeed = String.format(java.util.Locale.ROOT, "%.1f", Math.hypot(velocity.x, velocity.z) * 20);
        motion = mc.player.onGround() ? "grounded" : mc.player.getDeltaMovement().y < -0.001 ? "falling"
            : mc.player.getDeltaMovement().y > 0.001 ? "rising" : "airborne";
        blocking = mc.player.isBlocking() ? "yes" : "no";
        equipped = 0;
        lowestArmor = -1;
        for (EquipmentSlot slot : ARMOR) {
            ItemStack stack = mc.player.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            equipped++;
            if (!stack.isDamageableItem()) continue;
            int durability = CombatTelemetryStats.durabilityPercent(stack.getDamageValue(), stack.getMaxDamage());
            if (durability >= 0 && (lowestArmor < 0 || durability < lowestArmor)) lowestArmor = durability;
        }
        totems = 0;
        var inventory = mc.player.getInventory();
        for (int i = 0; i < Math.min(36, inventory.getContainerSize()); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(Items.TOTEM_OF_UNDYING)) totems += stack.getCount();
        }
        ItemStack offhand = mc.player.getOffhandItem();
        if (offhand.is(Items.TOTEM_OF_UNDYING)) totems += offhand.getCount();
    }

    @Override
    public void render(HudRenderer renderer) {
        boolean preview = mc.player == null && isInEditor();
        float displayedCooldown = preview ? 0.72f : cooldown;
        lines.clear();
        lines.add("Cooldown (client) " + Math.round(displayedCooldown * 100) + "%");
        if (showPing.get()) {
            if (preview) lines.add("Ping (reported) 65ms · range 12ms / 8");
            else if (ping < 0) lines.add("Ping (reported) unavailable");
            else lines.add("Ping (reported) " + ping + "ms" + (history.count() < 2 ? "" : " · range " + history.range() + "ms / " + history.count()));
        }
        if (showMotion.get()) {
            lines.add("Motion " + (preview ? "falling" : motion) + " · blocking " + (preview ? "no" : blocking));
            lines.add("Horizontal velocity " + (preview ? "3.2" : horizontalSpeed) + " b/s");
        }
        if (showArmor.get()) {
            String durability = preview ? "38%" : lowestArmor < 0 ? "n/a" : lowestArmor + "%";
            lines.add("Armor " + durability + " · " + (preview ? 4 : equipped) + "/4" + (!preview && lowestArmor >= 0 && lowestArmor <= armorWarning.get() ? " LOW" : ""));
        }
        if (showTotems.get()) lines.add("Totems (inventory) " + (preview ? 3 : totems) + (!preview && totems <= totemWarning.get() ? " LOW" : ""));

        double textScale = Hud.get().getTextScale();
        double lineHeight = renderer.textHeight(true, textScale);
        double width = 120 * textScale;
        for (String line : lines) width = Math.max(width, renderer.textWidth(line, true, textScale));
        double padding = 4 * textScale, barHeight = 4 * textScale;
        double panelWidth = width + padding * 2;
        double panelHeight = lines.size() * lineHeight + padding * 3 + barHeight;
        setSize(panelWidth, panelHeight);
        renderer.quad(x, y, panelWidth, panelHeight, background.get());
        double barY = y + padding + lineHeight;
        renderer.quad(x + padding, barY, width, barHeight, TRACK);
        if (displayedCooldown > 0) renderer.quad(x + padding, barY, width * displayedCooldown, barHeight, accent.get());
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            Color color = line.endsWith(" LOW") ? warningColor.get() : textColor.get();
            double lineY = y + padding + i * lineHeight + (i > 0 ? barHeight + padding : 0);
            renderer.text(line, x + padding, lineY, color, true, textScale);
        }
    }
}
