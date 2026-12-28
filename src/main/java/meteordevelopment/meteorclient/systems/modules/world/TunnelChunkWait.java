/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

/** Tracks the specific chunk needed for a tunnel column and paces repeated detour searches. */
final class TunnelChunkWait {
    private static final int RETRY_INTERVAL = 5;
    private static final int TICKS_PER_SECOND = 20;

    private @Nullable Dependency dependency;
    private TunnelRoute.@Nullable Step detourOrigin;
    private int ticks;

    record Dependency(BlockPos column, ChunkPos chunk) {
        static Dependency forBlock(BlockPos column, @Nullable BlockPos missingBlock) {
            return new Dependency(column.immutable(), ChunkPos.containing(missingBlock == null ? column : missingBlock));
        }
    }

    boolean timedOut(Dependency next, int seconds) {
        if (!next.equals(dependency)) {
            dependency = next;
            ticks = 0;
        }
        if (ticks < Integer.MAX_VALUE) ticks++;
        return seconds > 0 && ticks >= (long) seconds * TICKS_PER_SECOND;
    }

    void detourFrom(TunnelRoute.@Nullable Step origin) {
        detourOrigin = origin;
    }

    @Nullable Dependency deferDetour(TunnelRoute.Step from, Predicate<ChunkPos> loaded) {
        if (dependency == null || !from.equals(detourOrigin) || ticks % RETRY_INTERVAL == 0) return null;
        return loaded.test(dependency.chunk()) ? null : dependency;
    }

    int elapsedSeconds() {
        return ticks / TICKS_PER_SECOND;
    }

    void clear() {
        dependency = null;
        detourOrigin = null;
        ticks = 0;
    }
}
