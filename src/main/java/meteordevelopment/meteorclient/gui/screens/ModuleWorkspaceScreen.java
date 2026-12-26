/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.screens;

import meteordevelopment.meteorclient.gui.menu.ModuleCatalog;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.tabs.TabScreen;
import meteordevelopment.meteorclient.gui.tabs.Tabs;
import meteordevelopment.meteorclient.gui.themes.meteor.MeteorGuiTheme;
import meteordevelopment.meteorclient.gui.themes.meteor.widgets.WMeteorModule;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WHorizontalList;
import meteordevelopment.meteorclient.gui.widgets.containers.WVerticalList;
import meteordevelopment.meteorclient.gui.widgets.containers.WView;
import meteordevelopment.meteorclient.gui.widgets.input.WDropdown;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.gui.widgets.pressable.WFavorite;
import meteordevelopment.meteorclient.pathing.BaritoneUtils;
import meteordevelopment.meteorclient.systems.config.Config;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.misc.NbtUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import org.apache.commons.lang3.SystemUtils;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.StringJoiner;

import static com.mojang.blaze3d.platform.InputConstants.*;
import static meteordevelopment.meteorclient.MeteorClient.mc;
import static meteordevelopment.meteorclient.utils.Utils.getWindowHeight;
import static meteordevelopment.meteorclient.utils.Utils.getWindowWidth;

public final class ModuleWorkspaceScreen extends TabScreen {
    private static final int BROWSE_PAGE_SIZE = 24;
    private final MeteorGuiTheme skin;
    private final Map<ModuleCatalog.Document, Module> modules = new IdentityHashMap<>();
    private ModuleCatalog catalog;
    private WTextBox search;
    private WDropdown<CategoryChoice> category;
    private WDropdown<ModuleCatalog.Status> status;
    private WDropdown<ModuleCatalog.Order> order;
    private WView results;
    private WLabel tally;
    private DirectoryHeading directory;
    private WButton previous, next;
    private int requestedPage;
    private ModuleCatalog.Page<ModuleCatalog.Hit> page;
    private boolean refresh, resetScroll;

    public ModuleWorkspaceScreen(MeteorGuiTheme theme) {
        super(theme, Tabs.get().getFirst());
        skin = theme;
    }

    @Override
    public void initWidgets() {
        Workspace panel = add(new Workspace()).top().centerX().marginTop(40).widget();
        panel.spacing = 5;

        WHorizontalList masthead = panel.add(theme.horizontalList()).expandX().widget();
        masthead.add(theme.label("Module workspace", true)).expandCellX();
        button(masthead, "Collections", () -> mc.gui.setScreen(new ModuleCollectionsScreen(theme)))
            .tooltip = "Build and browse groups of modules.";
        button(masthead, "Shortcuts", () -> mc.gui.setScreen(new ModuleShortcutsScreen(theme)))
            .tooltip = "Find module binds and check for shared keys.";
        button(masthead, "Classic", () -> {
            skin.classicPanels.set(true);
            tab.openScreen(theme);
        }).tooltip = "Switch to the draggable category grid.";

        WHorizontalList query = panel.add(theme.horizontalList()).expandX().widget();
        search = query.add(theme.textBox("", "Search modules or settings…")).expandX().widget();
        search.action = this::resetPage;
        button(query, "Reset filters", this::clearFilters);

        WHorizontalList filters = panel.add(theme.horizontalList()).expandX().widget();
        var categories = new ArrayList<CategoryChoice>();
        categories.add(new CategoryChoice("All categories", null));
        for (Category group : Modules.loopCategories()) categories.add(new CategoryChoice(group.name, group));
        category = filters.add(theme.dropdown(categories.toArray(CategoryChoice[]::new), categories.getFirst())).expandX().widget();
        status = filters.add(theme.dropdown(ModuleCatalog.Status.All)).expandX().widget();
        order = filters.add(theme.dropdown(ModuleCatalog.Order.Relevance)).expandX().widget();
        category.action = status.action = order.action = this::resetPage;

        directory = panel.add(new DirectoryHeading(false)).expandX().widget();
        results = panel.add(theme.view()).expandX().widget();
        results.spacing = 2;
        results.hasScrollBar = true;
        WHorizontalList footer = panel.add(theme.horizontalList()).expandX().widget();
        tally = footer.add(theme.label("")).expandCellX().widget();
        previous = button(footer, "Previous", () -> turnPage(-1));
        next = button(footer, "Next", () -> turnPage(1));
        rebuildCatalog();
        updateResults();
    }

    @Override
    protected void init() {
        super.init();
        if (catalog != null) rebuildCatalog();
    }

    private WButton button(WHorizontalList row, String title, Runnable action) {
        WButton button = row.add(theme.button(title)).widget();
        button.action = action;
        return button;
    }

