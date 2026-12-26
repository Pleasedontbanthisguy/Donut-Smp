/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.screens;

import com.mojang.datafixers.util.Pair;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.menu.V3PanelLayout;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.tabs.TabScreen;
import meteordevelopment.meteorclient.gui.tabs.Tab;
import meteordevelopment.meteorclient.gui.themes.meteor.MeteorGuiTheme;
import meteordevelopment.meteorclient.gui.themes.meteor.widgets.V3HeaderSymbol;
import meteordevelopment.meteorclient.gui.themes.meteor.widgets.WV3InlineModule;
import meteordevelopment.meteorclient.gui.themes.meteor.widgets.WV3MenuBadge;
import meteordevelopment.meteorclient.gui.themes.meteor.widgets.WMeteorWindow;
import meteordevelopment.meteorclient.gui.themes.meteor.widgets.pressable.WMeteorButton;
import meteordevelopment.meteorclient.gui.tabs.Tabs;
import meteordevelopment.meteorclient.gui.utils.Cell;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.containers.WVerticalList;
import meteordevelopment.meteorclient.gui.widgets.containers.WWindow;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.systems.config.Config;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.macros.Macros;
import meteordevelopment.meteorclient.systems.profiles.Profiles;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.misc.NbtUtils;
import meteordevelopment.meteorclient.utils.misc.input.Input;
import meteordevelopment.meteorclient.utils.render.DisplayItemUtils;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.item.Items;
import org.apache.commons.lang3.SystemUtils;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.List;

import static com.mojang.blaze3d.platform.InputConstants.*;
import static meteordevelopment.meteorclient.MeteorClient.mc;
import static meteordevelopment.meteorclient.utils.Utils.getWindowHeight;
import static meteordevelopment.meteorclient.utils.Utils.getWindowWidth;

public class ModulesScreen extends TabScreen {
    private WCategoryController controller;
    private WWindow searchWindow;
    private WTextBox searchTextBox;
    private WTextBox topSearchTextBox;
    private final List<WV3InlineModule> inlineModules = new ArrayList<>();

    public ModulesScreen(GuiTheme theme) {
        super(theme, Tabs.get().getFirst());
    }

    @Override
    public boolean showTopBar() {
        return !(theme instanceof MeteorGuiTheme);
    }

    @Override
    public void initWidgets() {
        inlineModules.clear();
        topSearchTextBox = null;
        controller = add(new WCategoryController()).top().widget();

        if (usesTopSearch()) {
            double available = Math.max(1, getWindowWidth() / theme.scale(1) - 16);
            topSearchTextBox = add(theme.textBox(searchTextBox.get(), "Search within GUI..."))
                .minWidth(Math.min(220, available)).centerX().top().marginTop(2).widget();
            topSearchTextBox.action = () -> {
                searchTextBox.set(topSearchTextBox.get());
                if (searchTextBox.action != null) searchTextBox.action.run();
                if (!topSearchTextBox.get().isBlank()) searchWindow.setExpanded(true);
            };
        }

        // Help
        if (theme.modulesHelpText()) {
            WVerticalList help = add(theme.verticalList()).pad(4).bottom().widget();
            help.add(theme.label("Left click - Toggle module"));
            help.add(theme.label("Right click - Open module settings"));
            if (theme instanceof MeteorGuiTheme skin && skin.usesV3Panels()) help.add(theme.label("+ - Expand quick settings"));
        }
        if (theme instanceof MeteorGuiTheme skin && skin.usesV3Panels() && skin.v3MenuBadge.get()) {
            add(new WV3MenuBadge(controller.windows)).right().bottom().pad(4);
        }
    }

    private boolean usesTopSearch() {
        return theme instanceof MeteorGuiTheme skin && skin.usesV3Panels() && skin.v3TopSearch.get();
    }

    private double searchBandHeight() {
        return usesTopSearch() ? theme.textHeight() + theme.scale(16) : 0;
    }

    @Override
    protected void init() {
        super.init();
        controller.refresh();
    }

    // Category

