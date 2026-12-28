/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;
import java.util.ArrayList;
import java.util.List;

public final class ActivityRegionsTest {
    public static void main(String[] args) {
        List<ActivityJournal.Observation> observations = new ArrayList<>();
        for (int x = 0; x < 8; x++) observations.add(observation(ActivityJournal.Kind.ADDED, x, 0, 0, 10 + x, false));
        observations.add(observation(ActivityJournal.Kind.STORAGE_SOUND, 5, 0, 0, 25, true));
        observations.add(observation(ActivityJournal.Kind.TRACKED_BREAK, -1, -1, -1, 20, false));
        var regions = ActivityRegions.collect(observations);
        check(regions.size() == 2, "negative chunk and height band form a separate region");
        var strong = regions.stream().filter(r -> r.key().chunkX() == 0).findFirst().orElseThrow();
        var negative = regions.stream().filter(r -> r.key().chunkX() == -1).findFirst().orElseThrow();
        check(strong.score() == 8 && strong.observations() == 9 && strong.categories() == 2,
            "repeated reports are capped in the score while counts remain visible");
        check(strong.unloaded() == 1 && strong.anchor().equals(new BlockPos(5, 0, 0)) && strong.latest() == 25,
            "latest anchor and unloaded evidence are retained");
        check(negative.key().bandY() == -1 && negative.key().chunkZ() == -1, "negative positions use floor-based regions");
        check(ActivityRegions.evidence(strong).contains("Storage sound ×1"), "evidence names describe the source");
        var ranked = ActivityRegions.select(regions, ActivityRegions.Order.Strongest, 0, 1, 0, 0, 0, 0);
        check(ranked.getFirst().equals(strong), "strongest view sorts by clue score");
        var nearest = ActivityRegions.select(regions, ActivityRegions.Order.Nearest, 0, 1, -0.5, -0.5, -0.5, 0);
        check(nearest.getFirst().equals(negative), "nearest view uses 3D distance");
        var filtered = ActivityRegions.select(regions, ActivityRegions.Order.Newest, 1, 2, 0, 0, 0, 0);
        check(filtered.equals(List.of(strong)), "minimum signal types filter results");
        check(ActivityRegions.select(regions, ActivityRegions.Order.Strongest, 0, 1, -0.5, -0.5, -0.5, 2).equals(List.of(negative)),
            "display range excludes distant anchors");
        check(ActivityRegions.select(regions, ActivityRegions.Order.Nearest, 0, 1, Double.NaN, 0, 0, 0).isEmpty(), "invalid origin is rejected");
        check(ActivityRegions.age(61_500, 0).equals("1m 1s") && ActivityRegions.age(0, 10).equals("0s"), "age handles minutes and future timestamps");
        check(ActivityRegions.collect(List.of()).isEmpty(), "empty input has no regions");
        packetContextSupportsExistingClues();
    }

    private static void packetContextSupportsExistingClues() {
        var context = new ActivityPacketContext();
        var light = ActivityPacketContext.Kind.BLOCK_LIGHT;
        var particle = ActivityPacketContext.Kind.BLOCK_PARTICLE;
        var storage = observation(ActivityJournal.Kind.STORAGE_ACTION, -1, -18, -1, 1000, false);
        var ordinary = ActivityRegions.collect(List.of(storage)).getFirst();
        context.record(light, new BlockPos(-8, -24, -8), 995);
        context.record(particle, new BlockPos(-2, -19, -2), 1005);
        context.record(particle, new BlockPos(-3, -20, -3), 1006);
        check(ActivityRegions.collect(List.of(), context, 1010).isEmpty(), "packet context alone cannot create a region");
        var supported = ActivityRegions.collect(List.of(storage), context, 1010).getFirst();
        check(supported.score() == ordinary.score() + 2 && supported.context().size() == 2,
            "each nearby packet source contributes at most one point");
        check(supported.anchor().equals(storage.position()) && supported.latest() == storage.time()
            && supported.categories() == ordinary.categories() && supported.observations() == ordinary.observations(),
            "supporting packets do not replace anchor, recency, or primary observation counts");
        check(ActivityRegions.contextEvidence(supported).equals("Block particle report, Block light update"),
            "packet sources are shown as context");
        var otherSection = observation(ActivityJournal.Kind.ADDED, -1, -2, -1, 1000, false);
        var unloaded = observation(ActivityJournal.Kind.STORAGE_ACTION, -1, -18, -1, 1000, true);
        var unrelated = observation(ActivityJournal.Kind.ADDED, -1, -18, -1, -10_000, false);
        for (var unsupported : List.of(otherSection, unloaded, unrelated)) {
            check(ActivityRegions.collect(List.of(unsupported), context, 1010).getFirst().context().isEmpty(),
                "different sections, unloaded observations, and distant receipt times do not match");
        }
        check(ActivityRegions.collect(List.of(storage), context, 11_007).equals(List.of(ordinary)),
            "expired context no longer contributes to the score");
        context.clear();
        check(ActivityRegions.collect(List.of(storage), context, 1010).equals(List.of(ordinary)),
            "clearing reports removes context");
    }

    private static ActivityJournal.Observation observation(ActivityJournal.Kind kind, int x, int y, int z, long time, boolean unloaded) {
        return new ActivityJournal.Observation(kind, new BlockPos(x, y, z), time, unloaded);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
