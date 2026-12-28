/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.hud.elements;

/** Geometry for a panel with a heading and a grid of equally sized metric cards. */
record StatusPanelLayout(double width, double height, double cellWidth, double cellHeight,
                         double firstX, double firstY, double gap, int columns) {
    static StatusPanelLayout create(int count, int requestedColumns, double scale, double headerWidth,
                                    double maxTextWidth, double headerHeight, double labelHeight, double valueHeight) {
        double padding = 6 * scale, gap = 4 * scale, inset = 5 * scale;
        int columns = Math.max(1, Math.min(requestedColumns, Math.max(1, count)));
        int rows = (count + columns - 1) / columns;
        double cellWidth = Math.max(72 * scale, maxTextWidth + inset * 2);
        double cellHeight = inset * 2 + labelHeight + 2 * scale + valueHeight;
        double gridWidth = count == 0 ? 0 : columns * cellWidth + (columns - 1) * gap;
        double gridHeight = rows == 0 ? 0 : gap + rows * cellHeight + (rows - 1) * gap;
        return new StatusPanelLayout(Math.max(headerWidth, gridWidth) + padding * 2,
            padding * 2 + headerHeight + gridHeight, cellWidth, cellHeight,
            padding, padding + headerHeight + gap, gap, columns);
    }

    double cellX(int index) { return firstX + index % columns * (cellWidth + gap); }
    double cellY(int index) { return firstY + index / columns * (cellHeight + gap); }
}
