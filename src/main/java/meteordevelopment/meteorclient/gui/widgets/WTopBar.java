/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.widgets;

import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.tabs.Tab;
import meteordevelopment.meteorclient.gui.tabs.TabScreen;
import meteordevelopment.meteorclient.gui.tabs.Tabs;
import meteordevelopment.meteorclient.gui.widgets.containers.WHorizontalList;
import meteordevelopment.meteorclient.gui.widgets.pressable.WPressable;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.sdl.SDLMouse;

import static meteordevelopment.meteorclient.MeteorClient.mc;

public abstract class WTopBar extends WHorizontalList {
    protected abstract Color getButtonColor(boolean pressed, boolean hovered);

    protected abstract Color getNameColor();

    protected Color getCurrentTabColor() {
        return null;
    }

    protected void renderCurrentTab(GuiRenderer renderer, double x, double y, double width, double height, double pad) {
        Color indicator = getCurrentTabColor();
        double inset = Math.min(pad, width / 4);
        double rule = Math.min(height, Math.max(1, theme.scale(1.5)));
        if (indicator != null && width > 0 && rule > 0) {
            renderer.quad(x + inset, y + height - rule, width - 2 * inset, rule, indicator);
        }
    }

    public WTopBar() {
        spacing = 0;
    }

    @Override
    public void init() {
        for (Tab tab : Tabs.get()) {
            add(new WTopBarButton(tab));
        }
    }

    protected class WTopBarButton extends WPressable {
        private final Tab tab;

        public WTopBarButton(Tab tab) {
            this.tab = tab;
        }

        @Override
        protected void onCalculateSize() {
            double pad = pad();

            width = pad + theme.textWidth(tab.name) + pad;
            height = pad + theme.textHeight() + pad;
        }

        @Override
        protected void onPressed(int button) {
            Screen screen = mc.gui.screen();

            if (!(screen instanceof TabScreen tabScreen) || tabScreen.tab != tab) {
                double mouseX = mc.mouseHandler.getScaledXPos(mc.getWindow());
                double mouseY = mc.mouseHandler.getScaledYPos(mc.getWindow());

                tab.openScreen(theme);
                SDLMouse.SDL_WarpMouseInWindow(mc.getWindow().handle(), (float) mouseX, (float) mouseY);
            }
        }

        @Override
        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            double pad = pad();
            boolean current = mc.gui.screen() instanceof TabScreen tabScreen && tabScreen.tab == tab;
            Color color = getButtonColor(pressed || current, mouseOver);

            renderer.quad(x, y, width, height, color);
            if (current) renderCurrentTab(renderer, x, y, width, height, pad);
            renderer.text(tab.name, x + pad, y + pad, getNameColor(), false);
        }
    }
}
