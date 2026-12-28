/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.EventPriority;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.util.List;

/** Counts the outlines submitted by Chunk Insights in a disposable integrated world. */
public final class ChunkSectionSurveyLiveProbe {
    private static final int INDICES_PER_BOX = 24;
    private int phase, ticks, indices = -1;
    private BlockPos floors;
    private ChunkInsights insights;

    public static void install() {
        var fixture = new ChunkSectionSurveyLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, _ -> fixture.tick()));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(Render3DEvent.class, EventPriority.LOWEST,
            event -> fixture.indices = event.renderer.lines.getIndicesCount()));
    }

    private void tick() {
        var mc = MeteorClient.mc;
        if (phase == 7) return;
        if (++ticks > 1800) throw new AssertionError("Section survey timed out in phase " + phase + ", line indices=" + indices);
        if (phase == 0) {
            if (mc.gui.screen() == null || mc.gui.overlay() != null) return;
            var settings = new LevelSettings("Section survey test", GameType.CREATIVE,
                LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
            mc.options.renderDistance().set(5);
            mc.createWorldOpenFlows().createFreshLevel("section-survey-" + System.nanoTime(), settings,
                WorldOptions.testWorldWithRandomSeed(), WorldPresets::createTestWorldDimensions, mc.gui.screen());
            phase++;
            return;
        }
        var server = mc.getSingleplayerServer();
        if (mc.player == null || mc.level == null || server == null || mc.gui.screen() != null) return;
        if (phase == 1) {
            if (!mc.player.onGround()) return;
            if (server.isPublished()) throw new AssertionError("Local private world required");
            List.copyOf(Modules.get().getActive()).forEach(Module::disable);
            var chunk = ChunkPos.containing(mc.player.blockPosition());
            floors = new BlockPos(chunk.getMinBlockX() + 2, mc.level.getMinY() + 6, chunk.getMinBlockZ() + 2);
            server.execute(() -> {
                for (int i = 0; i < 4; i++) server.overworld().setBlockAndUpdate(floors.offset(2 * i, 0, 0), Blocks.CHEST.defaultBlockState());
                server.overworld().setBlockAndUpdate(floors.offset(0, 0, 2), Blocks.SPAWNER.defaultBlockState());
                server.overworld().setBlockAndUpdate(floors.above(16), Blocks.SPAWNER.defaultBlockState());
            });
            insights = Modules.get().get(ChunkInsights.class);
            for (String name : List.of("chunk-borders", "circles", "base-leads", "save-clues-locally", "deepslate-tunnels")) setting(name, "false");
            setting("prioritize-camera-scans", "true");
            setting("blocks-per-tick", "32768");
            setting("view", "Storage");
            insights.enable();
            phase++;
            return;
        }
        if (phase == 2 && indices == 4 * INDICES_PER_BOX) {
            setting("view", "Underground");
            indices = -1;
            phase++;
        } else if (phase == 3 && indices == 2 * INDICES_PER_BOX) {
            setting("view", "Section Survey");
            indices = -1;
            phase++;
        } else if (phase == 4 && indices == 2 * INDICES_PER_BOX) {
            MeteorClient.LOG.info("SECTION_SURVEY_GROUPING_PASS: 4 storage outlines + 2 spawner outlines became 2 section outlines");
            server.execute(() -> server.overworld().setBlockAndUpdate(floors.above(16), Blocks.AIR.defaultBlockState()));
            phase++;
        } else if (phase == 5 && mc.level.getBlockState(floors.above(16)).isAir() && indices == INDICES_PER_BOX) {
            MeteorClient.LOG.info("SECTION_SURVEY_LIVE_PASS: removed spawner's section cleared; mixed section remains");
            insights.disable();
            phase = 7;
            mc.stop();
        }
    }

    private void setting(String name, String value) {
        if (!insights.settings.get(name).parse(value)) throw new AssertionError("Invalid survey setting " + name);
    }
}
