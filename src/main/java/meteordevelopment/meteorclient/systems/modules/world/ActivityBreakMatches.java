/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Matches break progress not attributed to a tracked player with removal of the same block. */
final class ActivityBreakMatches {
    static final long MAX_DELAY_MS = 10_000;

    record Match(BlockPos block, long breakTime, long removalTime, boolean unloadedReport) {
        Match { block = block.immutable(); }
        long delay() { return removalTime - breakTime; }
    }

    private static final class Pair {
        ActivityJournal.Observation breaking;
        ActivityJournal.Observation removal;
    }

    private ActivityBreakMatches() {}

    static List<Match> collect(List<ActivityJournal.Observation> observations) {
        Map<BlockPos, Pair> positions = new HashMap<>();
        for (var observation : observations) {
            if (observation == null || (observation.kind() != ActivityJournal.Kind.BREAK_REPORT
                && observation.kind() != ActivityJournal.Kind.REMOVED)) continue;
            Pair pair = positions.computeIfAbsent(observation.position(), _ -> new Pair());
            if (observation.kind() == ActivityJournal.Kind.BREAK_REPORT) {
                if (pair.breaking == null || observation.time() > pair.breaking.time()) pair.breaking = observation;
            } else if (pair.removal == null || observation.time() > pair.removal.time()) {
                pair.removal = observation;
            }
        }

        List<Match> matches = new ArrayList<>();
        for (var entry : positions.entrySet()) {
            Pair pair = entry.getValue();
            if (pair.breaking == null || pair.removal == null || pair.removal.time() < pair.breaking.time()) continue;
            long elapsed = pair.removal.time() - pair.breaking.time();
            if (elapsed < 0 || elapsed > MAX_DELAY_MS) continue;
            matches.add(new Match(entry.getKey(), pair.breaking.time(), pair.removal.time(), pair.breaking.unloaded()));
        }
        matches.sort(Comparator.comparingLong(Match::removalTime).reversed()
            .thenComparingInt(match -> match.block().getX())
            .thenComparingInt(match -> match.block().getY())
            .thenComparingInt(match -> match.block().getZ()));
        return List.copyOf(matches);
    }
}
