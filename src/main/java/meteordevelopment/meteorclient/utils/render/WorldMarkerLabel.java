/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.utils.render;

import meteordevelopment.meteorclient.renderer.Fonts;
import meteordevelopment.meteorclient.renderer.Renderer2D;
import meteordevelopment.meteorclient.renderer.SdfPanelBatch;
import meteordevelopment.meteorclient.renderer.text.TextRenderer;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

import static meteordevelopment.meteorclient.MeteorClient.mc;

/** Draws a legible label just above a projected world point. */
public final class WorldMarkerLabel {
    private static final Color BACKGROUND = new Color();
    private static final Color CONNECTOR = new Color();
    private static final Color TEXT = new Color();
    private static final Color HIGHLIGHT = new Color();
    private static final Color OUTLINE = new Color();

    private WorldMarkerLabel() {}

    /** Batches backgrounds for non-overlapping entity labels in one screen-space pass. */
    public static final class CondensedBatch {
        private final List<Label> labels = new ArrayList<>();
        private final List<Integer> groupedCounts = new ArrayList<>();
        private final ScreenLabelGroups groups = new ScreenLabelGroups();
        private final Vector3d position = new Vector3d();
        private TextRenderer text;
        private SdfPanelBatch panels;
        private boolean highContrast;
        private boolean grouping;
        private boolean background;
        private double groupSuffixWidth;
        private double ellipsisWidth;

        private record Label(String value, Color color, double x, double y, double scale,
                             WorldMarkerLabelLayout.Rect rect, double textWidth, double bottom, double screenHeight, double bottomInset) {}

        public void begin(GuiGraphicsExtractor graphics) {
            begin(graphics, false);
        }

        public void begin(GuiGraphicsExtractor graphics, boolean highContrast) {
            begin(graphics, highContrast, false);
        }

        /** Enables optional screen-space grouping for labels explicitly given a category. */
        public void begin(GuiGraphicsExtractor graphics, boolean highContrast, boolean grouping) {
            begin(graphics, highContrast, grouping, true);
        }

        /** Selects whether the label has a panel or outlined text. */
        public void begin(GuiGraphicsExtractor graphics, boolean highContrast, boolean grouping, boolean background) {
            labels.clear();
            groupedCounts.clear();
            if (grouping || this.grouping) groups.clear(32 * mc.getWindow().getGuiScale());
            this.highContrast = highContrast;
            this.grouping = grouping;
            this.background = background;
            text = highContrast && Fonts.RENDERER != null ? Fonts.RENDERER : TextRenderer.get();
            // Measurement uses the same large font as drawing, without opening a GPU mesh.
            text.begin(graphics, 1, true, true);
            if (grouping) {
                groupSuffixWidth = text.getWidth(" (+9999+ labels)", true);
                ellipsisWidth = text.getWidth("...", true);
            }
        }

        public void add(Vector3d point, String value, Color color, WorldMarkerLabelLayout layout, boolean screenSpace) {
            add(point, value, null, color, layout, screenSpace);
        }

        /** Tries shorter text at the same anchor if the full label cannot be placed. */
        public void add(Vector3d point, String value, String compact, Color color, WorldMarkerLabelLayout layout, boolean screenSpace) {
            add(point, value, compact, color, layout, screenSpace, 1);
        }

        public void add(Vector3d point, String value, String compact, Color color, WorldMarkerLabelLayout layout, boolean screenSpace, double size) {
            addGrouped(point, value, compact, color, layout, screenSpace, size, null);
        }

        /** Combines close projected anchors of the same category, retaining the first label. */
        public void addGrouped(Vector3d point, String value, String compact, Color color, WorldMarkerLabelLayout layout,
                               boolean screenSpace, double size, String category) {
            addGrouped(point, value, compact, color, layout, screenSpace, size, category, false);
        }

