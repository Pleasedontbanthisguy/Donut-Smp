/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.misc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;

public final class TroubleshootingCrashReportsTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("troubleshooting-crash-test");
        try {
            check(TroubleshootingCrashReports.newest(root) == null, "a missing crash directory is handled");
            Path directory = Files.createDirectory(root.resolve("crash-reports"));
            check(TroubleshootingCrashReports.newest(root) == null, "an empty crash directory is handled");
            Path old = directory.resolve("old.txt");
            Path recent = directory.resolve("recent.txt");
            Files.writeString(old, "older report");
            Files.writeString(recent, "new report from 192.0.2.42");
            Files.setLastModifiedTime(old, FileTime.fromMillis(1000));
            Files.setLastModifiedTime(recent, FileTime.fromMillis(2000));
            var result = TroubleshootingCrashReports.newest(root);
            check(result != null && result.text().contains("new report") && !result.text().contains("192.0.2.42"),
                "the newest report is selected and known addresses are redacted");
            check(!result.truncated() && !result.partialSelection(), "a small selection is complete");
            Files.writeString(recent, "error " + "x".repeat(TroubleshootingCrashReports.BYTE_LIMIT + 32), StandardCharsets.UTF_8);
            Files.setLastModifiedTime(recent, FileTime.fromMillis(3000));
            result = TroubleshootingCrashReports.newest(root);
            check(result.truncated() && result.text().getBytes(StandardCharsets.UTF_8).length <= TroubleshootingCrashReports.BYTE_LIMIT,
                "large crash reports are capped and marked truncated");
            try {
                Files.createSymbolicLink(directory.resolve("link.txt"), old);
                Files.setLastModifiedTime(old, FileTime.fromMillis(4000));
                result = TroubleshootingCrashReports.newest(root);
                check(result.text().equals("older report"), "symbolic links are not selected as separate files");
            } catch (UnsupportedOperationException | SecurityException ignored) {
                // Some platforms do not support creating symbolic links.
            } catch (java.io.IOException ignored) {
                // Creating symbolic links can require additional platform permissions.
            }
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
