/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.misc;

import meteordevelopment.meteorclient.utils.privacy.PrivacyRedactor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;

/** Reads one bounded local crash report only when the user requests it. */
final class TroubleshootingCrashReports {
    static final int BYTE_LIMIT = 64 * 1024;
    private static final int FILE_LIMIT = 2048;

    record Result(String text, boolean truncated, boolean partialSelection) {}

    static Result newest(Path gameDirectory) throws IOException {
        Path directory = gameDirectory.resolve("crash-reports");
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) return null;
        Path newest = null;
        long newestTime = Long.MIN_VALUE;
        int examined = 0;
        boolean partial = false;
        try (var paths = Files.newDirectoryStream(directory, "*.txt")) {
            for (Path path : paths) {
                if (++examined > FILE_LIMIT) { partial = true; break; }
                BasicFileAttributes attributes;
                try {
                    attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                } catch (IOException ignored) {
                    partial = true;
                    continue;
                }
                if (!attributes.isRegularFile()) continue;
                long time = attributes.lastModifiedTime().toMillis();
                if (newest == null || time > newestTime || time == newestTime
                    && path.getFileName().toString().compareTo(newest.getFileName().toString()) > 0) {
                    newest = path;
                    newestTime = time;
                }
            }
        }
        if (newest == null) return null;
        byte[] bytes;
        try (var stream = Files.newInputStream(newest, LinkOption.NOFOLLOW_LINKS)) {
            bytes = stream.readNBytes(BYTE_LIMIT + 1);
        }
        boolean truncated = bytes.length > BYTE_LIMIT;
        String text = new String(bytes, 0, Math.min(bytes.length, BYTE_LIMIT), StandardCharsets.UTF_8);
        return new Result(PrivacyRedactor.redact(text), truncated, partial);
    }
}
