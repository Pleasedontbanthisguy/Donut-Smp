/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.tabs.builtin;

import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.GuiThemes;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.tabs.Tab;
import meteordevelopment.meteorclient.gui.tabs.TabScreen;
import meteordevelopment.meteorclient.gui.tabs.WindowTabScreen;
import meteordevelopment.meteorclient.gui.widgets.containers.WHorizontalList;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.utils.misc.NbtUtils;
import net.minecraft.client.gui.screens.Screen;

import java.util.Arrays;

import static meteordevelopment.meteorclient.MeteorClient.NAME;
import static meteordevelopment.meteorclient.MeteorClient.mc;

public class GuiTab extends Tab {
    public GuiTab() {
        super("GUI");
    }

    @Override
    public TabScreen createScreen(GuiTheme theme) {
        return new GuiScreen(theme, this);
    }

    @Override
    public boolean isScreen(Screen screen) {
        return screen instanceof GuiScreen;
    }

    private static class GuiScreen extends WindowTabScreen {
        public GuiScreen(GuiTheme theme, Tab tab) {
            super(theme, tab);

            theme.settings.onActivated();
        }

        @Override
        public void initWidgets() {
            WHorizontalList opts = add(theme.horizontalList()).expandX().widget();

            ThemeOption[] themes = Arrays.stream(GuiThemes.getNames()).map(name -> ThemeOption.of(name, NAME)).toArray(ThemeOption[]::new);
            var currentTheme = ThemeOption.of(theme.name, NAME);
            if (themes.length > 1) {
                opts.add(theme.label("Theme:"));
                var themeW = opts.add(theme.dropdown(themes, currentTheme)).widget();
                themeW.action = () -> {
                    GuiThemes.select(themeW.get().name());
                    mc.gui.setScreen(null);
                    tab.openScreen(GuiThemes.get());
                };
            } else opts.add(theme.label(currentTheme.toString())).expandCellX();

            var resetLayout = opts.add(theme.confirmedButton("Reset layout", "Confirm reset")).widget();
            resetLayout.action = theme::clearWindowConfigs;
            resetLayout.tooltip = "Restore default panel positions the next time they open.";

            WButton reset = opts.add(theme.button("Reset colors")).widget();
            reset.action = () -> {
                theme.settings.resetColors();
                reload();
            };
            reset.tooltip = "Restore theme colors and keep your layout and other preferences.";

            WButton copyButton = opts.add(theme.button(GuiRenderer.COPY)).widget();
            copyButton.action = this::toClipboard;
            copyButton.tooltip = "Copy config";

            WButton pasteButton = opts.add(theme.button(GuiRenderer.PASTE)).right().widget();
            pasteButton.action = this::fromClipboard;
            pasteButton.tooltip = "Paste config";

            add(theme.settings(theme.settings)).expandX();
        }

        @Override
        public boolean toClipboard() {
            return NbtUtils.toClipboard(theme);
        }

        @Override
        public boolean fromClipboard() {
            if (!NbtUtils.fromClipboard(theme)) return false;
            reload();
            return true;
        }
    }

    private record ThemeOption(String name, String label) {
        static ThemeOption of(String name, String clientName) {
            return new ThemeOption(name, name.equals("Meteor") ? clientName : name);
        }

        @Override
        public String toString() {
            return label;
        }
    }
}
