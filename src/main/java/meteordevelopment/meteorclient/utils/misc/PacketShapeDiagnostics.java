/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.utils.misc;

import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/** Rate-limited diagnostics containing packet structure only, never packet values. */
public final class PacketShapeDiagnostics {
    private static final int MAX_SHAPES = 16;
    private final Set<String> shapes = new HashSet<>();
    private final Consumer<String> sink;
    private boolean suppressed;

    public PacketShapeDiagnostics(String reader) {
        this(shape -> LoggerFactory.getLogger("Meteor Packet Diagnostics").warn("{}: {}", reader, shape));
    }

    public PacketShapeDiagnostics(Consumer<String> sink) {
        this.sink = Objects.requireNonNull(sink);
    }

    public void report(String shape) {
        if (shapes.contains(shape)) return;
        if (shapes.size() < MAX_SHAPES) {
            shapes.add(shape);
            sink.accept(shape);
        } else if (!suppressed) {
            suppressed = true;
            sink.accept("additional packet shapes suppressed for this session");
        }
    }

    public void clear() {
        shapes.clear();
        suppressed = false;
    }
}
