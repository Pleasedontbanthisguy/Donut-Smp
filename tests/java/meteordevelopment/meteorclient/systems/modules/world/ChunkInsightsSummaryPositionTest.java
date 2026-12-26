/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

public final class ChunkInsightsSummaryPositionTest {
    public static void main(String[] args) {
        check(ChunkInsights.SummaryCorner.TopLeft, 4, 5, 4, 5);
        check(ChunkInsights.SummaryCorner.TopRight, 4, 5, 116, 5);
        check(ChunkInsights.SummaryCorner.BottomLeft, 4, 5, 4, 55);
        check(ChunkInsights.SummaryCorner.BottomRight, 4, 5, 116, 55);
        check(ChunkInsights.SummaryCorner.TopRight, 500, 500, 0, 60);
        check(ChunkInsights.SummaryCorner.BottomRight, -1, -1, 120, 60);
        var small = ChunkInsights.summaryPosition(ChunkInsights.SummaryCorner.BottomRight, 4, 4, 10, 10, 80, 40);
        if (small.x() != 0 || small.y() != 0) throw new AssertionError("oversized panels must start within the viewport");
        checkGridLayout();
    }

    private static void checkGridLayout() {
        var noSummary = ChunkInsights.gridPosition(4, 90, 400, 300, 134, 156, 40, null, 0, 0);
        if (!noSummary.equals(new ChunkInsights.SummaryPosition(4, 90))) throw new AssertionError("preserve the requested position without a summary");

        var summary = new ChunkInsights.SummaryPosition(4, 244);
        var shiftedUp = ChunkInsights.gridPosition(4, 90, 400, 300, 134, 156, 40, summary, 190, 48);
        if (!shiftedUp.equals(new ChunkInsights.SummaryPosition(4, 85))) throw new AssertionError("use the nearest clear position above the summary: " + shiftedUp);

        var compactSummary = new ChunkInsights.SummaryPosition(4, 125);
        var shiftedRight = ChunkInsights.gridPosition(4, 90, 320, 225, 134, 156, 40, compactSummary, 180, 52);
        if (!shiftedRight.equals(new ChunkInsights.SummaryPosition(184, 29))) throw new AssertionError("allow touching edges when the preferred margin does not fit: " + shiftedRight);

        var clamped = ChunkInsights.gridPosition(999, -1, 400, 300, 134, 156, 40, null, 0, 0);
        if (!clamped.equals(new ChunkInsights.SummaryPosition(266, 0))) throw new AssertionError("clamp saved positions to the viewport: " + clamped);

        var impossible = ChunkInsights.gridPosition(4, 90, 200, 225, 134, 156, 40, compactSummary, 180, 52);
        if (!impossible.equals(new ChunkInsights.SummaryPosition(4, 29))) throw new AssertionError("keep the grid visible when there is no clear position: " + impossible);

        var alreadyClear = ChunkInsights.gridPosition(230, 0, 400, 300, 134, 156, 40, summary, 190, 48);
        if (!alreadyClear.equals(new ChunkInsights.SummaryPosition(230, 0))) throw new AssertionError("do not move an unobstructed grid: " + alreadyClear);
    }

    private static void check(ChunkInsights.SummaryCorner corner, int insetX, int insetY, int x, int y) {
        var position = ChunkInsights.summaryPosition(corner, insetX, insetY, 200, 100, 80, 40);
        if (position.x() != x || position.y() != y) throw new AssertionError(corner + ": " + position);
    }
}
