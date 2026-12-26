/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules;

public final class ModuleSearchTest {
    public static void main(String[] args) {
        var exact = new ModuleSearch("  STORAGE_ESP ");
        check(exact.score("Storage ESP") < exact.score("Storage ESP Groups"), "exact title outranks extended title");
        check(exact.score("Storage ESP Groups") < exact.score("Live Storage ESP"), "prefix outranks substring");
        check(new ModuleSearch("glow-radius").score("Glow Radius") == 0, "accepts setting IDs with separators");
        check(new ModuleSearch("esp  sto").score("Storage ESP") < ModuleSearch.NO_MATCH, "supports reversed partial words");
        check(new ModuleSearch("storagf").score("Storage ESP") < ModuleSearch.NO_MATCH, "a typo still finds a title word");
        check(new ModuleSearch("st").score("ESP") == ModuleSearch.NO_MATCH, "short unrelated terms do not get fuzzy suggestions");
        check(new ModuleSearch("water unicorn").score("Water Bucket") == ModuleSearch.NO_MATCH, "every query term matters");
        check(new ModuleSearch("---").score("Storage ESP") == ModuleSearch.NO_MATCH, "punctuation does not match the whole catalog");
        check(new ModuleSearch("x".repeat(100_000)).score("Storage ESP") == ModuleSearch.NO_MATCH, "oversized paste is bounded");
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}
