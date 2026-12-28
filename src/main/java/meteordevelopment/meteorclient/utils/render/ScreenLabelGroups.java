/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.utils.render;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Groups nearby screen anchors without implying that their world positions are close. */
final class ScreenLabelGroups {
    private final Map<Long, List<Anchor>> cells = new HashMap<>();
    private double radius;

    private record Anchor(double x, double y, String category, int label) {}

    void clear(double radius) {
        cells.clear();
        this.radius = Double.isFinite(radius) && radius > 0 ? radius : 1;
    }

    int find(double x, double y, String category) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || category == null) return -1;
        int cellX = cell(x), cellY = cell(y);
        double best = radius * radius;
        int found = -1;
        for (long dx = -1; dx <= 1; dx++) {
            for (long dy = -1; dy <= 1; dy++) {
                long nx = (long) cellX + dx, ny = (long) cellY + dy;
                if (nx < Integer.MIN_VALUE || nx > Integer.MAX_VALUE || ny < Integer.MIN_VALUE || ny > Integer.MAX_VALUE) continue;
                List<Anchor> anchors = cells.get(key((int) nx, (int) ny));
                if (anchors == null) continue;
                for (Anchor anchor : anchors) {
                    if (!category.equals(anchor.category())) continue;
                    double diffX = x - anchor.x(), diffY = y - anchor.y();
                    double distance = diffX * diffX + diffY * diffY;
                    if (distance <= best) {
                        best = distance;
                        found = anchor.label();
                    }
                }
            }
        }
        return found;
    }

    void add(double x, double y, String category, int label) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || category == null) return;
        cells.computeIfAbsent(key(cell(x), cell(y)), _ -> new ArrayList<>()).add(new Anchor(x, y, category, label));
    }

    static String suffix(int additional) {
        if (additional <= 0) return "";
        return additional > 9999 ? " (+9999+ labels)" : " (+" + additional + " labels)";
    }

    private int cell(double value) { return (int) Math.floor(value / radius); }
    private static long key(int x, int y) { return ((long) x << 32) | (y & 0xffffffffL); }
}
