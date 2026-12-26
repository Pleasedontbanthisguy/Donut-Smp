/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules;

import java.util.Locale;
import java.util.regex.Pattern;

public final class ModuleSearch {
    public static final int NO_MATCH = Integer.MAX_VALUE;
    private static final int MAX_QUERY_LENGTH = 128;
    private static final Pattern SEPARATOR = Pattern.compile("[^\\p{L}\\p{N}]+");
    private final String query;
    private final String[] words;
    private int[] editRow;

    public ModuleSearch(String text) {
        query = text.length() <= MAX_QUERY_LENGTH ? normalize(text) : "";
        words = query.split(" ");
    }

    public int score(String text) {
        if (query.isEmpty()) return NO_MATCH;
        String title = normalize(text);
        if (title.equals(query)) return 0;
        int lengthPenalty = Math.clamp(title.length() - query.length(), 0, 127);
        if (title.startsWith(query)) return 1 + lengthPenalty;
        if (title.contains(query)) return 128 + lengthPenalty;

        String[] titleWords = title.split(" ");
        if (words.length > 1 && matchesWords(titleWords)) return 256 + lengthPenalty;

        // A short search should not suggest nearly every module after a typo.
        int limit = query.length() >= 8 ? 2 : query.length() >= 4 ? 1 : 0;
        if (limit == 0) return NO_MATCH;
        int distance = distance(title, limit);
        if (words.length == 1) {
            for (String word : titleWords) distance = Math.min(distance, distance(word, limit));
        }
        return distance <= limit ? 512 + distance * 128 + lengthPenalty : NO_MATCH;
    }

    private boolean matchesWords(String[] candidates) {
        if (words.length > candidates.length) return false;
        for (String word : words) {
            boolean found = false;
            for (String candidate : candidates) {
                if (candidate.startsWith(word)) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }

    private int distance(String candidate, int limit) {
        int length = query.length();
        if (Math.abs(length - candidate.length()) > limit) return NO_MATCH;
        // Reuse one row for a search, and stop once the candidate exceeds the edit budget.
        if (editRow == null) editRow = new int[length + 1];
        for (int j = 0; j <= length; j++) editRow[j] = j;
        for (int i = 1; i <= candidate.length(); i++) {
            int diagonal = editRow[0];
            editRow[0] = i;
            int best = i;
            char letter = candidate.charAt(i - 1);
            for (int j = 1; j <= length; j++) {
                int above = editRow[j];
                int substitute = diagonal + (letter == query.charAt(j - 1) ? 0 : 1);
                editRow[j] = Math.min(substitute, Math.min(above, editRow[j - 1]) + 1);
                diagonal = above;
                best = Math.min(best, editRow[j]);
            }
            if (best > limit) return NO_MATCH;
        }
        return editRow[length];
    }

    private static String normalize(String text) {
        return SEPARATOR.matcher(text.toLowerCase(Locale.ROOT)).replaceAll(" ").strip();
    }
}
