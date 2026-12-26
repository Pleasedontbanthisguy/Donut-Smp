/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.menu;

import meteordevelopment.meteorclient.utils.misc.Keybind;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ModuleShortcutIndex {
    private ModuleShortcutIndex() {}

    public record Input(String id, String title, String category, Keybind bind, boolean release, boolean hidden) {}

    public record Row(String id, String title, String category, String binding, boolean assigned,
                      boolean release, int sharesWith, int overrides, boolean modified) {
        public String note() {
            if (!assigned) return "No module shortcut";
            String shared = sharesWith > 0 ? "Shared with " + count(sharesWith, "module") : "";
            if (overrides > 0) {
                String other = modified ? "Overrides " + count(overrides, "plain bind")
                    : count(overrides, "modified shortcut") + " can override it";
                return shared.isEmpty() ? other : shared + " · " + other;
            }
            if (!shared.isEmpty()) return shared;
            return modified ? "Modified shortcut" : "Unique shortcut";
        }

        private static String count(int number, String name) {
            return number + " " + name + (number == 1 ? "" : "s");
        }
    }

    public enum Scope {
        Assigned, Shared, Overlap, Unassigned, All;

        public boolean includes(Row row) {
            return switch (this) {
                case Assigned -> row.assigned();
                case Shared -> row.sharesWith() > 0;
                case Overlap -> row.overrides() > 0;
                case Unassigned -> !row.assigned();
                case All -> true;
            };
        }
    }

    public static List<Row> build(List<Input> modules) {
        Map<Keybind, Integer> identical = new HashMap<>();
        Map<String, Integer> plainByKey = new HashMap<>();
        Map<String, Integer> modifiedByKey = new HashMap<>();
        for (Input module : modules) {
            Keybind bind = module.bind();
            if (!bind.isSet()) continue;
            identical.merge(bind, 1, Integer::sum);
            Map<String, Integer> byKey = bind.hasMods() ? modifiedByKey : plainByKey;
            byKey.merge(bind.key.getName(), 1, Integer::sum);
        }

        List<Row> results = new ArrayList<>();
        for (Input module : modules) {
            if (module.hidden()) continue;
            Keybind bind = module.bind();
            boolean assigned = bind.isSet();
            int sharesWith = assigned ? identical.get(bind) - 1 : 0;
            // The runtime checks modified chords first. Plain and modified shortcuts don't both fire.
            Map<String, Integer> opposite = bind.hasMods() ? plainByKey : modifiedByKey;
            int overrides = assigned ? opposite.getOrDefault(bind.key.getName(), 0) : 0;
            results.add(new Row(module.id(), module.title(), module.category(), bind.toString(), assigned,
                module.release(), sharesWith, overrides, bind.hasMods()));
        }
        results.sort(Comparator.comparing(Row::title, String.CASE_INSENSITIVE_ORDER).thenComparing(Row::id));
        return List.copyOf(results);
    }
}
