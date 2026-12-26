/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import java.util.List;

/** Converts scan state into display cells without interpreting missing data as empty terrain. */
final class ChunkActivityGrid {
    static final int CELL_WIDTH = 14;
    static final int CELL_HEIGHT = 12;
    private static final List<String> VIEW_HEADINGS = List.of(
        "View: S", "View: SW", "View: W", "View: NW",
        "View: N", "View: NE", "View: E", "View: SE"
    );
    enum State { UNLOADED, SCANNING, PREVIEW, COMPLETE }
    record Cell(State state, int score, boolean storage) {}
    record Layout(int radius, int side, int width, int height, int gridOffset) {}
    record DisplayLayout(Layout grid, boolean compass) {}

    static String cameraHeading(float yaw) {
        if (!Float.isFinite(yaw)) return "View: ?";
        double normalized = ((yaw % 360.0) + 360.0) % 360.0;
        return VIEW_HEADINGS.get(((int) Math.floor((normalized + 22.5) / 45.0)) & 7);
    }

    static List<String> viewHeadings() { return VIEW_HEADINGS; }

    /** Fit the grid and its text without shrinking cells or changing chunk coordinates. */
    static Layout layout(int requestedRadius, boolean legend, int contentWidth) {
        int radius = Math.clamp(requestedRadius, 1, 4);
        int side = radius * 2 + 1;
        int cellsWidth = side * CELL_WIDTH;
        int width = Math.max(cellsWidth, Math.max(0, contentWidth)) + 8;
        int height = side * CELL_HEIGHT + (legend ? 48 : 20);
        return new Layout(radius, side, width, height, (width - cellsWidth) / 2);
    }

    /** Hide the badge first when the wider header would not fit the viewport. */
    static DisplayLayout displayLayout(int radius, boolean legend, int contentWidth, int titleWidth,
                                       int badgeWidth, boolean showCompass, int screenWidth, int screenHeight, int bottomInset) {
        Layout normal = layout(radius, legend, contentWidth);
        if (showCompass) {
            Layout withBadge = layout(radius, legend, Math.max(contentWidth, titleWidth + badgeWidth + 8));
            if (fits(withBadge, screenWidth, screenHeight, bottomInset)) return new DisplayLayout(withBadge, true);
        }
        return new DisplayLayout(normal, false);
    }

    static boolean fits(Layout layout, int screenWidth, int screenHeight, int bottomInset) {
        return screenWidth >= layout.width() + 8 && screenHeight >= layout.height() + bottomInset + 8;
    }

    static Cell cell(boolean loaded, boolean current, boolean pending, boolean partial, int score, int storage) {
        if (!loaded) return new Cell(State.UNLOADED, 0, false);
        // Block entities from the current chunk can reveal storage before the terrain scan completes.
        if (current && partial && storage > 0) return new Cell(State.PREVIEW, 0, true);
        if (!current || pending || partial) return new Cell(State.SCANNING, 0, false);
        return new Cell(State.COMPLETE, Math.max(0, score), storage > 0);
    }

    static String text(Cell cell) {
        return switch (cell.state()) {
            case UNLOADED -> "?";
            case SCANNING -> ".";
            case PREVIEW -> "~";
            case COMPLETE -> cell.score() > 99 ? "+" : Integer.toString(cell.score());
        };
    }

    static String text(Cell cell, boolean showZero) {
        return !showZero && cell.state() == State.COMPLETE && cell.score() == 0 ? "" : text(cell);
    }

    static int color(Cell cell, int threshold) {
        return switch (cell.state()) {
            case UNLOADED -> 0xFF272F39;
            case SCANNING -> 0xFF4A5869;
            case PREVIEW -> 0xFF296B78;
            case COMPLETE -> cell.score() == 0 ? 0xFF245361
                : cell.score() < Math.max(1, threshold) ? 0xFF417466 : 0xFF9A6334;
        };
    }
}
