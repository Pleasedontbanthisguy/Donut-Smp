/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.screens;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.meteor.ActiveModulesChangedEvent;
import meteordevelopment.meteorclient.events.meteor.ModuleBindChangedEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.WidgetScreen;
import meteordevelopment.meteorclient.gui.WindowScreen;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.utils.Cell;
import meteordevelopment.meteorclient.gui.widgets.WKeybind;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;
import meteordevelopment.meteorclient.gui.widgets.containers.WHorizontalList;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.gui.widgets.pressable.WCheckbox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WFavorite;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.misc.NbtUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.nbt.CompoundTag;
import org.apache.commons.lang3.SystemUtils;

import java.util.Optional;

import static com.mojang.blaze3d.platform.InputConstants.*;
import static meteordevelopment.meteorclient.utils.Utils.getWindowWidth;

public class ModuleScreen extends WindowScreen {
    private final Module module;

    private WContainer settingsContainer;
    private WContainer customWidgetContainer;
    private long customWidgetRevision;
    private WTextBox settingsSearch;
    private WLabel clipboardFeedback;
    private String settingsFilter = "";
    private WKeybind keybind;
    private WCheckbox active;
    private boolean shortcutFirst;

    public ModuleScreen(GuiTheme theme, Module module) {
        super(theme, theme.favorite(module.favorite), module.title);
        ((WFavorite) window.icon).action = () -> module.favorite = ((WFavorite) window.icon).checked;

        this.module = module;
    }

    public void setSettingsFilter(String text) {
        settingsFilter = text.strip();
        if (settingsSearch != null) settingsSearch.set(settingsFilter);
        rebuildSettings();
    }

    void showShortcutFirst() {
        shortcutFirst = true;
    }

    @Override
    public void initWidgets() {
        // Description
        add(theme.label(module.description, getWindowWidth() / 2.0));

        if (module.addon != null && module.addon != MeteorClient.ADDON) {
            WHorizontalList addon = add(theme.horizontalList()).expandX().widget();
            addon.add(theme.label("From: ").color(theme.textSecondaryColor())).widget();
            addon.add(theme.label(module.addon.name).color(module.addon.color)).widget();
        }

        WHorizontalList controls = add(theme.horizontalList()).expandX().widget();
        controls.add(theme.label("Enabled:"));
        active = controls.add(theme.checkbox(module.isActive())).expandCellX().widget();
        active.action = () -> {
            if (module.isActive() != active.checked) module.toggle();
        };

        if (shortcutFirst) addShortcutControls(true);

        boolean hasSettings = module.settings.groups.stream().anyMatch(group -> group.iterator().hasNext());
        if (hasSettings) {
            var copy = controls.add(theme.button("Copy settings")).widget();
            copy.action = () -> clipboardFeedback.set(toClipboard() ? "Settings copied." : "Could not copy settings.");
            var paste = controls.add(theme.button("Paste settings")).widget();
            paste.action = () -> {
                boolean pasted = fromClipboard();
                clipboardFeedback.set(pasted ? "Settings applied." : "Clipboard is not a config for this module.");
            };
            clipboardFeedback = add(theme.label("")).widget();

            WHorizontalList search = add(theme.horizontalList()).expandX().widget();
            settingsSearch = search.add(theme.textBox(settingsFilter, "Find settings…")).minWidth(140).expandX().widget();
            settingsSearch.tooltip = SystemUtils.IS_OS_MAC ? "Find settings (Cmd+F)" : "Find settings (Ctrl+F)";
            settingsSearch.action = () -> {
                settingsFilter = settingsSearch.get().strip();
                rebuildSettings();
            };
            search.add(theme.button("Clear")).widget().action = () -> setSettingsFilter("");
            settingsContainer = add(theme.verticalList()).expandX().widget();
            rebuildSettings();
        }

        // Keep custom controls in their own container so structural changes do not reset settings or binds.
        customWidgetContainer = add(theme.verticalList()).expandX().widget();
        rebuildCustomWidget();

        if (!shortcutFirst) addShortcutControls(false);
    }