        public void addGrouped(Vector3d point, String value, String compact, Color color, WorldMarkerLabelLayout layout,
                               boolean screenSpace, double size, String category, boolean allowBelow) {
            if (color.a == 0) return;
            if (!Double.isFinite(size) || size <= 0) return;
            if (screenSpace) NametagUtils.scale = size;
            else if (!NametagUtils.to2D(point, size, false)) return;
            if (!Double.isFinite(point.x) || !Double.isFinite(point.y)) return;
            double scale = NametagUtils.scale;
            if (!(scale > 0) || !Double.isFinite(scale)) return;

            boolean groupable = grouping && category != null && !screenSpace
                && point.x >= 0 && point.x <= mc.getWindow().getWidth()
                && point.y >= 0 && point.y <= mc.getWindow().getHeight()
                && mc.getWindow().getWidth() / (2 * scale) - 6
                    > groupSuffixWidth + ellipsisWidth;
            if (groupable) {
                int existing = groups.find(point.x, point.y, category);
                if (existing >= 0) {
                    groupedCounts.set(existing, groupedCounts.get(existing) + 1);
                    return;
                }
            }

            boolean added = tryAdd(point, value, color, layout, scale, groupable, allowBelow);
            if (!added && compact != null && !compact.equals(value)) {
                added = tryAdd(point, compact, color, layout, scale, groupable, allowBelow);
            }
            // Reserving room for a count must not hide a label that fit before grouping.
            if (!added && groupable) {
                groupable = false;
                added = tryAdd(point, value, color, layout, scale, false, allowBelow);
                if (!added && compact != null && !compact.equals(value)) {
                    added = tryAdd(point, compact, color, layout, scale, false, allowBelow);
                }
            }
            if (added) {
                if (groupable) groups.add(point.x, point.y, category, labels.size() - 1);
            }
        }

        private boolean tryAdd(Vector3d point, String value, Color color, WorldMarkerLabelLayout layout, double scale, boolean groupable, boolean allowBelow) {
            double reserved = groupable ? groupSuffixWidth : 0;
            FittedLabel fitted = fit(value, text, Math.max(1, mc.getWindow().getWidth() / (2 * scale) - 6 - reserved));
            double width = fitted.width() + reserved, height = text.getHeight(true);
            double left = point.x - (width / 2 + 3) * scale;
            double right = point.x + (width / 2 + 3) * scale;
            double top = point.y - (height + 4) * scale;
            double bottom = point.y - scale;
            double screenWidth = mc.getWindow().getWidth(), screenHeight = mc.getWindow().getHeight();
            if (right < 0 || left > screenWidth || bottom < 0 || top > screenHeight) return false;
            double topInset = 18 * mc.getWindow().getGuiScale(), bottomInset = 40 * mc.getWindow().getGuiScale();
            var rect = layout.tryPlaceNear(point.x, bottom, (width + 6) * scale, (height + 3) * scale,
                screenWidth, screenHeight, topInset, bottomInset, allowBelow);
            if (rect == null) return false;
            labels.add(new Label(fitted.text(), new Color(color), point.x, point.y, scale, rect, fitted.width(), bottom, screenHeight, bottomInset));
            groupedCounts.add(0);
            return true;
        }

        public int size() {
            return labels.size();
        }

        public void end(GuiGraphicsExtractor graphics) {
            end(graphics, false);
        }

        public void end(GuiGraphicsExtractor graphics, boolean rounded) {
            text.end();
            if (labels.isEmpty()) return;
            // This style uses only the regular solid-color batch for its background.
            rounded = rounded && !highContrast && background;
            if (rounded) {
                if (panels == null) panels = new SdfPanelBatch();
                panels.begin();
                for (Label label : labels) {
                    var rect = label.rect();
                    BACKGROUND.set(0, 0, 0, label.color().a * 210 / 255);
                    panels.add(rect.left(), rect.top(), rect.width(), rect.height(), 3 * label.scale(), BACKGROUND);
                }
                panels.draw();
            }

            Renderer2D.COLOR.begin();
            for (Label label : labels) {
                var rect = label.rect();
                Color color = label.color();
                double center = (rect.left() + rect.right()) / 2;
                if (Math.abs(center - label.x()) > 2 * label.scale() || Math.abs(rect.bottom() - label.bottom()) > 2 * label.scale()) {
                    CONNECTOR.set(color.r, color.g, color.b, color.a * 2 / 3);
                    double edge = rect.top() > label.bottom() ? rect.top() : rect.bottom();
                    Renderer2D.COLOR.line(label.x(), Math.min(label.y(), label.screenHeight() - label.bottomInset()), center, edge, CONNECTOR);
                }
                if (rounded) {
                    double inset = Math.min(3 * label.scale(), rect.height() / 2);
                    Renderer2D.COLOR.quad(rect.left(), rect.top() + inset, label.scale(), rect.height() - 2 * inset, color);
                } else if (background) {
                    BACKGROUND.set(0, 0, 0, color.a * 210 / 255);
                    Renderer2D.COLOR.quad(rect.left(), rect.top(), rect.width(), rect.height(), BACKGROUND);
                    if (!highContrast) {
                        HIGHLIGHT.set(255, 255, 255, color.a * 30 / 255);
                        Renderer2D.COLOR.quad(rect.left(), rect.top(), rect.width(), 0.5 * label.scale(), HIGHLIGHT);
                    }
                    Renderer2D.COLOR.quad(rect.left(), rect.top(), label.scale(), rect.height(), color);
                }
            }
            Renderer2D.COLOR.render();

            for (int i = 0; i < labels.size(); i++) {
                Label label = labels.get(i);
                position.set(label.x(), label.y(), 0);
                NametagUtils.scale = label.scale();
                NametagUtils.begin(position, graphics);
                text.beginBig(graphics);
                int additional = groupedCounts.get(i);
                String value = additional == 0 ? label.value() : label.value() + ScreenLabelGroups.suffix(additional);
                double actualWidth = additional == 0 ? label.textWidth() : text.getWidth(value, true);
                double x = centeredTextX(label.rect().left(), label.rect().right(), label.x(), label.scale(), actualWidth);
                double y = (label.rect().top() - label.y()) / label.scale() + 1;
                renderText(text, value, x, y, textColor(label.color(), highContrast), background);
                text.end();
                NametagUtils.end(graphics);
            }
            labels.clear();
        }
    }

