/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.misc;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.message.Message;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class TroubleshootingErrorsTest {
    public static void main(String[] args) throws Exception {
        boundedRedaction();
        captureAndStop();
        boundedHistory();
        clearingRejectsInFlightEvents();
    }

    private static void boundedRedaction() {
        String cleaned = TroubleshootingErrors.clean("connection 192.0.2.42\n" + "x".repeat(1500));
        check(!cleaned.contains("192.0.2.42") && !cleaned.contains("\n"), "known addresses and controls are cleaned");
        check(cleaned.codePointCount(0, cleaned.length()) <= 320, "one excerpt is bounded");
        check(TroubleshootingErrors.clean(null).isEmpty(), "missing text is safe");
        String secret = TroubleshootingErrors.clean("failure access_token=synthetic-value; status=403");
        check(secret.contains("access_token=[redacted]") && secret.contains("status=403")
            && !secret.contains("synthetic-value"), "report excerpts redact credential fields");
    }

    private static void captureAndStop() {
        var capture = new TroubleshootingErrors();
        check(capture.start(), "the log appender can attach");
        try {
            var logger = LogManager.getLogger("projectu.troubleshooting.test");
            logger.error("synthetic diagnostic error at 192.0.2.42", new IllegalStateException("private detail"));
            var snapshot = capture.snapshot();
            var entry = snapshot.entries().stream().filter(item -> item.message().contains("synthetic diagnostic error"))
                .findFirst().orElseThrow(() -> new AssertionError("error event was not captured"));
            check(!entry.message().contains("192.0.2.42") && entry.exception().contains("IllegalStateException"),
                "the report receives a redacted message and exception class");
            check(!entry.frames().isEmpty() && entry.frames().size() <= 4, "stack excerpt is bounded");
            capture.stop();
            int size = capture.snapshot().entries().size();
            logger.error("synthetic after-stop event");
            check(!capture.snapshot().attached() && capture.snapshot().entries().size() == size,
                "stopping detaches the appender while retaining previous evidence");
            capture.clear();
            check(capture.snapshot().entries().isEmpty(), "captured excerpts can be cleared");
        } finally {
            capture.stop();
        }
    }

    private static void boundedHistory() {
        var capture = new TroubleshootingErrors();
        check(capture.start(), "a new capture can start after the previous one stopped");
        try {
            var logger = LogManager.getLogger("projectu.troubleshooting.bounds");
            for (int i = 0; i < TroubleshootingErrors.LIMIT + 5; i++) logger.error("bounded synthetic event {}", i);
            var snapshot = capture.snapshot();
            check(snapshot.entries().size() == TroubleshootingErrors.LIMIT && snapshot.omitted() == 5,
                "the warning/error buffer evicts and counts older entries");
            check(snapshot.entries().getFirst().message().contains("event 5")
                    && snapshot.entries().getLast().message().contains("event " + (TroubleshootingErrors.LIMIT + 4)),
                "bounded history retains the newest events in chronological order");
        } finally {
            capture.stop();
        }
    }

    private static void clearingRejectsInFlightEvents() throws Exception {
        var capture = new TroubleshootingErrors();
        check(capture.start(), "capture can start for a concurrent clear");
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        Message message = new Message() {
            @Override public String getFormattedMessage() {
                entered.countDown();
                try {
                    if (!release.await(5, TimeUnit.SECONDS)) throw new AssertionError("timed out waiting for clear");
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(error);
                }
                return "before clear";
            }
            @Override public String getFormat() { return "before clear"; }
            @Override public Object[] getParameters() { return null; }
            @Override public Throwable getThrowable() { return null; }
        };
        var field = TroubleshootingErrors.class.getDeclaredField("appender");
        field.setAccessible(true);
        Appender appender = (Appender) field.get(capture);
        var event = Log4jLogEvent.newBuilder().setLevel(Level.ERROR).setLoggerName("test").setMessage(message).build();
        Thread thread = new Thread(() -> appender.append(event));
        thread.start();
        try {
            check(entered.await(5, TimeUnit.SECONDS), "the event must begin formatting before clear");
            capture.clear();
        } finally {
            release.countDown();
            thread.join(5000);
            capture.stop();
        }
        check(!thread.isAlive() && capture.snapshot().entries().isEmpty(),
            "an event already formatting before clear cannot reappear afterward");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
