/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.render;

import org.joml.Vector2d;

import java.util.Random;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class ESPUtilityHudTest {
    public static void main(String[] args) {
        rangeAndHeight();
        lowestDisplayedPlayer();
        lowestPlayerKeepsRadarSlot();
        liveLabelPriority();
        liveLabelDetail();
        automaticLabelDensity();
        cardinalHeadings();
        rotationPreservesRadius();
        radarGeometryFitsItsPanel();
        healthAndHeightText();
        focusFrameKeepsRealCorners();
        focusFrameHandlesClippingAndExtremeScales();
    }

    private static void rangeAndHeight() {
        check(ESP.withinDistance(1_000_000, 0), "Zero disables the label range limit");
        check(ESP.withinDistance(256, 16), "Right on the render boundary is inside");
        check(!ESP.withinDistance(256.01, 16), "Anything past the render boundary is out");
        check(!ESP.withinDistance(-1, 0), "Negative distances must not reach the layout");
        check(!ESP.withinDistance(Double.NaN, 0), "NaN must not reach the layout even in unlimited mode");
        check(ESP.radarIncludes(256, -8, 16, 8), "The lower edge of the radar height band is included");
        check(!ESP.radarIncludes(256, 8.01, 16, 8), "Height is a separate filter from horizontal range");
        check(ESP.radarIncludes(1, 400, 16, 0), "Zero height setting includes every finite elevation");
        check(!ESP.radarIncludes(1, Double.POSITIVE_INFINITY, 16, 0), "Invalid altitude is rejected");
        check(ESP.radarIncludes(512 * 512, -300, 512, 0), "Extended horizontal range can include an observed deep player");
        check(!ESP.radarIncludes(512 * 512 + 1, -300, 512, 0), "Extended range remains bounded");
    }

    private static void lowestDisplayedPlayer() {
        check(!ESP.radarBelowBetter(-3.9, 2, Double.POSITIVE_INFINITY, Integer.MAX_VALUE),
            "Players less than four blocks below do not produce a depth marker");
        check(ESP.radarBelowBetter(-4, 2, Double.POSITIVE_INFINITY, Integer.MAX_VALUE),
            "The four-block threshold is inclusive");
        check(ESP.radarBelowBetter(-200, 3, -100, 1), "A deeper drawn player replaces the previous one");
        check(!ESP.radarBelowBetter(-80, 1, -100, 3), "A shallower player does not replace a deeper one");
        check(ESP.radarBelowBetter(-100, 1, -100, 2), "Equal depths use entity ID for stability");
        check(!ESP.radarBelowBetter(Double.NaN, 1, -100, 2), "Invalid heights cannot become the lowest player");
    }

    private static void lowestPlayerKeepsRadarSlot() {
        var near = new ESP.RadarPoint(1, UUID.randomUUID(), 4);
        var far = new ESP.RadarPoint(2, UUID.randomUUID(), 100);
        var deep = new ESP.RadarPoint(3, UUID.randomUUID(), 400);
        var points = new ArrayList<>(List.of(near, far));
        ESP.prioritizeRadarDepth(points, deep, 2);
        check(points.equals(List.of(deep, near)), "The deepest player takes a bounded slot from the farthest ordinary dot");
        ESP.prioritizeRadarDepth(points, deep, 2);
        check(points.equals(List.of(deep, near)), "An already selected player is not duplicated or allowed to evict another dot");
        ESP.prioritizeRadarDepth(points, null, 2);
        check(points.equals(List.of(deep, near)), "Missing depth evidence leaves the sample unchanged");
        ESP.prioritizeRadarDepth(points, far, 0);
        check(points.equals(List.of(deep, near)), "A zero-sized sample does not add a dot");
    }

    private static void cardinalHeadings() {
        Vector2d point = new Vector2d();
        ESP.rotateRadar(0, 10, 0, 1, point);
        check(point.x == 0 && point.y == -10, "South is forward at yaw zero");
        ESP.rotateRadar(-10, 0, 1, 0, point);
        check(point.x == 0 && point.y == -10, "West is forward at yaw 90");
        ESP.rotateRadar(-10, 0, 0, 1, point);
        check(point.x == 10 && point.y == 0, "West is right when looking south");
        ESP.rotateRadar(0, -10, 0, -1, point);
        check(point.x == 0 && point.y == -10, "North is forward at yaw 180");
    }

    private static void radarGeometryFitsItsPanel() {
        for (int size = 48; size <= 220; size++) for (int rows = 0; rows <= 2; rows++) {
            var geometry = ESP.radarGeometry(10, 20, size, rows);
            check(geometry.radius() >= 0 && geometry.centerX() - geometry.radius() >= 10
                    && geometry.centerX() + geometry.radius() < 10 + size,
                "radar ring fits horizontally at size " + size);
            check(geometry.centerY() - geometry.radius() >= geometry.plotTop()
                    && geometry.centerY() + geometry.radius() < geometry.footerTop(),
                "radar ring stays between the header and footer at size " + size + " with " + rows + " footer rows");
        }
        var oneRow = ESP.radarGeometry(0, 0, 112, 1);
        var twoRows = ESP.radarGeometry(0, 0, 112, 2);
        check(twoRows.radius() < oneRow.radius() && twoRows.centerY() < oneRow.centerY(),
            "a second footer row reserves space by moving and shrinking the scope");
    }

    private static void liveLabelPriority() {
        int ordinary = ESP.entityLabelPriority(false, false, false);
        int player = ESP.entityLabelPriority(false, false, true);
        int aimed = ESP.entityLabelPriority(false, true, false);
        int pinned = ESP.entityLabelPriority(true, false, false);
        check(player < ordinary, "Player priority still beats ordinary labels");
        check(aimed < player, "The crosshair can prioritize an eligible mob over a player");
        check(pinned < aimed, "Pin priority keeps first pick when aim priority is also on");
        check(ESP.entityLabelPriority(true, true, true) == pinned, "Aimed player pins keep pin priority");
        check(ESP.entityLabelPriority(false, true, true) == aimed, "Aimed players get the same aim priority as aimed mobs");
    }

    private static void liveLabelDetail() {
        var adaptive = ESP.LabelDetail.Adaptive;
        check(ESP.LabelDetail.Full.showsDetails(10000, 0, false, true), "Full mode keeps distant details");
        check(!ESP.LabelDetail.Compact.showsDetails(1, 16, true, false), "Compact mode stays short even on aim or pin");
        check(adaptive.showsDetails(256, 16, false, true), "The detail range is inclusive");
        check(!adaptive.showsDetails(256.01, 16, false, false), "Adaptive mode shortens distant labels");
        check(adaptive.showsDetails(10000, 16, true, true), "An inspected target keeps its details beyond the detail range");
        check(adaptive.showsDetails(10000, 0, true, false), "Zero range still shows details on aim or pin");
        check(!adaptive.showsDetails(0, 0, false, false), "Zero range never expands an uninspected label");
        check(!adaptive.showsDetails(Double.NaN, 16, false, false), "An invalid distance cannot trigger nearby details");
    }

    private static void automaticLabelDensity() {
        var state = new ESP.LabelCrowdState();
        var automatic = ESP.LabelDetail.Automatic;
        check(!state.update(7), "Seven on-screen labels retain full detail in an uncrowded scene");
        check(state.update(8), "Eight on-screen labels enter compact mode");
        check(state.update(6), "The exit buffer avoids switching at the entry threshold");
        check(!automatic.showsDetails(1, 0, false, true), "Ordinary crowded labels are compact");
        check(automatic.showsDetails(1, 0, true, true), "Aimed and pinned targets retain details");
        check(!state.update(5), "Full detail returns after the crowd recedes");
        check(automatic.showsDetails(10000, 0, false, false), "Uncrowded labels retain full detail at any distance");
        check(state.update(8), "A later crowd is detected");
        state.clear();
        check(!state.update(6), "Reset discards the previous world's crowd state");
        check(ESP.labelOnScreen(0, 720, 1280, 720), "Viewport edges are included");
        check(!ESP.labelOnScreen(-1, 20, 1280, 720), "Off-screen labels do not increase density");
        check(!ESP.labelOnScreen(Double.NaN, 0, 1280, 720), "Invalid projections do not increase density");
        check(!ESP.labelOnScreen(0, 0, 0, 720), "An unavailable viewport does not increase density");
    }

    private static void rotationPreservesRadius() {
        Random random = new Random(2026);
        Vector2d point = new Vector2d();
        for (int i = 0; i < 500; i++) {
            double x = random.nextDouble(-256, 256);
            double z = random.nextDouble(-256, 256);
            double angle = random.nextDouble(-Math.PI, Math.PI);
            ESP.rotateRadar(x, z, Math.sin(angle), Math.cos(angle), point);
            check(Math.abs(point.lengthSquared() - x * x - z * z) < 1e-8,
                "Rotating the radar must not change the apparent distance");
        }
    }

    private static void healthAndHeightText() {
        check(ESP.healthFraction(6, 24) == 0.25, "Health uses the observed maximum");
        check(ESP.healthFraction(100, 20) == 1, "No overflow beyond the panel");
        check(ESP.healthFraction(-10, 20) == 0, "Negative health cannot reverse the bar");
        check(ESP.healthFraction(10, 0) == 0 && ESP.healthFraction(Float.NaN, 20) == 0,
            "Missing or invalid observations leave the bar empty");
        check(ESP.heightText(-1).equals("1 block below"), "A lower target is labeled below");
        check(ESP.heightText(0.2).equals("Same height"), "Sub-block motion does not change the height line");
        check(ESP.heightText(2).equals("2 blocks above"), "An elevated target is labeled above");
        check(ESP.heightText(Double.NaN).equals("Height unknown"), "Invalid height is labeled unknown");
    }

    private static void focusFrameKeepsRealCorners() {
        ESP.FocusFrame frame = new ESP.FocusFrame();
        check(frame.place(40, 20, 60, 65, 100, 90), "A visible target can be framed");
        check(frame.corners == 0b1111 && frame.left < 40 && frame.right > 60,
            "The frame leaves breathing room around the projection");
        check(frame.place(-20, 20, 25, 65, 100, 90), "A target entering at the left is still visible");
        check(frame.corners == 0b1010, "Draw only the two real corners on the right");
        check(frame.place(40, 20, 60, 120, 100, 90), "A target past the bottom is still visible");
        check(frame.corners == 0b0011, "Draw only the two real corners on the top");
        check(!frame.place(-30, 20, -5, 65, 100, 90) && frame.corners == 0,
            "Padding cannot keep an offscreen target marked as visible");
    }

    private static void focusFrameHandlesClippingAndExtremeScales() {
        ESP.FocusFrame frame = new ESP.FocusFrame();
        check(frame.place(49.9, 49.9, 50.1, 50.1, 100, 100) && frame.corners == 0b1111
            && frame.right - frame.left >= 22, "Distant targets keep a readable minimum footprint");
        check(frame.place(-50, -30, 1, 85, 100, 100) && frame.corners == 0 && !frame.coversView,
            "A visible sliver uses a fallback cue rather than false corners or an edge arrow");
        check(frame.anchorX >= 7 && frame.anchorY >= 7, "The fallback remains inside the viewport");
        check(frame.place(-1e20, -1e20, 1e20, 1e20, 100, 100) && frame.coversView && frame.corners == 0,
            "A target that encloses the view needs no marker in the crosshair");
        check(!frame.place(0, 0, Double.NaN, 2, 100, 100) && !frame.coversView,
            "A malformed projection cannot reuse the prior result");
        check(!frame.place(1, 1, 10, 10, 12, 100), "Tiny viewports do not have room for safe markers");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