    public static void draw(GuiGraphicsExtractor graphics, Vector3d point, String label, Color color, WorldMarkerLabelLayout layout) {
        draw(graphics, point, label, color, layout, true);
    }

    public static void draw(GuiGraphicsExtractor graphics, Vector3d point, String label, Color color, WorldMarkerLabelLayout layout, boolean background) {
        if (color.a == 0 || !NametagUtils.to2D(point, 1, false) || !Double.isFinite(point.x) || !Double.isFinite(point.y)) return;
        double scale = NametagUtils.scale;
        if (!(scale > 0) || !Double.isFinite(scale)) return;

        drawProjected(graphics, point, label, color, layout, scale, false, background);
    }

    /** Keeps the world marker when its label would crowd nearby labels. */
    public static void drawCondensed(GuiGraphicsExtractor graphics, Vector3d point, String label, Color color, WorldMarkerLabelLayout layout) {
        if (color.a == 0 || !NametagUtils.to2D(point, 1, false) || !Double.isFinite(point.x) || !Double.isFinite(point.y)) return;
        double scale = NametagUtils.scale;
        if (!(scale > 0) || !Double.isFinite(scale)) return;
        drawProjected(graphics, point, label, color, layout, scale, true, true);
    }

    /** Draws the same label at an already projected screen point. */
    public static void drawScreen(GuiGraphicsExtractor graphics, Vector3d point, String label, Color color, WorldMarkerLabelLayout layout) {
        drawScreen(graphics, point, label, color, layout, true);
    }

    public static void drawScreen(GuiGraphicsExtractor graphics, Vector3d point, String label, Color color, WorldMarkerLabelLayout layout, boolean background) {
        if (color.a == 0 || !Double.isFinite(point.x) || !Double.isFinite(point.y)) return;
        NametagUtils.scale = 1;
        drawProjected(graphics, point, label, color, layout, 1, false, background);
    }

    /** Places a screen-space label close to its marker without overlapping other labels. */
    public static void drawScreenCondensed(GuiGraphicsExtractor graphics, Vector3d point, String label, Color color, WorldMarkerLabelLayout layout) {
        if (color.a == 0 || !Double.isFinite(point.x) || !Double.isFinite(point.y)) return;
        NametagUtils.scale = 1;
        drawProjected(graphics, point, label, color, layout, 1, true, true);
    }

