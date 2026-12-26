/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.themes.meteor;

import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.utils.render.color.Color;

/** Render geometry in the existing menu borders, outside the content and pointer layout. */
public final class TracingBoardTrim {
    private static final int MOSAIC_COLUMNS = 12;
    private final Color faint = new Color();
    private final Color light = new Color();
    private final Color dark = new Color();

    public void workspace(GuiRenderer renderer, double x, double y, double width, double height,
                          double margin, double scale, Color accent) {
        double line = Math.min(margin / 3, Math.max(1, scale));
        double arm = Math.min(width / 4, Math.min(height / 4, 10 * scale));
        if (line <= 0 || arm <= line) return;

        faint.set(accent).a(accent.a / 3);
        renderer.quad(x, y, width, line, faint);
        renderer.quad(x, y + height - line, width, line, faint);
        renderer.quad(x, y + line, line, height - 2 * line, faint);
        renderer.quad(x + width - line, y + line, line, height - 2 * line, faint);
        for (int side = 0; side < 2; side++) {
            double left = side == 0 ? x : x + width - arm;
            double edge = side == 0 ? x : x + width - line;
            renderer.quad(left, y, arm, line, accent);
            renderer.quad(left, y + height - line, arm, line, accent);
            renderer.quad(edge, y + line, line, arm - line, accent);
            renderer.quad(edge, y + height - arm, line, arm - line, accent);
        }
        double tile = Math.min(margin / 3, 2.5 * scale);
        mosaic(renderer, x, y + height - 2 * tile, width, tile, accent);
    }

    public boolean header(GuiRenderer renderer, double x, double y, double width, double height, double scale, Color accent) {
        double tile = Math.min(height / 10, 1.5 * scale);
        if (!fitsMosaic(width, tile)) return false;

        faint.set(accent).a(accent.a / 2);
        renderer.quad(x, y + height - tile, width, tile, faint);
        mosaic(renderer, x, y + height - 2 * tile, width, tile, accent);
        return true;
    }

    public boolean tab(GuiRenderer renderer, double x, double y, double width, double availableHeight, double scale, Color accent) {
        double radius = Math.min(Math.min(availableHeight / 2, width / 12), 2 * scale);
        if (radius < 0.75) return false;

        double centerX = x + width / 2;
        double centerY = y - radius;
        double gap = 2 * radius;
        double ruleWidth = width / 2 - gap;
        double ruleHeight = radius / 2;
        faint.set(accent).a(accent.a * 2 / 3);
        renderer.quad(x, centerY - ruleHeight / 2, ruleWidth, ruleHeight, faint);
        renderer.quad(centerX + gap, centerY - ruleHeight / 2, ruleWidth, ruleHeight, faint);
        renderer.triangle(centerX, centerY - radius, centerX + radius, centerY, centerX, centerY + radius, accent);
        renderer.triangle(centerX, centerY - radius, centerX, centerY + radius, centerX - radius, centerY, accent);
        return true;
    }

    private void mosaic(GuiRenderer renderer, double x, double y, double width, double tile, Color accent) {
        if (!fitsMosaic(width, tile)) return;
        double start = x + (width - MOSAIC_COLUMNS * tile) / 2;
        light.set(accent).a(accent.a * 3 / 4);
        dark.set(accent.r / 6, accent.g / 6, accent.b / 6, accent.a * 9 / 10);
        for (int row = 0; row < 2; row++) {
            for (int column = 0; column < MOSAIC_COLUMNS; column++) {
                renderer.quad(start + column * tile, y + row * tile, tile, tile, (row + column) % 2 == 0 ? light : dark);
            }
        }
    }

    private static boolean fitsMosaic(double width, double tile) {
        // Leave as much room on the rest of the rule as the pattern occupies, and skip subpixel cells.
        return tile >= 0.75 && width >= 2 * MOSAIC_COLUMNS * tile;
    }
}
