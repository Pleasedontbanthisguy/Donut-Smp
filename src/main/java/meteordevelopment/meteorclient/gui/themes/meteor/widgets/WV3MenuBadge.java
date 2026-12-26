/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.themes.meteor.widgets;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.themes.meteor.MeteorWidget;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WWindow;
import meteordevelopment.meteorclient.utils.render.color.Color;

import java.util.List;

/** Menu watermark hides itself when a panel is using the same space. */
public final class WV3MenuBadge extends WWidget implements MeteorWidget {
    private static final Color BACKGROUND = new Color(10, 17, 20, 205);
    private static final Color GLYPH = new Color(9, 25, 23, 255);
    private final List<WWindow> windows;
    private final String title = MeteorClient.NAME;
    private final String version = "v " + MeteorClient.VERSION;

    public WV3MenuBadge(List<WWindow> windows) {
        this.windows = windows;
    }

    @Override
    protected void onCalculateSize() {
        double line = theme.textHeight();
        double padding = theme.scale(4);
        height = line * 2 + padding * 3;
        width = line * 2 + padding * 4 + Math.max(theme.textWidth(title), theme.textWidth(version));
    }

    @Override
    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        for (WWindow window : windows) {
            if (x < window.x + window.width && x + width > window.x
                && y < window.y + window.height && y + height > window.y) return;
        }
        double padding = theme.scale(4), line = theme.textHeight(), side = line * 2;
        double markX = x + padding, markY = y + padding, u = side / 7;
        Color accent = theme().v3AccentColor.get();
        renderer.quad(x, y, width - padding, height - padding, BACKGROUND);
        renderer.quad(x, y, width - padding, theme.scale(1), accent);
        renderer.quad(markX, markY, side, side, accent);
        renderer.quad(markX + 2 * u, markY + u, u, 5 * u, GLYPH);
        renderer.quad(markX + 3 * u, markY + u, 2 * u, u, GLYPH);
        renderer.quad(markX + 5 * u, markY + 2 * u, u, u, GLYPH);
        renderer.quad(markX + 3 * u, markY + 3 * u, 2 * u, u, GLYPH);
        double textX = markX + side + padding;
        renderer.text(title, textX, markY, theme().textColor.get(), false);
        renderer.text(version, textX, markY + line, accent, false);
    }
}