    private static void drawProjected(GuiGraphicsExtractor graphics, Vector3d point, String label, Color color, WorldMarkerLabelLayout layout, double scale, boolean condensed, boolean background) {

        NametagUtils.begin(point, graphics);
        TextRenderer text = TextRenderer.get();
        text.beginBig(graphics);
        FittedLabel fitted = fit(label, text, Math.max(1, mc.getWindow().getWidth() / (2 * scale) - 6));
        String rendered = fitted.text();
        double width = fitted.width();
        double height = text.getHeight(true);
        double left = point.x - (width / 2 + 3) * scale;
        double right = point.x + (width / 2 + 3) * scale;
        double top = point.y - (height + 4) * scale;
        double bottom = point.y - scale;
        if (right >= 0 && left <= mc.getWindow().getWidth() && bottom >= 0 && top <= mc.getWindow().getHeight()) {
            double screenWidth = mc.getWindow().getWidth(), screenHeight = mc.getWindow().getHeight();
            double topInset = 18 * mc.getWindow().getGuiScale(), bottomInset = 40 * mc.getWindow().getGuiScale();
            var rect = condensed
                ? layout.tryPlaceNear(point.x, bottom, (width + 6) * scale, (height + 3) * scale, screenWidth, screenHeight, topInset, bottomInset)
                : layout.place(point.x, bottom, (width + 6) * scale, (height + 3) * scale, screenWidth, screenHeight, topInset, bottomInset);
            if (rect != null) {
                double drawX = (rect.left() - point.x) / scale;
                double drawY = (rect.top() - point.y) / scale;
                Renderer2D.COLOR.begin();
                double center = (rect.left() + rect.right()) / 2;
                if (Math.abs(center - point.x) > 2 * scale || Math.abs(rect.bottom() - bottom) > 2 * scale) {
                    CONNECTOR.set(color.r, color.g, color.b, color.a * 2 / 3);
                    double anchorY = Math.min(point.y, screenHeight - bottomInset);
                    Renderer2D.COLOR.line(0, (anchorY - point.y) / scale, (center - point.x) / scale, (rect.bottom() - point.y) / scale, CONNECTOR);
                }
                if (background) {
                    BACKGROUND.set(0, 0, 0, color.a * 210 / 255);
                    Renderer2D.COLOR.quad(drawX, drawY, width + 6, height + 3, BACKGROUND);
                    HIGHLIGHT.set(255, 255, 255, color.a * 30 / 255);
                    Renderer2D.COLOR.quad(drawX, drawY, width + 6, 0.5, HIGHLIGHT);
                    Renderer2D.COLOR.quad(drawX, drawY, 1, height + 3, color);
                }
                Renderer2D.COLOR.render();
                renderText(text, rendered, drawX + 3, drawY + 1, textColor(color), background);
            }
        }
        text.end();
        NametagUtils.end(graphics);
    }

    static void renderText(TextRenderer text, String value, double x, double y, Color color, boolean background) {
        if (!background) {
            OUTLINE.set(0, 0, 0, color.a);
            text.render(value, x - 1, y, OUTLINE, false);
            text.render(value, x + 1, y, OUTLINE, false);
            text.render(value, x, y - 1, OUTLINE, false);
            text.render(value, x, y + 1, OUTLINE, false);
        }
        text.render(value, x, y, color, true);
    }

    /** Keep the category accent, but make dark text readable on the label background. */
    static int backgroundAlpha(int markerAlpha, boolean highContrast) {
        return highContrast ? markerAlpha : markerAlpha * 210 / 255;
    }

    static Color textColor(Color color) {
        return textColor(color, false);
    }

    static Color textColor(Color color, boolean highContrast) {
        if (highContrast) return TEXT.set(255, 255, 255, color.a);
        int brightness = color.r * 2126 + color.g * 7152 + color.b * 722;
        return brightness < 150 * 10000 ? TEXT.set(245, 245, 245, color.a) : color;
    }

    record FittedLabel(String text, double width) {}

    static double centeredTextX(double left, double right, double anchorX, double scale, double textWidth) {
        return ((left + right) / 2 - anchorX) / scale - textWidth / 2;
    }

    static FittedLabel fit(String label, TextRenderer text, double width) {
        double originalWidth = text.getWidth(label, true);
        if (originalWidth <= width) return new FittedLabel(label, originalWidth);
        String suffix = "...";
        if (text.getWidth(suffix, true) > width) return new FittedLabel("", text.getWidth("", true));
        int low = 0, high = label.codePointCount(0, label.length());
        while (low < high) {
            int middle = (low + high + 1) / 2;
            String candidate = label.substring(0, label.offsetByCodePoints(0, middle)) + suffix;
            if (text.getWidth(candidate, true) <= width) low = middle;
            else high = middle - 1;
        }
        String rendered = label.substring(0, label.offsetByCodePoints(0, low)) + suffix;
        return new FittedLabel(rendered, text.getWidth(rendered, true));
    }
}