    private void addShortcutControls(boolean expanded) {
        WSection section = add(theme.section("Shortcut and feedback", expanded)).expandX().widget();

        // Keybind
        WHorizontalList bind = section.add(theme.horizontalList()).expandX().widget();

        bind.add(theme.label("Bind: "));
        keybind = bind.add(theme.keybind(module.keybind)).expandX().widget();
        keybind.actionOnSet = () -> Modules.get().setModuleToBind(module);

        WButton reset = bind.add(theme.button(GuiRenderer.RESET)).expandCellX().right().widget();
        reset.action = keybind::resetBind;
        reset.tooltip = "Clear the module shortcut.";

        // Toggle on bind release
        WHorizontalList tobr = section.add(theme.horizontalList()).widget();

        tobr.add(theme.label("Toggle on bind release: "));
        WCheckbox tobrC = tobr.add(theme.checkbox(module.toggleOnBindRelease)).widget();
        tobrC.action = () -> module.toggleOnBindRelease = tobrC.checked;

        // Chat feedback
        WHorizontalList cf = section.add(theme.horizontalList()).widget();

        cf.add(theme.label("Chat Feedback: "));
        WCheckbox cfC = cf.add(theme.checkbox(module.chatFeedback)).widget();
        cfC.action = () -> module.chatFeedback = cfC.checked;
    }

    private void rebuildSettings() {
        if (settingsContainer == null) return;
        settingsContainer.clear();
        settingsContainer.add(theme.settings(module.settings, settingsFilter)).expandX();
    }

    private void rebuildCustomWidget() {
        customWidgetContainer.clear();
        WWidget widget = module.getWidget(theme);
        if (widget != null) {
            customWidgetContainer.add(theme.horizontalSeparator()).expandX();
            Cell<WWidget> cell = customWidgetContainer.add(widget);
            if (widget instanceof WContainer) cell.expandX();
        }
        customWidgetRevision = module.getWidgetRevision();
    }

    @Override
    public boolean keyPressed(KeyEvent key) {
        if (locked) return false;
        int shortcut = SystemUtils.IS_OS_MAC ? MOD_SUPER : MOD_CONTROL;
        if (settingsSearch != null && !Modules.get().isBinding()
            && key.key() == KEY_F && key.modifiers() == shortcut) {
            focusTextBox(settingsSearch);
            return true;
        }
        return super.keyPressed(key);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return !Modules.get().isBinding();
    }

    @Override
    public void tick() {
        super.tick();

        if (settingsContainer != null) module.settings.tick(this::rebuildSettings);
        if (customWidgetContainer != null && module.getWidgetRevision() != customWidgetRevision) rebuildCustomWidget();
    }

    @EventHandler
    private void onModuleBindChanged(ModuleBindChangedEvent event) {
        keybind.reset();
    }

    @EventHandler
    private void onActiveModulesChanged(ActiveModulesChangedEvent event) {
        this.active.checked = module.isActive();
    }

    @Override
    public boolean toClipboard() {
        CompoundTag tag = new CompoundTag();

        tag.putString("name", module.name);

        CompoundTag settingsTag = module.settings.toTag();
        if (!settingsTag.isEmpty()) tag.put("settings", settingsTag);

        return NbtUtils.toClipboard(tag);
    }

    @Override
    public boolean fromClipboard() {
        CompoundTag tag = NbtUtils.fromClipboard();
        if (tag == null) return false;
        if (!tag.getStringOr("name", "").equals(module.name)) return false;

        Optional<CompoundTag> settings = tag.getCompound("settings");

        if (settings.isPresent()) module.settings.fromTag(settings.get());
        else module.settings.reset();

        if (parent instanceof WidgetScreen p) p.reload();
        reload();

        return true;
    }
}
