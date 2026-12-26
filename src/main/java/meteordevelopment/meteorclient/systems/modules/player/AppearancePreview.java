/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.player;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.Optional;
import java.util.UUID;
import java.util.ArrayList;
import java.util.List;

final class AppearancePreview {
    private static final int MAX_ALIAS_LENGTH = 24;

    private AppearancePreview() {}

    static boolean isLocal(UUID local, UUID subject) {
        return local != null && local.equals(subject);
    }

    static String alias(String raw) {
        StringBuilder result = new StringBuilder();
        int length = 0;
        for (int index = 0; index < raw.length() && length < MAX_ALIAS_LENGTH;) {
            int cp = raw.codePointAt(index);
            index += Character.charCount(cp);
            if (cp == '§' || Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT
                || Character.getType(cp) == Character.SURROGATE || Character.getType(cp) == Character.LINE_SEPARATOR
                || Character.getType(cp) == Character.PARAGRAPH_SEPARATOR) continue;
            if (result.isEmpty() && Character.isWhitespace(cp)) continue;
            result.appendCodePoint(cp);
            length++;
        }
        return result.toString().stripTrailing();
    }

    static Component replaceName(Component original, String account, String alias) {
        if (alias.isEmpty() || alias.equals(account)) return original;

        // Keep scoreboard ranks, team decorations and Better Tab's formatting on either side of the name.
        var result = Component.empty();
        boolean[] replaced = {false};
        original.visitWithoutResult((style, text) -> {
            int position = replaced[0] ? -1 : nameIndex(text, account);
            if (position >= 0) {
                text = text.substring(0, position) + alias + text.substring(position + account.length());
                replaced[0] = true;
            }
            result.append(Component.literal(text).setStyle(style));
            return Optional.empty();
        }, Style.EMPTY);
        // Some servers already supply a custom name. Keep that label intact and add the local preview beside it.
        return replaced[0] ? result : Component.literal(alias + " · ").append(original);
    }

    private record StyledPart(String text, Style style, int start) {}

    /** Replace complete account names across style boundaries without changing unrelated scoreboard text. */
    static Component replaceEmbeddedNames(Component original, String account, String alias) {
        if (original == null || account == null || account.isEmpty() || alias == null || alias.isEmpty() || alias.equals(account)) return original;
        List<StyledPart> parts = new ArrayList<>();
        StringBuilder plain = new StringBuilder();
        original.visitWithoutResult((style, text) -> {
            if (!text.isEmpty()) {
                parts.add(new StyledPart(text, style, plain.length()));
                plain.append(text);
            }
            return Optional.empty();
        }, Style.EMPTY);
        String full = plain.toString();
        int match = nameIndex(full, account);
        if (match < 0) return original;
        var result = Component.empty();
        int cursor = 0;
        do {
            appendRange(result, parts, cursor, match);
            for (StyledPart part : parts) {
                if (match >= part.start() && match < part.start() + part.text().length()) {
                    result.append(Component.literal(alias).setStyle(part.style()));
                    break;
                }
            }
            cursor = match + account.length();
            match = nameIndex(full, account, cursor);
        } while (match >= 0);
        appendRange(result, parts, cursor, full.length());
        return result;
    }

    private static void appendRange(net.minecraft.network.chat.MutableComponent result, List<StyledPart> parts, int from, int to) {
        for (StyledPart part : parts) {
            int start = Math.max(from, part.start()), end = Math.min(to, part.start() + part.text().length());
            if (start < end) result.append(Component.literal(part.text().substring(start - part.start(), end - part.start())).setStyle(part.style()));
        }
    }

    private static int nameIndex(String text, String account) {
        return nameIndex(text, account, 0);
    }

    private static int nameIndex(String text, String account, int offset) {
        if (account.isEmpty()) return -1;
        for (int start = text.indexOf(account, offset); start >= 0; start = text.indexOf(account, start + 1)) {
            int end = start + account.length();
            if ((start == 0 || !isNameCharacter(text.charAt(start - 1)))
                && (end == text.length() || !isNameCharacter(text.charAt(end)))) return start;
        }
        return -1;
    }

    private static boolean isNameCharacter(char c) {
        return c == '_' || Character.isLetterOrDigit(c);
    }

    static PlayerSkin withBody(PlayerSkin original, PlayerSkin preview) {
        return PlayerSkin.insecure(preview.body(), original.cape(), original.elytra(), preview.model());
    }
}
