/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.utils.render;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Places projected labels without changing or suppressing their world markers. */
public final class WorldMarkerLabelLayout {
    private static final double GAP = 3;
    private static final double CELL_SIZE = 32;
    private static final int MAX_REUSABLE_BUCKETS = 1024;
    private static final int MAX_CELLS_PER_RECTANGLE = 512;
    private final Long2ObjectOpenHashMap<IntArrayList> cells = new Long2ObjectOpenHashMap<>();
    private final List<IntArrayList> buckets = new ArrayList<>();
    private final List<Rect> rectangles = new ArrayList<>();
    private final IntArrayList lastQuery = new IntArrayList();
    private final IntArrayList largeRectangles = new IntArrayList();
    private int bucketsUsed;
    private int query;

    public record Rect(double left, double top, double width, double height) {
        public double right() { return left + width; }
        public double bottom() { return top + height; }
        boolean overlaps(Rect other) {
            return left < other.right() + GAP && right() + GAP > other.left
                && top < other.bottom() + GAP && bottom() + GAP > other.top;
        }
    }

    public void clear() {
        cells.clear();
        rectangles.clear();
        lastQuery.clear();
        largeRectangles.clear();
        bucketsUsed = 0;
        query = 0;
    }

    /** Reserves an existing HUD rectangle for layouts that avoid overlaps. */
    public void reserve(double left, double top, double width, double height) {
        if (positiveSize(width, height) && Double.isFinite(left) && Double.isFinite(top)
            && Double.isFinite(left + width) && Double.isFinite(top + height)) add(new Rect(left, top, width, height));
    }

    /** Places a label close to its anchor, or leaves it out when that area is crowded. */
    public Rect tryPlaceNear(double anchorX, double anchorY, double width, double height, double screenWidth, double screenHeight, double topInset, double bottomInset) {
        return tryPlaceNear(anchorX, anchorY, width, height, screenWidth, screenHeight, topInset, bottomInset, false);
    }

    /** Optionally also searches just below the anchor when the space above is crowded. */
    public Rect tryPlaceNear(double anchorX, double anchorY, double width, double height, double screenWidth, double screenHeight, double topInset, double bottomInset, boolean allowBelow) {
        if (!validPlacement(anchorX, anchorY, width, height, screenWidth, screenHeight, topInset, bottomInset)
            || width > screenWidth) return null;
        double minTop = Math.max(0, topInset);
        double maxTop = screenHeight - Math.max(0, bottomInset) - height;
        if (maxTop < minTop) return null;
        double left = clamp(anchorX - width / 2, 0, Math.max(0, screenWidth - width));
        double desiredTop = clamp(anchorY - height, minTop, maxTop);
        for (int row = 0; row < 3; row++) {
            double top = desiredTop - row * (height + GAP);
            if (top < minTop) break;
            if (nextTop(left, top, width, height, true) == top) {
                return add(new Rect(left, top, width, height));
            }
        }

        // When a HUD edge clips only part of a label, a small sideways move can
        // keep it visible. Bound both the search and the distance from its marker.
        double maxShift = Math.min(width / 2, Math.min(48, height * 2));
        double maxLeft = screenWidth - width;
        for (int step = 1; step <= 2; step++) {
            double shift = maxShift * step / 2;
            for (int direction = -1; direction <= 1; direction += 2) {
                double shiftedLeft = clamp(left + direction * shift, 0, maxLeft);
                if (shiftedLeft == left) continue;
                for (int row = 0; row < 3; row++) {
                    double top = desiredTop - row * (height + GAP);
                    if (top < minTop) break;
                    if (nextTop(shiftedLeft, top, width, height, true) == top) {
                        return add(new Rect(shiftedLeft, top, width, height));
                    }
                }
            }
        }
        if (allowBelow) {
            for (int step = 0; step <= 2; step++) {
                double shift = maxShift * step / 2;
                for (int direction = -1; direction <= 1; direction += 2) {
                    if (step == 0 && direction == 1) continue;
                    double shiftedLeft = clamp(left + direction * shift, 0, maxLeft);
                    for (int row = 1; row <= 3; row++) {
                        double top = desiredTop + row * (height + GAP);
                        if (top > maxTop) break;
                        if (nextTop(shiftedLeft, top, width, height, true) == top) {
                            return add(new Rect(shiftedLeft, top, width, height));
                        }
                    }
                }
            }
        }
        return null;
    }

