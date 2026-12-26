/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.misc;

import meteordevelopment.meteorclient.utils.privacy.PrivacyRedactor;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.config.Property;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** An opt-in, bounded capture of recent warning and error excerpts. */
final class TroubleshootingErrors {
    static final int LIMIT = 64;
    private static final int INPUT_LIMIT = 1024;
    private static final int OUTPUT_LIMIT = 320;
    private static final String APPENDER_NAME = "PastagamerTroubleshooting";

    record Entry(long timeMillis, String level, String logger, String message, String exception, List<String> frames) {}
    record Snapshot(List<Entry> entries, long omitted, boolean attached) {}

    private final ArrayDeque<Entry> entries = new ArrayDeque<>();
    private LoggerContext context;
    private CaptureAppender appender;
    private long generation;
    private long clearEpoch;
    private long omitted;
    private boolean active;

    synchronized boolean start() {
        if (active) return attached();
        clear();
        if (!(LogManager.getContext(false) instanceof LoggerContext loggerContext)) return false;
        LoggerConfig root = loggerContext.getConfiguration().getRootLogger();
        if (root.getAppenders().containsKey(APPENDER_NAME)) return false;
        CaptureAppender next = new CaptureAppender(++generation);
        try {
            next.start();
            context = loggerContext;
            appender = next;
            active = true;
            root.addAppender(next, Level.WARN, null);
            loggerContext.updateLoggers();
            return attached();
        } catch (RuntimeException failure) {
            if (root.getAppenders().get(APPENDER_NAME) == next) root.removeAppender(APPENDER_NAME);
            active = false;
            appender = null;
            context = null;
            next.stop();
            return false;
        }
    }

    synchronized void stop() {
        active = false;
        generation++;
        if (context != null && appender != null) {
            LoggerConfig root = context.getConfiguration().getRootLogger();
            if (root.getAppenders().get(APPENDER_NAME) == appender) {
                root.removeAppender(APPENDER_NAME);
                context.updateLoggers();
            }
            appender.stop();
        }
        context = null;
        appender = null;
    }

    synchronized void clear() {
        clearEpoch++;
        entries.clear();
        omitted = 0;
    }

    synchronized Snapshot snapshot() {
        return new Snapshot(List.copyOf(entries), omitted, attached());
    }

    private boolean attached() {
        return active && context != null && appender != null
            && context.getConfiguration().getRootLogger().getAppenders().get(APPENDER_NAME) == appender;
    }

    private void capture(LogEvent event, long eventGeneration) {
        if (event == null || event.getLevel() == null || !event.getLevel().isMoreSpecificThan(Level.WARN)) return;
        long eventEpoch;
        synchronized (this) {
            if (!active || eventGeneration != generation) return;
            eventEpoch = clearEpoch;
        }
        String logger = clean(event.getLoggerName());
        String message = clean(event.getMessage() == null ? "" : event.getMessage().getFormattedMessage());
        Throwable thrown = event.getThrown();
        String exception = thrown == null ? "" : clean(thrown.getClass().getName());
        List<String> frames = new ArrayList<>();
        if (thrown != null) {
            StackTraceElement[] trace = thrown.getStackTrace();
            for (int i = 0; i < Math.min(4, trace.length); i++) frames.add(clean(trace[i].toString()));
        }
        Entry entry = new Entry(event.getTimeMillis(), event.getLevel().name(), logger, message, exception, List.copyOf(frames));
        synchronized (this) {
            if (!active || eventGeneration != generation || eventEpoch != clearEpoch) return;
            if (entries.size() == LIMIT) {
                entries.removeFirst();
                if (omitted < Long.MAX_VALUE) omitted++;
            }
            entries.addLast(entry);
        }
    }

    static String clean(String input) {
        if (input == null || input.isEmpty()) return "";
        String redacted = PrivacyRedactor.redact(input.substring(0, Math.min(input.length(), INPUT_LIMIT)));
        StringBuilder result = new StringBuilder(Math.min(redacted.length(), OUTPUT_LIMIT));
        redacted.codePoints().limit(OUTPUT_LIMIT).forEach(character -> result.appendCodePoint(Character.isISOControl(character) ? ' ' : character));
        return result.toString().strip();
    }

    private final class CaptureAppender extends AbstractAppender {
        private final long eventGeneration;

        CaptureAppender(long eventGeneration) {
            super(APPENDER_NAME, null, null, true, Property.EMPTY_ARRAY);
            this.eventGeneration = eventGeneration;
        }

        @Override
        public void append(LogEvent event) {
            try {
                capture(event, eventGeneration);
            } catch (RuntimeException ignored) {
                // Logging must not fail because an excerpt could not be captured.
            }
        }
    }
}
