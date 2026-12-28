/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

import java.util.List;
import java.util.Map;

import static meteordevelopment.meteorclient.systems.modules.world.ChunkInsights.Kind.*;

public final class ChunkSectionSurveyTest {
    public static void main(String[] args) {
        var markers = List.of(
            marker(-15, -32, STORAGE), marker(-14, -17, STORAGE), marker(-13, -17, SPAWNER),
            marker(-15, -16, SPIDER), marker(-14, -1, TRIAL_SPAWNER), marker(-13, -1, VAULT),
            marker(-15, 16, DEBRIS));
        var result = new ChunkInsights.Result(new ChunkPos(-1, 1), markers, 0, 2, 5,
            Map.of(STORAGE, 2, SPAWNER, 1, SPIDER, 1, TRIAL_SPAWNER, 1, VAULT, 1, DEBRIS, 1), false);
        var bands = result.surveyBands();
        check(bands.size() == 2 && result.surveyed == 5, "five target markers group into two outlines; vault and debris are excluded");
        check(bands.getFirst().min().equals(new BlockPos(-15, -32, 18))
            && bands.getFirst().max().equals(new BlockPos(-13, -17, 18))
            && bands.getFirst().label().equals("2 storage + 1 spawner | Y -32 to -17"),
            "lower band has tight bounds and a combined count");
        check(bands.getLast().min().getY() == -16 && bands.getLast().label().equals("2 spawners | Y -16 to -1"),
            "adjacent negative section is separate and includes both spawner variants");
        check(result.surveyBands() == bands, "a rendered result reuses the same grouping");
        var preview = ChunkSectionSurvey.group(markers.subList(0, 1), true, 2);
        check(preview.getFirst().label().endsWith("| sampled | preview"), "limited early scans identify their counts as samples");
    }

    private static ChunkInsights.Marker marker(int x, int y, ChunkInsights.Kind kind) {
        return new ChunkInsights.Marker(new BlockPos(x, y, 18), kind);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
