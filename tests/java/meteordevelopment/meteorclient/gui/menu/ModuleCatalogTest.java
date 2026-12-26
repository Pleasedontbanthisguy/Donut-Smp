/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.menu;

import java.util.List;
import java.util.Set;

import static meteordevelopment.meteorclient.gui.menu.ModuleCatalog.Order.*;
import static meteordevelopment.meteorclient.gui.menu.ModuleCatalog.Status.*;

public final class ModuleCatalogTest {
    public static void main(String[] args) {
        var fast = new ModuleCatalog.Document("fast-place", "World", "Fast Place", "quick build", "block delay", "Place blocks more quickly");
        var speed = new ModuleCatalog.Document("speed", "Movement", "Speed", "bhop", "movement mode", "Moves faster");
        var mine = new ModuleCatalog.Document("speed-mine", "World", "Speed Mine", "mining", "block delay", "Mines quickly");
        var unused = new ModuleCatalog.Document("x", "Misc", "Extra", "", "", "speed");
        var catalog = new ModuleCatalog(List.of(unused, mine, speed, fast));

        check(keys(catalog.search("  SPEED  ", null, All, Relevance)).equals(List.of("speed", "speed-mine", "x")), "Exact match ranks first");
        check(keys(catalog.search("block delay", null, All, Name)).equals(List.of("fast-place", "speed-mine")), "Settings are searchable");
        check(keys(catalog.search("speed_mine", null, All, Relevance)).equals(List.of("speed-mine")), "Separators normalize to spaces");
        check(keys(catalog.search("bhop movement", null, All, Relevance)).equals(List.of("speed")), "Terms can match separate fields");
        check(keys(catalog.search("speed", "World", All, Relevance)).equals(List.of("speed-mine")), "Category constraint applies");
        check(catalog.search("not present", null, All, Name).isEmpty(), "Missing terms return no results");
        var storage = new ModuleCatalog.Document("storage-esp", "Render", "Storage ESP", "chest finder", "", "");
        var exactTypo = new ModuleCatalog.Document("storagf", "Misc", "Storagf", "", "", "");
        var suggestions = new ModuleCatalog(List.of(storage, exactTypo));
        check(keys(suggestions.search("storagf", null, All, Relevance)).equals(List.of("storagf", "storage-esp")),
            "Literal results rank ahead of typo suggestions");
        check(keys(suggestions.search("findfr", null, All, Relevance)).equals(List.of("storage-esp")),
            "A typo in a module alias can find its module");
        check(suggestions.search("storagf", "Render", All, Relevance).size() == 1,
            "Category filters still apply to typo suggestions");
        check(keys(catalog.search("block delaz", "World", All, Relevance, Set.of("fast-place"))).equals(List.of("fast-place")),
            "A suggested visible setting can bring its module into the filtered results");
        check(catalog.search("block delaz", "Movement", All, Relevance, Set.of("fast-place")).isEmpty(),
            "Setting suggestions cannot bypass category filters");
        check(catalog.search("---", null, All, Relevance).isEmpty(), "Separator-only input does not show all modules");
        check(catalog.search("x".repeat(100_000), null, All, Relevance).isEmpty(), "Oversized queries are bounded");
        check(catalog.search("", null, Enabled, Name).isEmpty(), "No enabled documents initially");
        check(speed.updateState(true, true), "State transition is reported");
        check(!speed.updateState(true, true), "Unchanged state is not reported");
        check(keys(catalog.search("", null, Favorites, Name)).equals(List.of("speed")), "Favorite filter updates");
        check(keys(catalog.search("", null, Enabled, Name)).equals(List.of("speed")), "Enabled filter updates");
        speed.updateState(false, true);
        check(catalog.search("", null, Enabled, Name).isEmpty(), "Deactivation removes the match");
        check(keys(catalog.search("", null, Disabled, Category)).equals(List.of("x", "speed", "fast-place", "speed-mine")), "Category sort stays deterministic");
        check(!speed.updateMembership(Favorites, true, true), "A favorite's enabled state does not change membership");
        check(!speed.updateMembership(Enabled, true, false), "An enabled filter does not rebuild when a favorite is unpinned");
        check(speed.updateMembership(Enabled, false, false), "Disabling a module removes it from an enabled view");
        check(speed.updateMembership(Favorites, false, true), "Pinning adds the module to a favorites view");
        check(!speed.updateMembership(All, true, false), "No module state changes membership in the unfiltered view");

        var ordered = catalog.search("", null, All, Category);
        var firstSections = ModuleCatalog.categorySections(ordered, ModuleCatalog.page(ordered, 0, 3));
        check(firstSections.equals(List.of(
            new ModuleCatalog.CategorySection("Misc", 0, 1, false),
            new ModuleCatalog.CategorySection("Movement", 1, 1, false),
            new ModuleCatalog.CategorySection("World", 2, 2, false))),
            "Section headings align to result rows and count matching modules beyond the page");
        var continued = ModuleCatalog.categorySections(ordered, ModuleCatalog.page(ordered, 1, 3));
        check(continued.equals(List.of(new ModuleCatalog.CategorySection("World", 0, 2, true))),
            "A page that starts inside a category repeats the heading as a continuation");
        var filteredWorld = catalog.search("speed", "World", All, Category);
        check(ModuleCatalog.categorySections(filteredWorld, ModuleCatalog.page(filteredWorld, 0, 24))
            .equals(List.of(new ModuleCatalog.CategorySection("World", 0, 1, false))),
            "Section totals reflect the search, not the entire category");
        List<ModuleCatalog.Hit> empty = List.of();
        check(ModuleCatalog.categorySections(empty, ModuleCatalog.page(empty, 0, 24)).isEmpty(),
            "No empty headings are created when there are no results");

        var results = List.of("a", "b", "c", "d", "e");
        check(ModuleCatalog.page(results, 1, 2).entries().equals(List.of("c", "d")), "Full page");
        var last = ModuleCatalog.page(results, 99, 2);
        check(last.index() == 2 && last.first() == 4 && last.pages() == 3 && last.entries().equals(List.of("e")), "Page clamps to final partial page");
        check(ModuleCatalog.page(results, -1, 2).index() == 0, "Negative page clamps to first");
        check(ModuleCatalog.page(List.of(), 99, 2).entries().isEmpty(), "Empty result page");
        try {
            ModuleCatalog.page(results, 1, 0);
            throw new AssertionError("Zero page size accepted");
        } catch (IllegalArgumentException expected) {
            // Invalid inputs should fail before division.
        }
    }

    private static List<String> keys(List<ModuleCatalog.Hit> hits) {
        return hits.stream().map(hit -> hit.document().key).toList();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