    protected WWindow createCategory(WContainer c, Category category, List<Module> moduleList) {
        WWindow w = theme.window(category.name);
        w.id = showTopBar() ? category.name : "classic-panel-" + category.name;
        w.compactHeader = !showTopBar();
        w.centerCompactTitle = theme instanceof MeteorGuiTheme skin && skin.usesV3Panels();
        w.padding = 0;
        w.spacing = 0;
        if (w.compactHeader && !w.centerCompactTitle && w instanceof WMeteorWindow window) {
            window.setCompactDetail(Integer.toString(moduleList.size()));
        }

        if (theme.categoryIcons()) {
            w.beforeHeaderInit = wContainer -> wContainer.add(theme.item(category.icon.get())).pad(2);
        } else addV3HeaderSymbol(w, V3HeaderSymbol.forCategory(category));

        c.add(w);
        w.view.scrollOnlyWhenMouseOver = true;
        w.view.hasScrollBar = true;
        w.view.spacing = 0;

        for (Module module : moduleList) {
            if (w.compactHeader && theme instanceof MeteorGuiTheme skin && skin.usesV3Panels()) {
                WV3InlineModule inline = w.add(new WV3InlineModule(module)).expandX().widget();
                inlineModules.add(inline);
            } else w.add(theme.module(module)).expandX();
        }

        return w;
    }

    private WWindow createHub(WContainer c, MeteorGuiTheme skin) {
        WWindow w = theme.window("Hub");
        w.id = "navigation-hub";
        w.compactHeader = true;
        w.centerCompactTitle = skin.usesV3Panels();
        w.padding = 0;
        w.spacing = 0;
        addV3HeaderSymbol(w, V3HeaderSymbol.Kind.HUB);
        c.add(w);
        w.view.spacing = 0;
        w.view.scrollOnlyWhenMouseOver = true;
        for (Tab destination : Tabs.get()) {
            if (destination == tab) continue;
            var button = w.add(navigationButton(destination.name)).expandX().widget();
            button.action = () -> destination.openScreen(theme);
        }
        var workspace = w.add(navigationButton("Workspace")).expandX().widget();
        workspace.action = () -> {
            skin.classicPanels.set(false);
            tab.openScreen(theme);
        };
        var collections = w.add(navigationButton("Collections")).expandX().widget();
        collections.tooltip = "Build and browse groups of modules.";
        collections.action = () -> mc.gui.setScreen(new ModuleCollectionsScreen(theme));
        var shortcuts = w.add(navigationButton("Shortcuts")).expandX().widget();
        shortcuts.tooltip = "Find module binds and check for shared keys.";
        shortcuts.action = () -> mc.gui.setScreen(new ModuleShortcutsScreen(theme));
        return w;
    }

    private WWindow createUtilityPanel(WContainer c, String name, V3HeaderSymbol.Kind symbol, List<String> entries) {
        WWindow window = theme.window(name);
        window.id = "v3-utility-" + name.toLowerCase(java.util.Locale.ROOT);
        window.compactHeader = true;
        window.centerCompactTitle = true;
        window.padding = 0;
        window.spacing = 0;
        addV3HeaderSymbol(window, symbol);
        c.add(window);
        window.view.spacing = 1;
        window.view.scrollOnlyWhenMouseOver = true;
        int shown = Math.min(entries.size(), 6);
        if (shown == 0) window.add(theme.label("None yet")).pad(3);
        for (int i = 0; i < shown; i++) {
            String entry = entries.get(i);
            int end = entry.offsetByCodePoints(0, Math.min(18, entry.codePointCount(0, entry.length())));
            window.add(theme.label(end == entry.length() ? entry : entry.substring(0, end) + "..."))
                .pad(3).widget().tooltip = entry;
        }
        if (entries.size() > shown) window.add(theme.label("+ " + (entries.size() - shown) + " more")).pad(3);
        var manage = window.add(theme.button("Manage")).expandX().widget();
        manage.tooltip = "Open " + name + " to make changes.";
        manage.action = () -> {
            for (Tab destination : Tabs.get()) {
                if (destination.name.equals(name)) {
                    destination.openScreen(theme);
                    return;
                }
            }
        };
        return window;
    }

