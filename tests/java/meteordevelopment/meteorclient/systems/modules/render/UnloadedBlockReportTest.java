/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;

import java.util.List;

public final class UnloadedBlockReportTest {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var chest = Blocks.CHEST.defaultBlockState();
        String label = ServerSignals.unloadedBlockLabel(chest, List.of(), true);
        check(label.equals("Server reported " + Blocks.CHEST.getName().getString() + " (chunk not loaded at receipt)"),
            "unloaded evidence identifies the reported block and missing chunk context");
        check(!label.contains("added") && !label.contains("removed"), "unknown previous state cannot imply a transition");
        check(ServerSignals.unloadedBlockLabel(chest, List.of(Blocks.STONE), true) == null,
            "a nonmatching filter hides unloaded reports");
        check(ServerSignals.unloadedBlockLabel(chest, List.of(Blocks.STONE, Blocks.CHEST), true) != null,
            "a filter matches the reported block");
        check(ServerSignals.unloadedBlockLabel(chest, List.of(), false) == null, "setting can disable unloaded reports");
        String air = ServerSignals.unloadedBlockLabel(Blocks.AIR.defaultBlockState(), List.of(), true);
        check(air != null && !air.contains("removed"), "reported air does not claim a previous block existed");
        testLatestFilteredReports();
    }

    private static void testLatestFilteredReports() {
        var loaded = ServerSignalBuffer.latestPerPosition(4);
        var unloaded = ServerSignalBuffer.latestPerPosition(4);
        var pos = new BlockPos(-17, -5, 32);
        var other = new BlockPos(12, 8, -1);
        loaded.add("Earlier loaded event", -16.5, -4.5, 32.5, 1);
        unloaded.add("Other report", 12.5, 8.5, -0.5, 2);
        ServerSignals.updateUnloadedBlockReport(loaded, unloaded, pos, Blocks.CHEST.defaultBlockState(),
            List.of(Blocks.CHEST), true, 3, 100);
        check(loaded.signals().isEmpty() && unloaded.signals().size() == 2,
            "a matching unloaded report replaces the loaded marker without affecting other positions");
        ServerSignals.updateUnloadedBlockReport(loaded, unloaded, pos, Blocks.AIR.defaultBlockState(),
            List.of(Blocks.CHEST), true, 4, 100);
        check(unloaded.signals().size() == 1 && unloaded.signals().iterator().next().label().equals("Other report"),
            "a nonmatching later report clears the stale marker at its position only");
        ServerSignals.updateUnloadedBlockReport(loaded, unloaded, pos, Blocks.CHEST.defaultBlockState(),
            List.of(), true, 5, 100);
        ServerSignals.updateUnloadedBlockReport(loaded, unloaded, pos, Blocks.AIR.defaultBlockState(),
            List.of(), true, 6, 100);
        var latest = unloaded.signals().stream().filter(signal -> signal.x() == -16.5).findFirst().orElseThrow();
        check(latest.label().equals(ServerSignals.unloadedBlockLabel(Blocks.AIR.defaultBlockState(), List.of(), true))
            && latest.created() == 6, "when air matches, it replaces the earlier report with a fresh timestamp");
        ServerSignals.updateUnloadedBlockReport(loaded, unloaded, pos, Blocks.CHEST.defaultBlockState(),
            List.of(), false, 7, 100);
        check(unloaded.signals().size() == 1, "disabled unloaded reports leave no marker for that position");
        ServerSignals.updateUnloadedBlockReport(loaded, unloaded, other, Blocks.STONE.defaultBlockState(),
            List.of(Blocks.CHEST), true, 8, 100);
        check(unloaded.signals().isEmpty(), "each nonmatching update clears only the position it reports");
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
