/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

public final class ChunkActivityGridTest {
    public static void main(String[] args) {
        var unloaded = ChunkActivityGrid.cell(false, true, false, false, 80, 4);
        check(unloaded.state() == ChunkActivityGrid.State.UNLOADED && !unloaded.storage(), "unloaded chunks discard stale evidence");
        check(ChunkActivityGrid.text(unloaded).equals("?"), "unloaded chunks are visibly unknown");

        var replacement = ChunkActivityGrid.cell(true, false, false, false, 80, 4);
        var pending = ChunkActivityGrid.cell(true, true, true, false, 80, 4);
        var preview = ChunkActivityGrid.cell(true, true, false, true, 80, 4);
        for (var cell : new ChunkActivityGrid.Cell[] {replacement, pending}) {
            check(cell.state() == ChunkActivityGrid.State.SCANNING && !cell.storage(), "incomplete results do not appear final");
            check(ChunkActivityGrid.text(cell).equals("."), "incomplete results show a scan indicator");
        }
        check(preview.state() == ChunkActivityGrid.State.PREVIEW && preview.storage() && preview.score() == 0,
            "a current storage preview is shown without pretending the terrain scan is complete");
        check(ChunkActivityGrid.text(preview).equals("~"), "a preview has its own indicator");
        var missing = ChunkActivityGrid.cell(true, true, true, true, 0, 0);
        check(missing.state() == ChunkActivityGrid.State.SCANNING && !missing.storage(), "an empty preview remains unknown");

        var empty = ChunkActivityGrid.cell(true, true, false, false, 0, 0);
        var clues = ChunkActivityGrid.cell(true, true, false, false, 5, 2);
        check(empty.state() == ChunkActivityGrid.State.COMPLETE && ChunkActivityGrid.text(empty).equals("0"), "a completed zero score is distinct from unknown");
        check(clues.storage() && ChunkActivityGrid.text(clues).equals("5"), "completed storage and score are displayed");
        check(ChunkActivityGrid.text(empty, false).isEmpty(), "quiet mode suppresses only a completed zero score");
        check(ChunkActivityGrid.text(empty, true).equals("0"), "zero scores can be restored");
        check(ChunkActivityGrid.text(unloaded, false).equals("?") && ChunkActivityGrid.text(pending, false).equals(".")
            && ChunkActivityGrid.text(preview, false).equals("~") && ChunkActivityGrid.text(clues, false).equals("5"),
            "quiet mode keeps unknown, scanning, preview and nonzero scores distinct");
        var storageWithoutScore = ChunkActivityGrid.cell(true, true, false, false, 0, 1);
        check(ChunkActivityGrid.text(storageWithoutScore, false).isEmpty() && storageWithoutScore.storage(),
            "hiding zero does not discard a storage indicator");
        check(ChunkActivityGrid.color(empty, 3) != ChunkActivityGrid.color(clues, 3), "threshold changes the completed cell color");
        check(ChunkActivityGrid.color(clues, 6) != ChunkActivityGrid.color(clues, 5), "threshold follows the user's setting");
        check(ChunkActivityGrid.text(ChunkActivityGrid.cell(true, true, false, false, 100, 0)).equals("+"), "large scores fit the grid");
        check(ChunkActivityGrid.text(ChunkActivityGrid.cell(true, true, false, false, -1, 0)).equals("0"), "scores cannot display negative values");
        layoutAndVisibility();
        cameraHeadingAndBadge();
    }

    private static void cameraHeadingAndBadge() {
        float[] yaws = {0, 45, 90, 135, 180, -135, -90, -45};
        String[] directions = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        for (int i = 0; i < yaws.length; i++) {
            check(ChunkActivityGrid.cameraHeading(yaws[i]).equals("View: " + directions[i]),
                "camera heading follows Minecraft yaw " + yaws[i]);
        }
        check(ChunkActivityGrid.cameraHeading(22.49f).equals("View: S")
            && ChunkActivityGrid.cameraHeading(22.5f).equals("View: SW"), "headings change at the halfway angle");
        check(ChunkActivityGrid.cameraHeading(-22.5f).equals("View: S")
            && ChunkActivityGrid.cameraHeading(-22.51f).equals("View: SE"), "negative yaw uses the same boundaries");
        check(ChunkActivityGrid.cameraHeading(360).equals("View: S")
            && ChunkActivityGrid.cameraHeading(-360).equals("View: S"), "full rotations wrap");
        check(ChunkActivityGrid.cameraHeading(Float.NaN).equals("View: ?")
            && ChunkActivityGrid.cameraHeading(Float.POSITIVE_INFINITY).equals("View: ?"), "invalid yaw is unknown");

        var roomy = ChunkActivityGrid.displayLayout(2, false, 90, 90, 40, true, 300, 200, 40);
        check(roomy.compass() && roomy.grid().width() == 146, "header leaves room for the badge");
        var tight = ChunkActivityGrid.displayLayout(2, false, 90, 90, 40, true, 130, 200, 40);
        check(!tight.compass() && tight.grid().width() == 98 && ChunkActivityGrid.fits(tight.grid(), 130, 200, 40),
            "small screens keep the original grid by hiding the badge");
        var disabled = ChunkActivityGrid.displayLayout(2, false, 90, 90, 40, false, 300, 200, 40);
        check(!disabled.compass() && disabled.grid().width() == 98, "disabling the badge keeps the old width");
        check(!ChunkActivityGrid.fits(tight.grid(), 100, 200, 40), "a grid that cannot fit stays hidden");
    }

    private static void layoutAndVisibility() {
        var full = ChunkActivityGrid.layout(4, true, 110);
        check(full.radius() == 4 && full.side() == 9 && full.width() == 134 && full.height() == 156
            && full.gridOffset() == 4, "default nine by nine grid retains its size and position");
        var compact = ChunkActivityGrid.layout(2, true, 110);
        check(compact.side() == 5 && compact.width() == 118 && compact.height() == 108,
            "five by five keeps enough room for its full legend");
        check(compact.gridOffset() + compact.radius() * ChunkActivityGrid.CELL_WIDTH + ChunkActivityGrid.CELL_WIDTH / 2 == compact.width() / 2,
            "the camera chunk stays centered in a text-width panel");
        var smaller = ChunkActivityGrid.layout(2, false, 90);
        check(smaller.width() == 98 && smaller.height() == 80, "hiding the legend reduces the panel height");
        check(ChunkActivityGrid.layout(-5, true, 0).side() == 3 && ChunkActivityGrid.layout(99, true, 0).side() == 9,
            "out of range radius values are clamped");
        check(ChunkInsights.showHudPanels(false, false, true), "panels show while playing");
        check(!ChunkInsights.showHudPanels(false, true, true), "menu option hides both panels");
        check(ChunkInsights.showHudPanels(false, true, false), "the default keeps panels visible in menus");
        check(!ChunkInsights.showHudPanels(true, false, false) && !ChunkInsights.showHudPanels(true, true, true),
            "F1 always hides the panels");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
