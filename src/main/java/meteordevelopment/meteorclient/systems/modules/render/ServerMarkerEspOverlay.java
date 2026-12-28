/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import meteordevelopment.markers.ServerMarkerPayload;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.renderer.Renderer2D;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.utils.render.NametagUtils;
import meteordevelopment.meteorclient.utils.render.WorldMarkerHudSpace;
import meteordevelopment.meteorclient.utils.render.WorldMarkerLabel;
import meteordevelopment.meteorclient.utils.render.WorldMarkerLabelLayout;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector2d;
import org.joml.Vector3d;
import org.jspecify.annotations.Nullable;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static meteordevelopment.meteorclient.MeteorClient.mc;

/** Presentation only: the position comes from the server marker, even outside loaded terrain. */
final class ServerMarkerEspOverlay {
    private static final Color ACCENT = new Color(92, 226, 196);
    private static final Color ARROW_BACKGROUND = new Color(10, 19, 25, 235);
    private static final int ARROW_RADIUS = 10;
    private final Vector3d projected = new Vector3d();
    private final Vector3d labelPos = new Vector3d();
    private final Vector2d arrow = new Vector2d();
    private final Vector2d direction = new Vector2d();
    private final WorldMarkerLabel.CondensedBatch labels = new WorldMarkerLabel.CondensedBatch();
    private final WorldMarkerLabelLayout layout = new WorldMarkerLabelLayout();

    void drawWorld(Render3DEvent event, ServerMarkerPayload.Marker marker) {
        var pos = marker.pos();
        event.renderer.box(new AABB(pos).inflate(0.08), ACCENT, ACCENT, ShapeMode.Lines, 0);
        event.renderer.line(pos.getX() + 0.5, pos.getY() + 1.08, pos.getZ() + 0.5,
            pos.getX() + 0.5, pos.getY() + 2.5, pos.getZ() + 0.5, ACCENT);
    }

    void drawHud(Render2DEvent event, ServerMarkerPayload.Marker marker, Vec3 playerPos,
                 @Nullable BiConsumer<Vector2d, Vector2d> avoidHotbar, Consumer<WorldMarkerLabelLayout> reserveEspPanels,
                 boolean labelBackground) {
        var pos = marker.pos();
        double x = pos.getX() + 0.5, y = pos.getY() + 1.3, z = pos.getZ() + 0.5;
        boolean onProjection = NametagUtils.projectHudPoint(x, y, z, projected);
        boolean atEdge = NametagUtils.to2DPointEdge(onProjection, projected, x, y, z, 20, arrow, direction);
        if (!onProjection && !atEdge) return;

        double scale = mc.getWindow().calculateScale(1, false);
        if (atEdge) {
            if (avoidHotbar != null) avoidHotbar.accept(arrow, direction);
            labelPos.set((arrow.x - direction.x * 18) * scale, (arrow.y - direction.y * 18) * scale, 0);
        } else {
            labelPos.set(projected.x * scale, projected.y * scale, 0);
        }

        long distance = Math.round(playerPos.distanceTo(Vec3.atCenterOf(pos)));
        String suffix = " · " + distance + " m";
        layout.clear();
        WorldMarkerHudSpace.reserve(layout, event.graphics);
        reserveEspPanels.accept(layout);
        if (atEdge) {
            layout.reserve((arrow.x - ARROW_RADIUS) * scale, (arrow.y - ARROW_RADIUS) * scale,
                2 * ARROW_RADIUS * scale, 2 * ARROW_RADIUS * scale);
        }
        labels.begin(event.graphics, true, false, labelBackground);
        labels.add(labelPos, "Server: " + marker.label() + suffix, "Server waypoint" + suffix, ACCENT, layout, true);
        labels.end(event.graphics);
        if (atEdge) {
            Renderer2D.COLOR.begin();
            Renderer2D.COLOR.quad(arrow.x - ARROW_RADIUS, arrow.y - ARROW_RADIUS,
                2 * ARROW_RADIUS, 2 * ARROW_RADIUS, ARROW_BACKGROUND);
            // Match the UI quad winding: the colored pipeline culls opposite-facing triangles.
            double vx = direction.x, vy = direction.y;
            Renderer2D.COLOR.triangle(arrow.x + vx * 7, arrow.y + vy * 7,
                arrow.x - vx * 4 + vy * 5, arrow.y - vy * 4 - vx * 5,
                arrow.x - vx * 4 - vy * 5, arrow.y - vy * 4 + vx * 5, ACCENT);
            Renderer2D.COLOR.render();
        }
    }
}
