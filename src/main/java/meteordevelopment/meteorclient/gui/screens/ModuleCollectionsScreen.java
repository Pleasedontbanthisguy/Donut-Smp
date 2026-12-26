/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.screens;

import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.menu.ModuleCollections;
import meteordevelopment.meteorclient.gui.menu.ModuleCollections.Result;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.containers.WHorizontalList;
import meteordevelopment.meteorclient.gui.widgets.containers.WView;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.systems.config.Config;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

public final class ModuleCollectionsScreen extends ModuleBrowserScreen<Module> {
    private static final Comparator<Module> BY_TITLE = Comparator.comparing(
        (Module module) -> module.title, String.CASE_INSENSITIVE_ORDER).thenComparing(module -> module.name);

    private final ModuleCollections library;
    private String selected;
    private Membership membership = Membership.Saved;
    private WTextBox name;
    private WLabel counts;
    private WLabel feedback;
    private String message = "";
    private Set<String> members = Set.of();
    private boolean changed;

    public ModuleCollectionsScreen(GuiTheme theme) {
        super(theme, "Module collections", "Group modules for quick access. A collection does not toggle modules.",
            "Search modules…");
        library = Config.get().moduleCollections;
        selected = firstName();
    }

    @Override
    protected void addControls() {
        List<String> names = library.names();
        if (selected == null || !names.contains(selected)) selected = firstName();

        WHorizontalList selection = add(theme.horizontalList()).expandX().widget();
        if (!names.isEmpty()) {
            var picker = selection.add(theme.dropdown(names.toArray(String[]::new), selected)).expandCellX().widget();
            picker.tooltip = "Choose a saved collection.";
            picker.action = () -> {
                selected = picker.get();
                name.set(selected);
                showFeedback("");
                refreshFirstPage();
            };
        } else {
            selection.add(secondary("No collections yet")).expandCellX();
        }

        var filter = selection.add(theme.dropdown(membership)).widget();
        filter.tooltip = "Show saved members, available modules, or both.";
        filter.action = () -> {
            membership = filter.get();
            refreshFirstPage();
        };

        WHorizontalList naming = add(theme.horizontalList()).expandX().widget();
        name = naming.add(theme.textBox(selected == null ? "" : selected, "Collection name…"))
            .minWidth(126).expandX().widget();
        button(naming, "Create", "Create an empty collection with the entered name.", this::create);
        if (selected != null) {
            button(naming, "Rename", "Rename the selected collection using the entered name.", this::rename);
            button(naming, "Duplicate", "Copy the selected members into a collection with a new name.", this::duplicate);
        }

        WHorizontalList details = add(theme.horizontalList()).expandX().widget();
        counts = details.add(secondary("")).expandCellX().widget();
        if (selected != null) {
            var delete = details.add(theme.confirmedButton("Delete", "Confirm delete")).widget();
            delete.tooltip = "Delete this collection without changing its modules.";
            delete.action = this::delete;
        }
        feedback = add(secondary(message)).expandX().widget();
    }

    @Override
    protected List<Module> find(String query) {
        ModuleCollections.Collection collection = library.get(selected);
        members = collection == null ? Set.of() : collection.modules();
        if (collection == null) {
            counts.set("0 collections");
            return List.of();
        }

        List<Module> visible = new ArrayList<>();
        List<Module> hidden = Config.get().hiddenModules.get();
        int visibleMembers = 0;
        for (Module module : Modules.get().getAll()) {
            if (hidden.contains(module)) continue;
            boolean saved = members.contains(module.name);
            if (saved) visibleMembers++;
            if (!membership.includes(saved)) continue;
            String text = module.title + " " + module.name + " " + module.category.name + " " + String.join(" ", module.aliases);
            if (matches(query, text)) visible.add(module);
        }
        visible.sort(BY_TITLE);
        int unavailable = members.size() - visibleMembers;
        counts.set(visibleMembers + " saved here" + (unavailable == 0 ? "" : " · " + unavailable + " hidden or unavailable"));
        return visible;
    }

    @Override
    protected void renderRow(WView results, Module module) {
        WHorizontalList row = results.add(theme.horizontalList()).expandX().widget();
        var details = row.add(theme.verticalList()).expandCellX().widget();
        details.spacing = 1;
        details.add(theme.label(module.title));
        details.add(secondary(module.category.name + (members.contains(module.name) ? " · Saved" : "")));
        button(row, "Settings", "Open " + module.title + " settings.", () -> openSettings(module));
        boolean saved = members.contains(module.name);
        button(row, saved ? "Remove" : "Add", saved ? "Remove from this collection." : "Add to this collection.",
            () -> updateMember(module));
    }

    @Override
    protected String emptyMessage() {
        if (selected == null) return "Name a collection and select Create to start.";
        return switch (membership) {
            case Saved -> "No saved modules match. Switch to Available to add modules.";
            case Available -> "No available modules match the search.";
            case All -> "No modules match the search.";
        };
    }

    private void create() {
        applyNameChange(library.create(name.get()), name.get());
    }

    private void rename() {
        applyNameChange(library.rename(selected, name.get()), name.get());
    }

    private void duplicate() {
        applyNameChange(library.duplicate(selected, name.get()), name.get());
    }

    private void applyNameChange(Result result, String newName) {
        showFeedback(result.message);
        if (result != Result.Saved) return;
        selected = newName.strip();
        if (membership == Membership.Saved && library.get(selected).modules().isEmpty()) membership = Membership.Available;
        rebuild();
    }

    private void delete() {
        Result result = library.delete(selected);
        showFeedback(result.message);
        if (result != Result.Deleted) return;
        selected = firstName();
        rebuild();
    }

    private void rebuild() {
        changed = true;
        refreshFirstPage();
        // A picker can't replace its own option list while handling an input event.
        taskAfterRender = this::reload;
    }

    private void updateMember(Module module) {
        Result result = library.toggleMember(selected, module.name);
        showFeedback(result.message);
        if (result == Result.Added || result == Result.Removed) {
            changed = true;
            requestRefresh(false);
        }
    }

    private void showFeedback(String text) {
        message = text;
        feedback.set(text);
    }

    private String firstName() {
        List<String> names = library.names();
        return names.isEmpty() ? null : names.getFirst();
    }

    @Override
    protected void onClosed() {
        if (changed) {
            Config.get().save();
            changed = false;
        }
    }

    private enum Membership {
        Saved, Available, All;

        boolean includes(boolean saved) {
            return this == All || (this == Saved) == saved;
        }
    }
}
