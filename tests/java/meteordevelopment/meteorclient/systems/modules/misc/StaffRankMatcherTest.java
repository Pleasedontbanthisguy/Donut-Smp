/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.misc;

public final class StaffRankMatcherTest {
    public static void main(String[] args) {
        match(StaffRankMatcher.detect("Alex", "§c[ADMIN] ", null, null, null, null), "Admin", StaffRankMatcher.Source.Team);
        match(StaffRankMatcher.detect("Alex", null, " [Helper]", null, null, null), "Helper", StaffRankMatcher.Source.Team);
        match(StaffRankMatcher.detect("Alex", null, null, "moderator", null, null), "Mod", StaffRankMatcher.Source.Team);
        match(StaffRankMatcher.detect("Alex", null, null, null, "Server Staff", null), "Staff", StaffRankMatcher.Source.Team);
        match(StaffRankMatcher.detect("Alex", null, null, null, null, "[MOD] Alex"), "Mod", StaffRankMatcher.Source.Tab);
        match(StaffRankMatcher.detect("Alex", null, null, null, null, "Alex <Developer>"), "Developer", StaffRankMatcher.Source.Tab);
        match(StaffRankMatcher.detect("Alex", null, null, null, null, "[Admin] Nickname"), "Admin", StaffRankMatcher.Source.Tab);
        check(StaffRankMatcher.detect("AdminSteve", null, null, null, null, "AdminSteve") == null,
            "a rank substring inside a username is not a role");
        check(StaffRankMatcher.detect("Mod", null, null, "Mod", "Mod", "Mod") == null,
            "a player's account name alone is not a rank");
        check(StaffRankMatcher.detect("Alex", null, null, null, null, "ModdedAlex") == null,
            "an untagged nickname is not treated as a role");
        check(StaffRankMatcher.detect("Alex", "[moderation]", null, null, null, null) == null,
            "partial words do not match rank labels");
        check(StaffRankMatcher.detect("Alex", null, null, null, null, null) == null,
            "missing metadata does not imply staff status");
        match(StaffRankMatcher.detect("Alex", "[Owner]", null, null, null, "[Mod] Alex"), "Owner", StaffRankMatcher.Source.Team);
    }

    private static void match(StaffRankMatcher.Match match, String role, StaffRankMatcher.Source source) {
        check(match != null && match.role().equals(role) && match.source() == source, "expected " + role + " from " + source);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