    private WMeteorButton navigationButton(String title) {
        return new WMeteorButton(title, null) {
            @Override
            public double pad() {
                return theme.scale(1);
            }

            @Override
            protected void onCalculateSize() {
                super.onCalculateSize();
                if (theme().usesV3Panels()) width += theme.scale(12);
            }

            @Override
            protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
                MeteorGuiTheme skin = theme();
                if (!skin.usesV3Panels()) {
                    super.onRender(renderer, mouseX, mouseY, delta);
                    return;
                }
                boolean hovered = containsVisiblePoint(mouseX, mouseY);
                if (hovered || pressed) {
                    renderer.quad(x, y, width, height, skin.backgroundColor.get(pressed, hovered));
                }
                renderer.text(text, x + (width - textWidth) / 2, y + (height - theme.textHeight()) / 2, skin.v3AccentColor.get(), false);
            }
        };
    }

    @Override
    public void tick() {
        super.tick();
        for (WV3InlineModule module : inlineModules) module.refreshIfNeeded();
    }

    // Search

    protected void createSearchW(WContainer w, String text) {
        if (text.isBlank()) return;
        boolean modules = addSearchSection(w, "Modules", Modules.get().searchTitles(text));
        boolean settings = addSettingResults(w, Modules.get().searchSettingResults(text));
        if (!modules && !settings) w.add(theme.label("No matches found")).pad(4);
    }

    private boolean addSettingResults(WContainer w, List<Modules.SettingResult> matches) {
        WSection section = null;
        int shown = 0, total = 0;
        int limit = Config.get().moduleSearchCount.get();
        for (var match : matches) {
            if (Config.get().hiddenModules.get().contains(match.module())) continue;
            total++;
            if (shown >= limit) continue;
            if (section == null) {
                section = w.add(theme.section("Settings")).expandX().widget();
                section.spacing = 0;
            }
            section.add(theme.settingResult(match.module(), match.title(), () ->
                mc.gui.setScreen(theme.moduleScreen(match.module(), match.setting().title)))).expandX();
            shown++;
        }
        addSearchLimitHint(section, shown, total);
        return section != null;
    }

    private boolean addSearchSection(WContainer w, String title, List<Pair<Module, String>> matches) {
        WSection section = null;
        int limit = Config.get().moduleSearchCount.get();
        int shown = 0, total = 0;
        for (var match : matches) {
            if (Config.get().hiddenModules.get().contains(match.getFirst())) continue;
            total++;
            if (shown >= limit) continue;
            if (section == null) {
                section = w.add(theme.section(title)).expandX().widget();
                section.spacing = 0;
            }
            section.add(theme.module(match.getFirst(), match.getSecond())).expandX();
            shown++;
        }
        addSearchLimitHint(section, shown, total);
        return section != null;
    }

    private void addSearchLimitHint(WSection section, int shown, int total) {
        if (section != null && shown < total) {
            var hint = section.add(theme.label(shown + "/" + total + " shown")).pad(4).widget();
            hint.color(theme.textSecondaryColor());
            hint.tooltip = "Refine the search or open Workspace for all results.";
        }
    }

    protected WWindow createSearch(WContainer c) {
        WWindow w = theme.window("Search");
        w.id = showTopBar() ? "search" : "classic-panel-search";
        w.compactHeader = !showTopBar();
        w.centerCompactTitle = theme instanceof MeteorGuiTheme skin && skin.usesV3Panels();
        searchWindow = w;

        if (theme.categoryIcons()) {
            w.beforeHeaderInit = wContainer -> wContainer.add(theme.item(DisplayItemUtils.toStack(Items.COMPASS))).pad(2);
        } else addV3HeaderSymbol(w, V3HeaderSymbol.Kind.SEARCH);

        c.add(w);
        w.view.scrollOnlyWhenMouseOver = true;
        w.view.hasScrollBar = false;
        w.view.maxHeight -= 20;

        WVerticalList l = theme.verticalList();

        WTextBox text = w.add(theme.textBox("", "Search modules...")).minWidth(140).expandX().widget();
        text.setFocused(!usesTopSearch());
        searchTextBox = text;
        text.action = () -> {
            if (topSearchTextBox != null && !topSearchTextBox.get().equals(text.get())) topSearchTextBox.set(text.get());
            l.clear();
            createSearchW(l, text.get());
        };

        w.add(l).expandX();
        createSearchW(l, text.get());

        return w;
    }

    @Override
    public boolean keyPressed(@NonNull KeyEvent input) {
        if (locked) return false;

        boolean ctrl = SystemUtils.IS_OS_MAC
            ? Input.modsMatch(input.modifiers(), MOD_SUPER)
            : Input.modsMatch(input.modifiers(), MOD_CONTROL);

        if (ctrl && input.key() == KEY_F) {
            WTextBox target = topSearchTextBox != null ? topSearchTextBox : searchTextBox;
            if (topSearchTextBox == null && searchWindow != null) searchWindow.setExpanded(true);
            if (target != null) {
                if (target == topSearchTextBox && searchTextBox != null) searchTextBox.setFocused(false);
                target.setFocused(true);
                target.setCursorMax();
            }

            return true;
        }

        return super.keyPressed(input);
    }

    // Favorites

    protected Cell<WWindow> createFavorites(WContainer c) {
        boolean hasFavorites = Modules.get().getAll().stream().anyMatch(this::showAsFavorite);
        if (!hasFavorites) return null;

        WWindow w = theme.window("Favorites");
        w.id = showTopBar() ? "favorites" : "classic-panel-favorites";
        w.compactHeader = !showTopBar();
        w.padding = 0;
        w.spacing = 0;

        if (theme.categoryIcons()) {
            w.beforeHeaderInit = wContainer -> wContainer.add(theme.item(DisplayItemUtils.toStack(Items.NETHER_STAR))).pad(2);
        } else addV3HeaderSymbol(w, V3HeaderSymbol.Kind.FAVORITES);

        Cell<WWindow> cell = c.add(w);
        w.view.scrollOnlyWhenMouseOver = true;
        w.view.hasScrollBar = false;
        w.view.spacing = 0;

        createFavoritesW(w);
        return cell;
    }

    private void addV3HeaderSymbol(WWindow window, V3HeaderSymbol.Kind kind) {
        if (!theme.categoryIcons() && window.compactHeader && theme instanceof MeteorGuiTheme skin
            && skin.usesV3Panels() && skin.v3HeaderSymbols.get()) {
            window.beforeHeaderInit = header -> header.add(new V3HeaderSymbol(kind)).pad(2);
        }
    }

    protected boolean createFavoritesW(WWindow w) {
        List<Module> modules = new ArrayList<>();

        for (Module module : Modules.get().getAll()) {
            if (showAsFavorite(module)) {
                modules.add(module);
            }
        }

        modules.sort((o1, o2) -> String.CASE_INSENSITIVE_ORDER.compare(o1.name, o2.name));

        for (Module module : modules) {
            w.add(theme.module(module)).expandX();
        }

        return !modules.isEmpty();
    }

    private boolean showAsFavorite(Module module) {
        return module.favorite && !Config.get().hiddenModules.get().contains(module);
    }

    @Override
    public boolean toClipboard() {
        return NbtUtils.toClipboard(Modules.get());
    }

    @Override
    public boolean fromClipboard() {
        return NbtUtils.fromClipboard(Modules.get());
    }

    @Override
    public void reload() {
    }

    // Stuff

    protected class WCategoryController extends WContainer {
        public final List<WWindow> windows = new ArrayList<>();
        private Cell<WWindow> favorites;
        private int columns = 1;
        private double columnWidth;
        private boolean stackedLayout;

        @Override
        public void init() {
            List<Module> moduleList = new ArrayList<>();
            List<Category> categories = new ArrayList<>();
            Modules.loopCategories().forEach(categories::add);
            if (!showTopBar()) {
                List<Category> preferred = List.of(Categories.Movement, Categories.Player, Categories.Render, Categories.World, Categories.Combat, Categories.Misc);
                categories.sort(java.util.Comparator.comparingInt(category -> {
                    int index = preferred.indexOf(category);
                    return index < 0 ? preferred.size() : index;
                }));
            }
            boolean v3Layout = !showTopBar() && theme instanceof MeteorGuiTheme skin && skin.usesV3Panels();
            boolean hubAdded = false;
            if (v3Layout && theme instanceof MeteorGuiTheme skin) {
                windows.add(createHub(this, skin));
                hubAdded = true;
            }
            for (Category category : categories) {
                for (Module module : Modules.get().getGroup(category)) {
                    if (!Config.get().hiddenModules.get().contains(module)) {
                        moduleList.add(module);
                    }
                }

                // Ensure empty categories are not shown
                if (!moduleList.isEmpty()) {
                    windows.add(createCategory(this, category, moduleList));
                    moduleList.clear();
                }
                if (!v3Layout && category == Categories.World && theme instanceof MeteorGuiTheme skin) {
                    windows.add(createHub(this, skin));
                    hubAdded = true;
                }
            }

            if (!hubAdded && theme instanceof MeteorGuiTheme skin) windows.add(createHub(this, skin));
            windows.add(createSearch(this));

            if (v3Layout && theme instanceof MeteorGuiTheme skin && skin.v3UtilityPanels.get()) {
                List<String> friends = new ArrayList<>();
                Friends.get().forEach(friend -> friends.add(friend.getName()));
                List<String> profiles = new ArrayList<>();
                Profiles.get().forEach(profile -> profiles.add(profile.name.get()));
                List<String> macros = new ArrayList<>();
                Macros.get().forEach(macro -> macros.add(macro.name.get()));
                windows.add(createUtilityPanel(this, "Friends", V3HeaderSymbol.Kind.FRIENDS, friends));
                windows.add(createUtilityPanel(this, "Profiles", V3HeaderSymbol.Kind.PROFILES, profiles));
                windows.add(createUtilityPanel(this, "Macros", V3HeaderSymbol.Kind.MACROS, macros));
            }

            refresh();
        }

        protected void refresh() {
            if (favorites == null) {
                favorites = createFavorites(this);
                if (favorites != null) windows.add(favorites.widget());
            } else {
                favorites.widget().clear();

                if (!createFavoritesW(favorites.widget())) {
                    remove(favorites);
                    windows.remove(favorites.widget());
                    favorites = null;
                }
            }
        }

        @Override
        public void calculateSize() {
            // Restore the normal limit when the screen grows or the number of windows changes.
            for (Cell<?> cell : cells) {
                WWindow window = (WWindow) cell.widget();
                window.minY = searchBandHeight();
                window.view.maxHeight = Math.max(1, getWindowHeight() - theme.scale(128) - searchBandHeight() - (window == searchWindow ? theme.scale(20) : 0));
            }
            super.calculateSize();

            double pad = theme.scale(4);
            stackedLayout = false;
            if (!showTopBar() && theme instanceof MeteorGuiTheme skin && skin.usesV3Panels() && skin.v3StackedPanels.get()) {
                if (calculateStackedSize(pad)) {
                    stackedLayout = true;
                    return;
                }
                for (Cell<?> cell : cells) {
                    WWindow window = (WWindow) cell.widget();
                    window.view.maxHeight = Math.max(1, getWindowHeight() - theme.scale(128) - searchBandHeight()
                        - (window == searchWindow ? theme.scale(20) : 0));
                }
                super.calculateSize();
            }
            // Scrollbars can increase a column's width, so calculate again after limiting heights.
            for (int pass = 0; pass < 3; pass++) {
                columnWidth = preferredColumnWidth();
                columns = Math.max(1, Math.min(cells.size(), (int) ((getWindowWidth() - pad) / (columnWidth + pad))));
                int rows = (cells.size() + columns - 1) / columns;
                if (rows <= 1) break;
                double rowHeight = Math.max(theme.scale(48), (getWindowHeight() - theme.scale(showTopBar() ? 104 : 54) - searchBandHeight() - pad * (rows - 1)) / rows);
                int searchRow = -1;
                for (int i = 0; i < cells.size(); i++) {
                    if (cells.get(i).widget() == searchWindow) searchRow = i / columns;
                }
                boolean compact = getWindowHeight() < theme.scale(300) && rows > 1 && searchRow >= 0;
                double searchRowHeight = rowHeight;
                if (compact) {
                    double available = getWindowHeight() - theme.scale(showTopBar() ? 88 : 54) - searchBandHeight() - pad * (rows - 1);
                    searchRowHeight = Math.max(theme.scale(64), available / rows);
                    rowHeight = Math.max(theme.scale(32), (available - searchRowHeight) / (rows - 1));
                }
                for (int i = 0; i < cells.size(); i++) {
                    Cell<?> cell = cells.get(i);
                    WWindow window = (WWindow) cell.widget();
                    double frameHeight = window.height - window.view.height;
                    double limit = compact && i / columns == searchRow ? searchRowHeight : rowHeight;
                    window.view.maxHeight = Math.max(1, Math.min(window.view.maxHeight, limit - frameHeight));
                }
                super.calculateSize();
            }
            columnWidth = preferredColumnWidth();
            columns = Math.max(1, Math.min(cells.size(), (int) ((getWindowWidth() - pad) / (columnWidth + pad))));
        }

        private boolean calculateStackedSize(double pad) {
            int nextColumns = 0;
            for (int pass = 0; pass < 3; pass++) {
                // Measure natural heights each pass: scrollbars can change the number of columns.
                for (Cell<?> cell : cells) {
                    WWindow window = (WWindow) cell.widget();
                    window.view.maxHeight = Math.max(1, getWindowHeight() - theme.scale(74) - searchBandHeight()
                        - (window == searchWindow ? theme.scale(20) : 0));
                }
                super.calculateSize();
                columnWidth = preferredColumnWidth();
                columns = nextColumns != 0 ? nextColumns
                    : Math.max(1, Math.min(cells.size(), (int) ((getWindowWidth() - pad) / (columnWidth + pad))));
                double[][] limits = new double[columns][];
                for (int col = 0; col < columns; col++) {
                    int count = (cells.size() - col + columns - 1) / columns;
                    double[] frames = new double[count];
                    double[] content = new double[count];
                    for (int row = 0; row < count; row++) {
                        WWindow window = (WWindow) cells.get(col + row * columns).widget();
                        frames[row] = Math.max(0, window.height - window.view.height);
                        content[row] = window.view.height;
                    }
                    limits[col] = V3PanelLayout.contentLimits(frames, content,
                        Math.max(0, getWindowHeight() - theme.scale(54) - pad - searchBandHeight()), pad);
                    if (limits[col] == null) return false;
                }
                for (int col = 0; col < columns; col++) {
                    for (int row = 0; row < limits[col].length; row++) {
                        WWindow window = (WWindow) cells.get(col + row * columns).widget();
                        window.view.maxHeight = Math.max(1, limits[col][row]);
                    }
                }
                super.calculateSize();
                double measuredWidth = preferredColumnWidth();
                int measuredColumns = Math.max(1, Math.min(cells.size(), (int) ((getWindowWidth() - pad) / (measuredWidth + pad))));
                columnWidth = measuredWidth;
                if (columns == measuredColumns) return true;
                nextColumns = measuredColumns;
            }
            // On unstable dimensions, use the existing grid instead of mismatching the limits.
            return false;
        }

        private double preferredColumnWidth() {
            boolean compact = (!showTopBar() || getWindowHeight() < theme.scale(300)) && cells.size() > 1;
            return cells.stream()
                .filter(cell -> !compact || cell.widget() != searchWindow)
                .mapToDouble(cell -> cell.widget().width).max().orElse(0);
        }

        @Override
        protected void onCalculateWidgetPositions() {
            double pad = theme.scale(4);
            if (stackedLayout) {
                double[] nextY = new double[columns];
                java.util.Arrays.fill(nextY, pad + searchBandHeight());
                for (int i = 0; i < cells.size(); i++) {
                    Cell<?> cell = cells.get(i);
                    int col = i % columns;
                    cell.x = Math.max(0, Math.min(pad + col * (columnWidth + pad), getWindowWidth() - columnWidth));
                    cell.y = nextY[col];
                    cell.width = columnWidth;
                    cell.height = cell.widget().height;
                    cell.expandWidgetX();
                    cell.alignWidget();
                    nextY[col] += cell.height + pad;
                }
                return;
            }
            double groupWidth = columns * columnWidth + (columns - 1) * pad;
            double startX = showTopBar() ? Math.max(pad, (getWindowWidth() - groupWidth) / 2) : pad;
            double x = startX;
            double y = showTopBar() ? Math.max(this.y, theme.scale(40)) : pad + searchBandHeight();
            double rowHeight = 0;
            int column = 0;

            for (Cell<?> cell : cells) {
                if (column == columns) {
                    x = startX;
                    y += rowHeight + pad;
                    rowHeight = 0;
                    column = 0;
                }

                cell.x = Math.max(0, Math.min(x, getWindowWidth() - columnWidth));
                cell.y = y;
                cell.width = columnWidth;
                cell.height = cell.widget().height;
                cell.expandWidgetX();
                cell.alignWidget();

                x += columnWidth + pad;
                rowHeight = Math.max(rowHeight, cell.height);
                column++;
            }
        }
    }
}