    public Rect place(double anchorX, double anchorY, double width, double height, double screenWidth, double screenHeight, double topInset, double bottomInset) {
        if (!validPlacement(anchorX, anchorY, width, height, screenWidth, screenHeight, topInset, bottomInset)) return null;
        double minTop = Math.min(Math.max(0, topInset), Math.max(0, screenHeight - height));
        double maxTop = Math.max(minTop, screenHeight - Math.max(0, bottomInset) - height);
        double maxLeft = Math.max(0, screenWidth - width);
        double desiredLeft = clamp(anchorX - width / 2, 0, maxLeft);
        double desiredTop = clamp(anchorY - height, minTop, maxTop);
        double stride = Math.max(1, width + GAP);
        int columns = (int) Math.min(32, Math.ceil(screenWidth / stride) + 1);
        for (int i = 0; i <= columns * 2; i++) {
            int shift = (i + 1) / 2 * (i % 2 == 0 ? 1 : -1);
            double left = clamp(desiredLeft + shift * stride, 0, maxLeft);
            if (i > 0 && (left == desiredLeft || (shift > 0 && left == 0) || (shift < 0 && left == maxLeft))) continue;
            double top = desiredTop;
            while (top >= minTop) {
                double nextTop = nextTop(left, top, width, height, false);
                if (nextTop == top) return add(new Rect(left, top, width, height));
                top = nextTop;
            }
        }
        // A saturated screen cannot fit every label. Keep the label and its marker visible.
        return add(new Rect(desiredLeft, desiredTop, width, height));
    }

    private double nextTop(double left, double top, double width, double height, boolean stopAtFirst) {
        if (rectangles.isEmpty()) return top;
        double right = left + width, bottom = top + height;
        int minX = cell(left - GAP), maxX = cell(right + GAP), minY = cell(top - GAP), maxY = cell(bottom + GAP);
        if (!canIndex(minX, maxX, minY, maxY)) {
            // Checking each rectangle once is cheaper than expanding a huge grid query.
            double next = top;
            for (int id = 0; id < rectangles.size(); id++) {
                next = Math.min(next, nextAgainst(id, left, right, top, bottom, height));
                if (stopAtFirst && next < top) break;
            }
            return next;
        }

        double next = top;
        for (int i = 0; i < largeRectangles.size(); i++) {
            next = Math.min(next, nextAgainst(largeRectangles.getInt(i), left, right, top, bottom, height));
            if (stopAtFirst && next < top) return next;
        }

        if (++query == 0) {
            Arrays.fill(lastQuery.elements(), 0, lastQuery.size(), 0);
            query = 1;
        }

        for (long x = minX; x <= maxX; x++) {
            for (long y = minY; y <= maxY; y++) {
                IntArrayList bucket = cells.get(key((int) x, (int) y));
                if (bucket == null) continue;
                for (int i = 0; i < bucket.size(); i++) {
                    int id = bucket.getInt(i);
                    // Wide labels span multiple cells. Check each rectangle once per candidate.
                    if (lastQuery.getInt(id) == query) continue;
                    lastQuery.set(id, query);
                    next = Math.min(next, nextAgainst(id, left, right, top, bottom, height));
                    if (stopAtFirst && next < top) return next;
                }
            }
        }
        return next;
    }

    private double nextAgainst(int id, double left, double right, double top, double bottom, double height) {
        Rect existing = rectangles.get(id);
        return left < existing.right() + GAP && right + GAP > existing.left
            && top < existing.bottom() + GAP && bottom + GAP > existing.top
            ? existing.top - height - GAP : top;
    }

    private Rect add(Rect rect) {
        int id = rectangles.size();
        rectangles.add(rect);
        lastQuery.add(0);
        int minX = cell(rect.left), maxX = cell(rect.right()), minY = cell(rect.top), maxY = cell(rect.bottom());
        if (!canIndex(minX, maxX, minY, maxY)) {
            largeRectangles.add(id);
            return rect;
        }
        for (long x = minX; x <= maxX; x++) {
            for (long y = minY; y <= maxY; y++) {
                long key = key((int) x, (int) y);
                IntArrayList bucket = cells.get(key);
                if (bucket == null) {
                    bucket = takeBucket();
                    cells.put(key, bucket);
                }
                bucket.add(id);
            }
        }
        return rect;
    }

    private IntArrayList takeBucket() {
        if (bucketsUsed == MAX_REUSABLE_BUCKETS) return new IntArrayList(4);
        if (bucketsUsed == buckets.size()) buckets.add(new IntArrayList(4));
        IntArrayList bucket = buckets.get(bucketsUsed++);
        bucket.clear();
        return bucket;
    }

    private static int cell(double coordinate) { return (int) Math.floor(coordinate / CELL_SIZE); }
    private static long key(int x, int y) { return ((long) x << 32) | (y & 0xffffffffL); }

    private static boolean canIndex(int minX, int maxX, int minY, int maxY) {
        long columns = (long) maxX - minX + 1;
        long rows = (long) maxY - minY + 1;
        return columns <= MAX_CELLS_PER_RECTANGLE && rows <= MAX_CELLS_PER_RECTANGLE / columns;
    }

    private static boolean positiveSize(double width, double height) {
        return width > 0 && height > 0 && Double.isFinite(width) && Double.isFinite(height);
    }

    private static boolean validPlacement(double x, double y, double width, double height, double screenWidth, double screenHeight, double topInset, double bottomInset) {
        return positiveSize(width, height) && positiveSize(screenWidth, screenHeight)
            && Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(topInset) && Double.isFinite(bottomInset);
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(value, max));
    }
}
