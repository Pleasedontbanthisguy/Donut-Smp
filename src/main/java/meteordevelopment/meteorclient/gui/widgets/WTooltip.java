/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.widgets;

import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;
import meteordevelopment.meteorclient.renderer.text.TextRenderer;

import static meteordevelopment.meteorclient.utils.Utils.getWindowWidth;

public abstract class WTooltip extends WContainer implements WRoot {
    private boolean valid;

    protected String text;

    public WTooltip(String text) {
        this.text = text;
    }

    @Override
    public void init() {
        double available = Math.max(1, getWindowWidth() - theme.scale(8));
        add(theme.label(text, Math.min(300, available / theme.scale(1)))).pad(4);
    }

    @Override
    public void invalidate() {
        valid = false;
    }

    @Override
    public void calculateSize() {
        TextRenderer textRenderer = theme.textRenderer();
        boolean measuring = !textRenderer.isBuilding();
        if (measuring) textRenderer.begin(null, 1, true, false);
        try {
            super.calculateSize();
        } finally {
            if (measuring) textRenderer.end();
        }
    }

    @Override
    public boolean render(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        // Use drawing metrics for line spacing as well as measurement, without opening a GPU mesh.
        TextRenderer textRenderer = theme.textRenderer();
        boolean measuring = !textRenderer.isBuilding();
        if (measuring) textRenderer.begin(null, 1, true, false);
        try {
            if (!valid) {
                calculateSize();
                calculateWidgetPositions();

                valid = true;
            }

            return super.render(renderer, mouseX, mouseY, delta);
        } finally {
            if (measuring) textRenderer.end();
        }
    }
}
