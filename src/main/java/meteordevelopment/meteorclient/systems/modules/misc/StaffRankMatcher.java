/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.misc;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds explicit rank words in metadata; a matching label is not proof of staff status. */
final class StaffRankMatcher {
    private static final int TEXT_LIMIT = 512;
    private static final Pattern WORD = Pattern.compile("[a-z0-9_]+");
    private static final Pattern BRACKETED = Pattern.compile("\\[([^\\[\\]]{1,64})\\]|<([^<>]{1,64})>");
    private static final Map<String, String> RANKS = Map.ofEntries(
        Map.entry("owner", "Owner"), Map.entry("admin", "Admin"), Map.entry("administrator", "Admin"),
        Map.entry("mod", "Mod"), Map.entry("moderator", "Mod"), Map.entry("srmod", "Mod"),
        Map.entry("seniormod", "Mod"), Map.entry("jrmod", "Mod"), Map.entry("juniormod", "Mod"),
        Map.entry("trialmod", "Mod"), Map.entry("helper", "Helper"), Map.entry("staff", "Staff"),
        Map.entry("developer", "Developer"), Map.entry("dev", "Developer"));

    enum Source { Team, Tab }
    record Match(String role, Source source) {}

    static Match detect(String username, String prefix, String suffix, String teamName, String teamDisplay, String tabDisplay) {
        String role = findRole(prefix);
        if (role == null) role = findRole(suffix);
        if (role == null && !sameName(teamName, username)) role = findRole(teamName);
        if (role == null && !sameName(teamDisplay, username)) role = findRole(teamDisplay);
        if (role != null) return new Match(role, Source.Team);

        String tab = clean(tabDisplay);
        String account = clean(username);
        int index = accountPosition(tab, account);
        if (index >= 0) {
            role = findRole(tab.substring(0, index) + " " + tab.substring(index + account.length()));
        } else {
            // A nickname can replace the account name. Only inspect explicit tags in that case.
            Matcher tags = BRACKETED.matcher(tab);
            while (role == null && tags.find()) role = findRole(tags.group(1) != null ? tags.group(1) : tags.group(2));
        }
        return role == null ? null : new Match(role, Source.Tab);
    }

    private static int accountPosition(String tab, String account) {
        if (account.isEmpty()) return -1;
        int from = 0;
        while (from <= tab.length() - account.length()) {
            int index = tab.indexOf(account, from);
            if (index < 0) return -1;
            int end = index + account.length();
            if ((index == 0 || !nameChar(tab.charAt(index - 1))) && (end == tab.length() || !nameChar(tab.charAt(end)))) return index;
            from = index + 1;
        }
        return -1;
    }

    private static boolean nameChar(char c) {
        return c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_';
    }

    private static boolean sameName(String text, String username) {
        String a = clean(text).trim(), b = clean(username).trim();
        return !b.isEmpty() && a.equals(b);
    }

    private static String findRole(String value) {
        Matcher words = WORD.matcher(clean(value));
        while (words.find()) {
            String role = RANKS.get(words.group());
            if (role != null) return role;
        }
        return null;
    }

    private static String clean(String value) {
        if (value == null) return "";
        int length = Math.min(value.length(), TEXT_LIMIT);
        StringBuilder result = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            char c = value.charAt(i);
            if (c == '\u00a7' && i + 1 < length) { i++; continue; }
            result.append(Character.isISOControl(c) ? ' ' : c);
        }
        return result.toString().toLowerCase(Locale.ROOT);
    }
}
