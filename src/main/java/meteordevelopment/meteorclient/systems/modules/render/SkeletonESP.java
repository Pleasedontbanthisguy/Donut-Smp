/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.entity.player.Player;

/** Draws a simplified upright skeleton using the tracked player's body rotation and walking animation. */
public class SkeletonESP extends Module {
    private final SettingGroup general = settings.getDefaultGroup();
    private final Setting<Boolean> invisible = general.add(new BoolSetting.Builder().name("invisible")
        .description("Include tracked invisible players.").defaultValue(true).build());
    private final Setting<SettingColor> color = general.add(new ColorSetting.Builder().name("color")
        .description("Skeleton line color.").defaultValue(new SettingColor(255, 255, 255, 220)).build());
    private final PlayerSkeletonGeometry geometry = new PlayerSkeletonGeometry();

    public SkeletonESP() { super(Categories.Render, "skeleton-esp", "Draws an approximate walking skeleton for tracked players."); }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.level == null) return;
        for (Player player : mc.level.players()) {
            if (player == mc.player || player.isRemoved() || (!invisible.get() && player.isInvisible()) || player.isVisuallySwimming()) continue;
            drawPlayer(event, player, color.get(), geometry, false, 1);
        }
    }

    static void drawPlayer(Render3DEvent event, Player player, Color color, PlayerSkeletonGeometry geometry, boolean joints, double motionScale) {
        if (player.isVisuallySwimming() || color.a == 0) return;
        double x = player.xo + (player.getX() - player.xo) * event.tickDelta;
        double y = player.yo + (player.getY() - player.yo) * event.tickDelta;
        double z = player.zo + (player.getZ() - player.zo) * event.tickDelta;
        double height = player.getBoundingBox().getYsize();
        if (!geometry.set(x, y, z, height, player.getPreciseBodyRotation(event.tickDelta),
            player.walkAnimation.position(event.tickDelta), player.walkAnimation.speed(event.tickDelta), motionScale)) return;
        line(event, geometry.pelvis, geometry.chest, color);
        line(event, geometry.chest, geometry.head, color);
        line(event, geometry.shoulders[0], geometry.shoulders[1], color);
        line(event, geometry.hips[0], geometry.hips[1], color);
        for (int i = 0; i < 2; i++) {
            line(event, geometry.shoulders[i], geometry.hands[i], color);
            line(event, geometry.hips[i], geometry.feet[i], color);
            if (joints) {
                joint(event, geometry.shoulders[i], height * 0.025, color);
                joint(event, geometry.hips[i], height * 0.025, color);
            }
        }
    }

    private static void line(Render3DEvent event, PlayerSkeletonGeometry.Point from, PlayerSkeletonGeometry.Point to, Color color) {
        event.renderer.line(from.x, from.y, from.z, to.x, to.y, to.z, color);
    }

    private static void joint(Render3DEvent event, PlayerSkeletonGeometry.Point p, double radius, Color color) {
        event.renderer.line(p.x - radius, p.y, p.z, p.x + radius, p.y, p.z, color);
        event.renderer.line(p.x, p.y, p.z - radius, p.x, p.y, p.z + radius, color);
    }
}
