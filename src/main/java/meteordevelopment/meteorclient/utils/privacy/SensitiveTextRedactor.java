/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.utils.privacy;

import java.util.regex.Pattern;

/** Masks common credential forms in diagnostic text without interpreting it as a protocol. */
final class SensitiveTextRedactor {
    private static final Pattern URL_USERINFO = Pattern.compile("(?i)\\b(https?://)[^\\s/@]+@");
    private static final Pattern COOKIE = Pattern.compile("(?i)(?<![\\w-])((?:set-)?cookie[ \\t]*:[ \\t]*)[^\\r\\n]*");
    private static final Pattern AUTH_SCHEME = Pattern.compile(
        "(?i)(?<![\\w-])((?:proxy-)?authorization[ \\t]*[:=][ \\t]*)(?:bearer|basic)[ \\t]+[^\\s,;&}]+"
    );
    private static final Pattern FIELD = Pattern.compile(
        "(?im)(?<![\\w-])([\"']?(?:access[ _-]?token|refresh[ _-]?token|id[ _-]?token|client[ _-]?secret|"
            + "api[ _-]?key|session[ _-]?(?:id|token)|password|passwd|token|(?:proxy-)?authorization)[\"']?[ \\t]*[:=][ \\t]*)"
            + "(?!\\[redacted\\])(?:\"(?:\\\\.|[^\"\\\\\\r\\n])*(?:\"|$)|'(?:\\\\.|[^'\\\\\\r\\n])*(?:'|$)|[^\\s,;&}\\]]+)"
    );

    private SensitiveTextRedactor() {}

    static String redact(String text) {
        text = URL_USERINFO.matcher(text).replaceAll("$1[redacted]@");
        text = COOKIE.matcher(text).replaceAll("$1[redacted]");
        text = AUTH_SCHEME.matcher(text).replaceAll("$1[redacted]");
        return FIELD.matcher(text).replaceAll("$1[redacted]");
    }
}
