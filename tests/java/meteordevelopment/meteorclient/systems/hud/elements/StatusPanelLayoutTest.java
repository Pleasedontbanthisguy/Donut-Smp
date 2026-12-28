/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.hud.elements;

public final class StatusPanelLayoutTest {
    public static void main(String[] args) {
        var grid = StatusPanelLayout.create(5, 2, 1, 70, 95, 10, 9, 12);
        check(grid.columns() == 2 && grid.cellWidth() >= 105, "long values fit within card padding");
        for (int i = 0; i < 5; i++) {
            check(grid.cellX(i) >= 0 && grid.cellX(i) + grid.cellWidth() <= grid.width(), "card fits horizontally");
            check(grid.cellY(i) >= 0 && grid.cellY(i) + grid.cellHeight() <= grid.height(), "card fits vertically");
        }
        check(grid.cellY(2) > grid.cellY(0) && grid.cellX(1) > grid.cellX(0), "cards advance by rows and columns");
        var empty = StatusPanelLayout.create(0, 3, 1, 100, 0, 10, 9, 12);
        check(empty.width() >= 112 && empty.height() == 22, "empty panel fits the heading without blank cards");
        var single = StatusPanelLayout.create(1, 3, 2, 100, 80, 20, 18, 24);
        check(single.columns() == 1 && single.cellX(0) + single.cellWidth() <= single.width(), "single card uses one column at larger scale");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
