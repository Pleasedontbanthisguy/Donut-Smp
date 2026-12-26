/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.themes.meteor.widgets;

import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.themes.meteor.MeteorWidget;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WWindow;
import meteordevelopment.meteorclient.gui.widgets.pressable.WTriangle;
import meteordevelopment.meteorclient.utils.render.color.Color;

public class WMeteorWindow extends WWindow implements MeteorWidget {
    private String compactDetail = "";

    public WMeteorWindow(WWidget icon, String title) {
        super(icon, title);
    }

    public void setCompactDetail(String detail) {
        compactDetail = detail;
    }

    @Override
    protected WHeader header(WWidget icon) {
        return new WMeteorHeader(icon);
    }

    @Override
    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        if (!expanded && animProgress <= 0) return;

        double bodyHeight = height - header.height;
        if (bodyHeight <= 0) return;

        double bodyTop = y + header.height;
        double border = Math.min(Math.max(1, Math.round(theme.scale(1))), Math.min(width / 2, bodyHeight));
        Color outline = theme().outlineColor.get();
        renderer.quad(x, bodyTop, border, bodyHeight, outline);
        renderer.quad(x + width - border, bodyTop, border, bodyHeight, outline);
        renderer.quad(x + border, bodyTop + bodyHeight - border, width - 2 * border, border, outline);
        Color background = compactHeader && theme().usesV3Panels() ? theme().v3BackgroundColor.get() : theme().backgroundColor.get();
        renderer.quad(x + border, bodyTop, width - 2 * border, bodyHeight - border, background);
    }

    private class WMeteorHeader extends WHeader {
        private final Color top = new Color();
        private final Color bottom = new Color();
        private final Color trim = new Color();

        public WMeteorHeader(WWidget icon) {
            super(icon);
        }

        @Override
        protected WTriangle createToggle() {
            if (!compactHeader || !theme().usesV3Panels()) return super.createToggle();
            return new WTriangle() {
                @Override
                protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
                    double unit = Math.max(1, theme.scale(1));
                    double cx = x + width / 2, cy = y + height / 2;
                    Color color = theme().textColor.get();
                    renderer.quad(cx - 3 * unit, cy - unit / 2, 6 * unit, unit, color);
                    if (!expanded) renderer.quad(cx - unit / 2, cy - 3 * unit, unit, 6 * unit, color);
                }
            };
        }

        @Override
        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            if (compactHeader && theme().usesV3Panels()) {
                renderer.quad(x, y, width, height, theme().v3AccentColor.get());
                if (theme().usesTracingBoard()) {
                    theme().tracingBoardTrim.header(renderer, x, y, width, height, theme.scale(1), theme().favoriteColor.get());
                }
                drawCompactDetail(renderer);
                return;
            }
            Color background = theme().backgroundColor.get();
            top.set(background.r / 2, background.g / 2, background.b / 2, background.a);
            bottom.set(background.r * 3 / 4, background.g * 3 / 4, background.b * 3 / 4, background.a);
            renderer.quad(x, y, width, height, top, top, bottom, bottom);
            Color gold = theme().favoriteColor.get();
            boolean ornamented = theme().usesTracingBoard()
                && theme().tracingBoardTrim.header(renderer, x, y, width, height, theme.scale(1), gold);
            if (compactHeader) {
                if (!ornamented) {
                    Color accent = theme().accentColor.get();
                    trim.set(accent.r, accent.g, accent.b, accent.a * 3 / 4);
                    renderer.quad(x, y + height - theme.scale(1), width, theme.scale(1), trim);
                }
                drawCompactDetail(renderer);
                return;
            }
            renderer.quad(x, y, width, theme.scale(1), theme().accentColor.get());
            trim.set(gold.r, gold.g, gold.b, gold.a * 2 / 3);
            if (!ornamented) renderer.quad(x, y + height - theme.scale(1), width, theme.scale(1), trim);
            if (!compactHeader && icon == null && beforeHeaderInit == null && width > theme.scale(60)) {
                double centerX = x + theme.scale(7);
                double centerY = y + height / 2;
                double radius = theme.scale(2);
                renderer.triangle(centerX, centerY - radius, centerX + radius, centerY, centerX, centerY + radius, trim);
                renderer.triangle(centerX, centerY - radius, centerX, centerY + radius, centerX - radius, centerY, trim);
            }
        }

        private void drawCompactDetail(GuiRenderer renderer) {
            if (compactDetail.isEmpty()) return;
            double detailWidth = theme.textWidth(compactDetail);
            double controls = theme.scale(16);
            double titleEnd = theme.textWidth(title) + theme.scale(beforeHeaderInit == null ? 8 : 28);
            double start = width - controls - detailWidth;
            // Decorative detail must never push the title or expand the draggable panel.
            if (start >= titleEnd) {
                renderer.text(compactDetail, x + start, y + (height - theme.textHeight()) / 2,
                    theme().usesV3Panels() ? theme().textColor.get() : theme().textSecondaryColor.get(), false);
            }
        }
    }
}