    private void rebuildCatalog() {
        modules.clear();
        var documents = new ArrayList<ModuleCatalog.Document>();
        var hidden = Config.get().hiddenModules.get();
        for (Module module : Modules.get().getAll()) {
            if (hidden.contains(module)) continue;

            StringJoiner settings = new StringJoiner(" ");
            for (var group : module.settings) {
                settings.add(group.name);
                for (var setting : group) settings.add(setting.name).add(setting.title);
            }
            var doc = new ModuleCatalog.Document(module.name, module.category.name, module.title,
                Config.get().moduleAliases.get() ? String.join(" ", module.aliases) : "", settings.toString(), module.description);
            doc.updateState(module.isActive(), module.favorite);
            modules.put(doc, module);
            documents.add(doc);
        }
        catalog = new ModuleCatalog(documents);
        refresh = true;
    }

    private void clearFilters() {
        search.set("");
        category.set(new CategoryChoice("All categories", null));
        status.set(ModuleCatalog.Status.All);
        order.set(ModuleCatalog.Order.Relevance);
        resetPage();
        search.setFocused(true);
    }

    private void turnPage(int direction) {
        if (page == null) return;
        int target = page.index() + direction;
        if (target < 0 || target >= page.pages()) return;
        requestedPage = target;
        resetScroll = true;
        refresh = true;
    }

    private void resetPage() {
        requestedPage = 0;
        resetScroll = true;
        refresh = true;
    }

    @Override
    protected void onRenderBefore(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        // Row visuals read state directly. Only a membership change can invalidate filtered results.
        ModuleCatalog.Status filter = status.get();
        if (filter != ModuleCatalog.Status.All) {
            for (var entry : modules.entrySet()) {
                Module module = entry.getValue();
                if (entry.getKey().updateMembership(filter, module.isActive(), module.favorite)) refresh = true;
            }
        }
        if (refresh) updateResults();
    }

    private void updateResults() {
        refresh = false;
        if (resetScroll) results.scrollToTop();
        resetScroll = false;

        Category selected = category.get().value();
        String query = search.get();
        Map<Module, Modules.SettingResult> settingMatches = new IdentityHashMap<>();
        Set<String> settingSuggestions = new HashSet<>();
        if (!query.isBlank()) {
            for (var match : Modules.get().searchSettingResults(query)) {
                settingMatches.put(match.module(), match);
                settingSuggestions.add(match.module().name);
            }
        }
        var hits = catalog.search(query, selected == null ? null : selected.name, status.get(), order.get(), settingSuggestions);
        page = ModuleCatalog.page(hits, requestedPage, BROWSE_PAGE_SIZE);
        requestedPage = page.index();
        String scope = selected == null ? "All categories" : selected.name;
        if (status.get() != ModuleCatalog.Status.All) scope += " / " + status.get();
        String count = moduleCount(hits.size());
        directory.set(query.isBlank() ? "Module directory" : "Search results", scope + "  /  " + count, count);
        results.clear();
        if (page.entries().isEmpty()) {
            results.add(theme.label("No matching modules")).pad(8);
            String requested = query.strip().replace('-', ' ').replace('_', ' ');
            boolean missingPathing = !BaritoneUtils.IS_AVAILABLE
                && (requested.equalsIgnoreCase("excavator") || requested.equalsIgnoreCase("infinity miner"));
            var hint = results.add(theme.label(missingPathing
                ? "This module needs Baritone and is not loaded."
                : "Try different filters or clear the search.")).padHorizontal(8).widget();
            hint.color(theme.textSecondaryColor());
        }
        List<ModuleCatalog.CategorySection> sections = order.get() == ModuleCatalog.Order.Category && selected == null
            ? ModuleCatalog.categorySections(hits, page) : List.of();
        int nextSection = 0;
        for (int index = 0; index < page.entries().size(); index++) {
            if (nextSection < sections.size() && sections.get(nextSection).row() == index) {
                var section = sections.get(nextSection++);
                var heading = results.add(new DirectoryHeading(true)).expandX().widget();
                String total = moduleCount(section.count());
                heading.set(section.name(), section.continued() ? total + "  /  continued" : total, total);
            }
            Module module = modules.get(page.entries().get(index).document());
            addResult(module, settingMatches.get(module));
        }
        tally.set(hits.isEmpty() ? "0 results"
            : (page.first() + 1) + "-" + (page.first() + page.entries().size()) + " / " + page.total());
        previous.visible = page.index() > 0;
        next.visible = page.index() + 1 < page.pages();
    }

    private static String moduleCount(int count) {
        return count + (count == 1 ? " module" : " modules");
    }

