/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.screens;

import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.WindowScreen;
import meteordevelopment.meteorclient.gui.menu.ModuleCatalog;
import meteordevelopment.meteorclient.gui.utils.Cell;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WHorizontalList;
import meteordevelopment.meteorclient.gui.widgets.containers.WVerticalList;
import meteordevelopment.meteorclient.gui.widgets.containers.WView;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.systems.modules.Module;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import org.apache.commons.lang3.SystemUtils;

import java.util.List;
import java.util.Locale;

import static com.mojang.blaze3d.platform.InputConstants.*;
import static meteordevelopment.meteorclient.MeteorClient.mc;
import static meteordevelopment.meteorclient.utils.Utils.getWindowHeight;

abstract class ModuleBrowserScreen<T> extends WindowScreen {
    private static final int PAGE_SIZE = 16;
    private final String intro;
    private final String placeholder;
    private WVerticalList body;
    private WTextBox search;
    private WView results;
    private WLabel tally;
    private WButton previous;
    private WButton next;
    private String query = "";
    private ModuleCatalog.Page<T> page;
    private boolean refresh;
    private boolean resetScroll;
    private int pageIndex;

    protected ModuleBrowserScreen(GuiTheme theme, String title, String intro, String placeholder) {
        super(theme, title);
        this.intro = intro;
        this.placeholder = placeholder;
    }

    @Override
    public final void initWidgets() {
        body = super.add(new BrowserBody()).expandX().widget();
        updateWindowHeight();
        add(theme.label(intro, 345)).expandX();
        addControls();
        WHorizontalList searchRow = add(theme.horizontalList()).expandX().widget();
        search = searchRow.add(theme.textBox(query, placeholder)).minWidth(165).expandX().widget();
        search.action = () -> {
            query = search.get();
            refreshFirstPage();
        };
        button(searchRow, "Clear", "Clear the search text.", () -> {
            query = "";
            search.set(query);
            refreshFirstPage();
            focusSearch();
        });

        results = add(theme.view()).expandX().widget();
        results.spacing = 3;
        WHorizontalList footer = add(theme.horizontalList()).expandX().widget();
        tally = footer.add(theme.label("")).expandCellX().widget();
        previous = button(footer, "Previous", "Go to the previous page.", () -> turn(-1));
        next = button(footer, "Next", "Go to the next page.", () -> turn(1));
        button(footer, "Back", "Return to the module menu.", this::onClose);
        refreshResults();
    }

    @Override
    public final <W extends WWidget> Cell<W> add(W widget) {
        return body == null ? super.add(widget) : body.add(widget);
    }

    protected abstract void addControls();

    protected abstract List<T> find(String query);

    protected abstract void renderRow(WView results, T entry);

    protected abstract String emptyMessage();

    protected final WButton button(WHorizontalList row, String title, String tooltip, Runnable action) {
        WButton button = row.add(theme.button(title)).widget();
        button.tooltip = tooltip;
        button.action = action;
        return button;
    }

    protected final WLabel secondary(String text) {
        return theme.label(text, 345).color(theme.textSecondaryColor());
    }

    protected final void openSettings(Module module) {
        mc.gui.setScreen(theme.moduleScreen(module));
    }

    protected final void refreshFirstPage() {
        pageIndex = 0;
        requestRefresh(true);
    }

    protected final void requestRefresh(boolean resetScroll) {
        refresh = true;
        this.resetScroll |= resetScroll;
    }

    private void turn(int amount) {
        if (page == null || page.index() + amount < 0 || page.index() + amount >= page.pages()) return;
        pageIndex = page.index() + amount;
        requestRefresh(true);
    }

    private void refreshResults() {
        List<T> matches = find(query);
        page = ModuleCatalog.page(matches, pageIndex, PAGE_SIZE);
        pageIndex = page.index();
        if (resetScroll) results.scrollToTop();
        results.clear();
        for (T entry : page.entries()) renderRow(results, entry);
        if (matches.isEmpty()) results.add(secondary(emptyMessage())).pad(7);
        int first = page.first() + 1;
        tally.set(matches.isEmpty() ? "0 results" : first + "-" + (page.first() + page.entries().size()) + " / " + page.total());
        previous.visible = page.index() > 0;
        next.visible = page.index() + 1 < page.pages();
        refresh = false;
        resetScroll = false;
    }

    @Override
    protected void onRenderBefore(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (refresh) refreshResults();
    }

    @Override
    public void resize(int width, int height) {
        super.resize(width, height);
        updateWindowHeight();
    }

    private void updateWindowHeight() {
        window.view.maxHeight = Math.max(theme.scale(54), getWindowHeight() - theme.scale(90));
    }

    private final class BrowserBody extends WVerticalList {
        @Override
        public void calculateSize() {
            if (results == null) {
                super.calculateSize();
                return;
            }
            results.maxHeight = theme.scale(260);
            super.calculateSize();
            // Give the result list only the space left after laying out the fixed controls.
            double chrome = height - results.height;
            double available = Math.max(theme.scale(32), window.view.maxHeight - chrome);
            if (available < results.maxHeight) {
                results.maxHeight = available;
                super.calculateSize();
            }
        }
    }

    @Override
    public boolean keyPressed(KeyEvent key) {
        int shortcut = SystemUtils.IS_OS_MAC ? MOD_SUPER : MOD_CONTROL;
        if (!locked && key.key() == KEY_F && (key.modifiers() & shortcut) != 0) {
            focusSearch();
            return true;
        }
        return super.keyPressed(key);
    }

    private void focusSearch() {
        search.setFocused(true);
        search.setCursorMax();
    }

    protected static boolean matches(String query, String text) {
        String normalized = normalize(query);
        if (normalized.isEmpty()) return true;
        String haystack = normalize(text);
        for (String term : normalized.split("\\s+")) {
            if (!haystack.contains(term)) return false;
        }
        return true;
    }

    private static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).replace('-', ' ').replace('_', ' ').replace('+', ' ').strip();
    }
}
