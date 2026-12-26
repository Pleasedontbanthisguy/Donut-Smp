/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.screens;

import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.menu.ModuleShortcutIndex;
import meteordevelopment.meteorclient.gui.menu.ModuleShortcutIndex.Row;
import meteordevelopment.meteorclient.gui.menu.ModuleShortcutIndex.Scope;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.containers.WHorizontalList;
import meteordevelopment.meteorclient.gui.widgets.containers.WView;
import meteordevelopment.meteorclient.systems.config.Config;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;

import java.util.ArrayList;
import java.util.List;

import static meteordevelopment.meteorclient.MeteorClient.mc;

public final class ModuleShortcutsScreen extends ModuleBrowserScreen<Row> {
    private static final int EXPORT_LIMIT = 512;
    private Scope scope = Scope.Assigned;
    private List<Row> index = List.of();
    private String query = "";
    private WLabel counts;
    private WLabel feedback;

    public ModuleShortcutsScreen(GuiTheme theme) {
        super(theme, "Module shortcuts", "Find module toggles and see where a key is shared.",
            "Search module, key, or category…");
    }

    @Override
    protected void init() {
        rebuildIndex();
        super.init();
        requestRefresh(false);
    }

    private void rebuildIndex() {
        List<ModuleShortcutIndex.Input> snapshot = new ArrayList<>();
        var hidden = Config.get().hiddenModules.get();
        for (Module module : Modules.get().getAll()) {
            snapshot.add(new ModuleShortcutIndex.Input(module.name, module.title, module.category.name, module.keybind.copy(),
                module.toggleOnBindRelease, hidden.contains(module)));
        }
        index = ModuleShortcutIndex.build(snapshot);
    }

    @Override
    protected void addControls() {
        WHorizontalList controls = add(theme.horizontalList()).expandX().widget();
        counts = controls.add(secondary("")).expandCellX().widget();
        var scopes = controls.add(theme.dropdown(scope)).widget();
        scopes.tooltip = "Shared = identical binds. Overlap = a modified bind can override a plain key.";
        scopes.action = () -> {
            scope = scopes.get();
            refreshFirstPage();
        };
        button(controls, "Copy list", "Copy matching shortcuts, including results on other pages.", this::copy);
        feedback = add(secondary("Includes module toggles. Open settings to edit a binding.")).expandX().widget();
    }

    @Override
    protected List<Row> find(String query) {
        this.query = query;
        int assigned = 0;
        int shared = 0;
        List<Row> rows = new ArrayList<>();
        for (Row row : index) {
            if (row.assigned()) assigned++;
            if (row.sharesWith() > 0) shared++;
            if (scope.includes(row) && matches(query, row.title() + " " + row.id() + " " + row.category() + " " + row.binding())) {
                rows.add(row);
            }
        }
        counts.set(assigned + " assigned · " + shared + " shared");
        return rows;
    }

    @Override
    protected void renderRow(WView results, Row entry) {
        WHorizontalList row = results.add(theme.horizontalList()).expandX().widget();
        var detail = row.add(theme.verticalList()).expandCellX().widget();
        detail.spacing = 1;
        detail.add(theme.label(entry.title() + "  ·  " + entry.binding(), 310));
        detail.add(secondary(entry.category() + " · " + entry.note()
            + (entry.assigned() && entry.release() ? " · Off on release" : "")));
        button(row, "Edit bind", "Open this module's shortcut controls.", () -> {
            Module module = Modules.get().get(entry.id());
            if (module != null) {
                var screen = theme.moduleScreen(module);
                if (screen instanceof ModuleScreen settings) settings.showShortcutFirst();
                mc.gui.setScreen(screen);
            }
        });
    }

    @Override
    protected String emptyMessage() {
        return switch (scope) {
            case Assigned -> "No assigned shortcuts match. Try Unassigned to find a module to bind.";
            case Shared -> "No identical module shortcuts match.";
            case Overlap -> "No plain keys and modified shortcuts overlap in these results.";
            case Unassigned -> "No unassigned modules match.";
            case All -> "No modules match the search.";
        };
    }

    private void copy() {
        List<Row> rows = find(query);
        if (rows.isEmpty()) {
            feedback.set("There are no matching shortcuts to copy.");
            return;
        }
        int count = Math.min(rows.size(), EXPORT_LIMIT);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < count; i++) {
            Row row = rows.get(i);
            text.append(row.title()).append(": ").append(row.binding());
            if (row.assigned()) text.append(" (").append(row.note()).append(')');
            text.append('\n');
        }
        mc.keyboardHandler.setClipboard(text.toString());
        feedback.set("Copied " + count + (count == 1 ? " shortcut." : " shortcuts.")
            + (count == rows.size() ? "" : " Some results were omitted."));
    }
}
