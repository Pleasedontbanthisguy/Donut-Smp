/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;

public final class ActivityBreakMatchesTest {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();

        var position = new BlockPos(-1, 64, 16);
        var progress = new ClientboundBlockDestructionPacket(42, position, 4);
        var removal = new ClientboundBlockUpdatePacket(position, Blocks.AIR.defaultBlockState());
        var journal = new ActivityJournal();
        var breakKind = ActivityClassifier.breakReport(progress.getProgress(), false);
        var removalKind = ActivityClassifier.blockUpdate(Blocks.STONE.defaultBlockState(), removal.getBlockState(), true);
        check(breakKind != null && removalKind != null, "synthetic packets classify into retained signals");
        journal.record(new ActivityJournal.Observation(breakKind, progress.getPos(), 1_000, false), 16);
        journal.record(new ActivityJournal.Observation(removalKind, removal.getPos(), 2_500, false), 16);
        var matches = ActivityBreakMatches.collect(journal.snapshot());
        check(matches.size() == 1 && matches.getFirst().block().equals(position) && matches.getFirst().delay() == 1_500,
            "received break and removal packets produce a result at the reported block");
        journal.expire(3_000, 2_000);
        check(ActivityBreakMatches.collect(journal.snapshot()).isEmpty(), "a match disappears when its break report expires");

        var samples = new ArrayList<ActivityJournal.Observation>();
        samples.add(obs(ActivityJournal.Kind.BREAK_REPORT, position, 100));
        samples.add(obs(ActivityJournal.Kind.REMOVED, position.offset(1, 0, 0), 200));
        check(ActivityBreakMatches.collect(samples).isEmpty(), "different blocks are not matched");
        samples.add(obs(ActivityJournal.Kind.REMOVED, position, 99));
        check(ActivityBreakMatches.collect(samples).isEmpty(), "a removal before break progress is not matched");
        samples.add(obs(ActivityJournal.Kind.REMOVED, position, 10_101));
        check(ActivityBreakMatches.collect(samples).isEmpty(), "reports outside the time window do not match");
        samples.removeLast();
        samples.add(obs(ActivityJournal.Kind.REMOVED, position, 10_100));
        check(ActivityBreakMatches.collect(samples).size() == 1, "the time window includes its endpoint");
        check(ActivityBreakMatches.collect(List.of(obs(ActivityJournal.Kind.TRACKED_BREAK, position, 0),
            obs(ActivityJournal.Kind.REMOVED, position, 1))).isEmpty(), "known tracked break reports are kept separate");
        check(ActivityBreakMatches.collect(List.of(obs(ActivityJournal.Kind.BREAK_REPORT, position, Long.MIN_VALUE),
            obs(ActivityJournal.Kind.REMOVED, position, Long.MAX_VALUE))).isEmpty(), "overflow cannot produce a match");
        check(ActivityBreakMatches.collect(List.of()).isEmpty(), "no reports produce no match");
    }

    private static ActivityJournal.Observation obs(ActivityJournal.Kind kind, BlockPos pos, long time) {
        return new ActivityJournal.Observation(kind, pos, time, false);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