    private void addResult(Module module, Modules.SettingResult match) {
        WHorizontalList row = results.add(theme.horizontalList()).expandX().widget();
        row.spacing = 2;

        if (theme.categoryIcons()) row.add(theme.item(module.category.icon.get())).padHorizontal(2);
        row.add(WMeteorModule.workspace(module)).expandX();

        WFavorite favorite = row.add(theme.favorite(module.favorite)).widget();
        favorite.tooltip = "Toggle favorite";
        favorite.action = () -> module.favorite = favorite.checked;

        button(row, "Settings", () -> openSettings(module)).tooltip = module.title + " settings";

        if (match != null) {
            results.add(WMeteorModule.workspaceSetting(module, "Setting: " + match.setting().title, () ->
                mc.gui.setScreen(theme.moduleScreen(module, match.setting().title)))).expandX();
        }
    }

    @Override
    public boolean keyPressed(KeyEvent key) {
        if (locked) return false;
        int shortcut = SystemUtils.IS_OS_MAC ? MOD_SUPER : MOD_CONTROL;
        if (key.key() == KEY_F && (key.modifiers() & shortcut) != 0) {
            focusTextBox(search);
            return true;
        }
        return super.keyPressed(key);
    }

    private void openSettings(Module module) {
        mc.gui.setScreen(theme.moduleScreen(module));
    }

    @Override
    public boolean toClipboard() {
        return NbtUtils.toClipboard(Modules.get());
    }

    @Override
    public boolean fromClipboard() {
        boolean imported = NbtUtils.fromClipboard(Modules.get());
        if (imported) rebuildCatalog();
        return imported;
    }

    private record CategoryChoice(String label, Category value) {
        @Override
        public String toString() {
            return label;
        }
    }

    private final class DirectoryHeading extends WWidget {
        private final boolean section;
        private final Color surface = new Color();
        private final Color trim = new Color();
        private String title = "";
        private String context = "";
        private String compactContext = "";

        private DirectoryHeading(boolean section) {
            this.section = section;
        }

        private void set(String title, String context, String compactContext) {
            this.title = title;
            this.context = context;
            this.compactContext = compactContext;
        }

        @Override
        protected void onCalculateSize() {
            width = theme.scale(90);
            height = theme.textHeight() + theme.scale(section ? 5 : 8);
        }

        @Override
        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            Color base = skin.backgroundColor.get();
            int lift = section ? 8 : 13;
            surface.set(Math.min(255, base.r + lift), Math.min(255, base.g + lift),
                Math.min(255, base.b + lift), base.a);
            renderer.quad(this, surface);
            Color accent = section ? skin.accentColor.get() : skin.favoriteColor.get();
            trim.set(accent).a(accent.a * 3 / 4);
            renderer.quad(x, y, Math.min(width, theme.scale(2)), height, trim);

            double inset = theme.scale(8);
            double available = width - 2 * inset;
            if (available <= 0) return;
            double titleWidth = theme.textWidth(title);
            double contextWidth = theme.textWidth(context);
            String detail = context;
            if (titleWidth + inset + contextWidth > available) {
                detail = compactContext;
                contextWidth = theme.textWidth(detail);
            }
            double textY = y + (height - theme.textHeight()) / 2;
            if (titleWidth + inset + contextWidth <= available) {
                renderer.text(detail, x + width - inset - contextWidth, textY, skin.textSecondaryColor.get(), false);
            }
            if (titleWidth > available) renderer.scissorStart(x + inset, y, available, height);
            renderer.text(title, x + inset, textY, skin.titleTextColor.get(), false);
            if (titleWidth > available) renderer.scissorEnd();
        }
    }

    private final class Workspace extends WVerticalList {
        private final Color top = new Color();
        private final Color bottom = new Color();

        @Override
        public void calculateSize() {
            super.calculateSize();
            // Keep fixed controls visible. The results alone scroll when the window gets short.
            double chrome = height - results.height;
            results.maxHeight = Math.max(theme.scale(22), getWindowHeight() - theme.scale(56) - chrome);
            super.calculateSize();
            width = Math.max(width, Math.min(theme.scale(660), getWindowWidth() - theme.scale(16)));
        }

        @Override
        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            double inset = theme.scale(6);
            var base = skin.backgroundColor.get();
            top.set(Math.min(255, base.r + 13), Math.min(255, base.g + 16), Math.min(255, base.b + 12), base.a);
            bottom.set(base.r * 4 / 5, base.g * 4 / 5, base.b * 4 / 5, base.a);
            double frameX = x - inset, frameY = y - inset, frameWidth = width + 2 * inset, frameHeight = height + 2 * inset;
            renderer.quad(frameX, frameY, frameWidth, frameHeight, top, top, bottom, bottom);
            if (skin.usesTracingBoard()) {
                skin.tracingBoardTrim.workspace(renderer, frameX, frameY, frameWidth, frameHeight,
                    inset, theme.scale(1), skin.favoriteColor.get());
                return;
            }
            double rule = Math.max(1, theme.scale(1));
            renderer.quad(frameX, frameY, frameWidth, rule, skin.favoriteColor.get());
        }
    }
}
