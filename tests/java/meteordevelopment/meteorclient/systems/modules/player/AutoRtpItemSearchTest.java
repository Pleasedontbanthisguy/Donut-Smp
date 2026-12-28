/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.player;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;

import java.util.List;

public final class AutoRtpItemSearchTest {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        check(AutoRtp.matchesItem(false, Items.DIAMOND_SWORD, List.of(Items.DIAMOND_SWORD)), "selected item should match");
        check(AutoRtp.matchesItem(false, Items.DIAMOND_SWORD, List.of(Items.DIAMOND, Items.DIAMOND_SWORD)), "any selected item should match");
        check(!AutoRtp.matchesItem(false, Items.DIAMOND_SWORD, List.of(Items.DIAMOND)), "unselected item matched");
        check(!AutoRtp.matchesItem(false, Items.DIAMOND_SWORD, List.of()), "empty selection matched");
        check(!AutoRtp.matchesItem(true, Items.AIR, List.of(Items.AIR)), "empty stack matched");
        check(!AutoRtp.matchesItem(null, List.of(Items.DIAMOND_SWORD)), "null stack matched");

        BlockPos destination = new BlockPos(-1, 80, -1);
        check(AutoRtpItemSurvey.arrival(destination, new BlockPos(-16, 64, -16), false)
            == AutoRtpItemSurvey.Arrival.WaitingForChunk, "unloaded destination must wait");
        check(AutoRtpItemSurvey.arrival(destination, new BlockPos(-16, 64, -16), true)
            == AutoRtpItemSurvey.Arrival.Ready, "loaded destination chunk should start the survey");
        check(AutoRtpItemSurvey.arrival(destination, new BlockPos(-17, 80, -1), true)
            == AutoRtpItemSurvey.Arrival.WaitingForPlayer, "neighboring negative chunk is not the destination");
        check(AutoRtpItemSurvey.arrival(destination, new BlockPos(-1, 80, 0), true)
            == AutoRtpItemSurvey.Arrival.WaitingForPlayer, "crossing a chunk boundary must wait");
        check(AutoRtpItemSurvey.arrival(null, destination, true)
            == AutoRtpItemSurvey.Arrival.WaitingForPlayer, "missing destination must not be considered ready");

        AutoRtpItemSurvey survey = new AutoRtpItemSurvey();
        survey.reset(45);
        int samples = 0;
        for (int tick = 0; tick < 45; tick++) {
            AutoRtpItemSurvey.Step step = survey.tick();
            check(step.waiting(), "survey ended before its observation window");
            if (step.sample()) samples++;
            if (tick == 0 || tick == 20 || tick == 40 || tick == 44) check(step.sample(), "missing scheduled sample");
        }
        check(samples == 4, "unexpected survey sample count");
        check(!survey.tick().waiting(), "survey did not finish");
        survey.reset(1);
        check(survey.tick().sample(), "reset must sample immediately");
        check(!survey.tick().waiting(), "one-tick survey did not finish");
        survey.reset(45);
        check(survey.tick().sample(), "a new survey samples immediately");
        survey.requestSample();
        check(!survey.tick().sample(), "item update bursts cannot force scans on consecutive ticks");
        check(survey.tick().sample(), "a received item change triggers an early sample");
    }

    private static void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }
}
