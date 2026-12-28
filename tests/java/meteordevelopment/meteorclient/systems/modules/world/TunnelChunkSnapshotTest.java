/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

import java.util.function.Function;

import static meteordevelopment.meteorclient.systems.modules.world.TunnelSafety.Cell;
import static meteordevelopment.meteorclient.systems.modules.world.TunnelSafety.Check;

public final class TunnelChunkSnapshotTest {
    public static void main(String[] args) {
        var direct = preview(false, false);
        var cached = preview(true, false);
        check(direct.survey().equals(cached.survey()) && cached.survey().advance() == 48
            && cached.survey().blocksToMine() == 96, "caching preserves the full route and mining estimate");
        check(cached.lookups() == 4 && direct.lookups() > cached.lookups(),
            "the loaded preview should resolve each of its four chunks once");
        System.out.printf("48-block preview: %d direct chunk lookups, %d cached.%n", direct.lookups(), cached.lookups());

        var missingDirect = preview(false, true);
        var missingCached = preview(true, true);
        check(missingDirect.survey().equals(missingCached.survey()) && missingCached.survey().advance() == 18
            && missingCached.survey().obstruction() == Check.Unloaded && missingCached.lookups() == 3,
            "an unavailable neighbor remains unsafe and is only looked up once");

        var absent = new BlockPos(-1, 80, -16);
        var other = absent.east();
        var behind = new ChunkPos(-1, -1);
        int[] calls = {0};
        boolean[] available = {false};
        TunnelChunkSnapshot.Lookup<ChunkPos> lookup = (x, z) -> {
            calls[0]++;
            var chunk = new ChunkPos(x, z);
            return !available[0] && chunk.equals(behind) ? null : chunk;
        };
        var first = new TunnelChunkSnapshot<>(lookup);
        check(first.get(absent) == null && new ChunkPos(0, -1).equals(first.get(other)) && first.get(absent) == null
            && calls[0] == 2, "a miss is cached even after a visit to a different chunk");
        available[0] = true;
        check(behind.equals(new TunnelChunkSnapshot<>(lookup).get(absent)) && calls[0] == 3,
            "a new pass observes a chunk that arrived since the previous pass");
    }

    private static Run preview(boolean cache, boolean missing) {
        int[] lookups = {0};
        TunnelChunkSnapshot.Lookup<ChunkPos> lookup = (x, z) -> {
            lookups[0]++;
            return missing && z == 0 ? null : new ChunkPos(x, z);
        };
        var snapshot = new TunnelChunkSnapshot<>(lookup);
        Function<BlockPos, ChunkPos> readChunk = cache ? snapshot::get : pos -> lookup.get(pos.getX() >> 4, pos.getZ() >> 4);
        var survey = new TunnelTerrainSurvey(pos -> {
            if (readChunk.apply(pos) == null) return Cell.Unloaded;
            if (pos.getY() == 79) return Cell.Solid;
            return pos.getY() == 80 || pos.getY() == 81 ? Cell.Mineable : Cell.Air;
        }, pos -> {
            check(readChunk.apply(pos) != null, "an estimate only reads known terrain");
            return 10;
        });
        var origin = new BlockPos(8, 80, -20);
        var view = TunnelPreview.survey(0, 3, 24, 48, new TunnelCost.Model(TunnelCost.Preference.Fastest, 12),
            step -> survey.column(origin.offset(step.side(), 0, step.forward())), step -> false);
        return new Run(view, lookups[0]);
    }

    private record Run(TunnelPreview.Survey survey, int lookups) {}

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
