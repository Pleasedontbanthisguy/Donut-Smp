/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.themes.meteor.widgets;

import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.themes.meteor.MeteorWidget;
import meteordevelopment.meteorclient.gui.widgets.WTooltip;
import meteordevelopment.meteorclient.renderer.text.VanillaTextRenderer;
import meteordevelopment.meteorclient.utils.render.color.Color;

public class WMeteorTooltip extends WTooltip implements MeteorWidget {
    private final Color readableBackground = new Color();

    public WMeteorTooltip(String text) {
        super(text);
    }

    @Override
    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        // Tooltips often cover other text, so keep the theme color but give it a solid backing.
        readableBackground.set(theme().backgroundColor.get());
        readableBackground.a(255);
        if (theme.textRenderer() instanceof VanillaTextRenderer) {
            renderer.fill(this, readableBackground);
        } else {
            renderer.quad(this, readableBackground);
        }
    }
}
