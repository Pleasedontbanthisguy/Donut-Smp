/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.themes.meteor.widgets;

import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.themes.meteor.MeteorWidget;
import meteordevelopment.meteorclient.gui.widgets.WTopBar;
import meteordevelopment.meteorclient.utils.render.color.Color;

public class WMeteorTopBar extends WTopBar implements MeteorWidget {
    @Override
    protected Color getButtonColor(boolean pressed, boolean hovered) {
        return theme().backgroundColor.get(pressed, hovered);
    }

    @Override
    protected Color getNameColor() {
        return theme().textColor.get();
    }

    @Override
    protected Color getCurrentTabColor() {
        return theme().favoriteColor.get();
    }

    @Override
    protected void renderCurrentTab(GuiRenderer renderer, double x, double y, double width, double height, double pad) {
        double inset = Math.min(pad, width / 4);
        if (theme().usesTracingBoard() && theme().tracingBoardTrim.tab(renderer, x + inset, y + height,
            width - 2 * inset, pad, theme.scale(1), getCurrentTabColor())) return;
        super.renderCurrentTab(renderer, x, y, width, height, pad);
    }
}
