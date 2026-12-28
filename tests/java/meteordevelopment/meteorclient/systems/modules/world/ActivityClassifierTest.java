/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class ActivityClassifierTest {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var air = Blocks.AIR.defaultBlockState();
        var chest = Blocks.CHEST.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var wire = Blocks.REDSTONE_WIRE.defaultBlockState();
        check(ActivityClassifier.blockUpdate(air, chest, false) == ActivityJournal.Kind.ADDED, "loaded storage addition");
        check(ActivityClassifier.blockUpdate(chest, air, false) == ActivityJournal.Kind.REMOVED, "loaded storage removal");
        check(ActivityClassifier.blockUpdate(chest, stone, false) == ActivityJournal.Kind.REPLACED, "loaded storage replacement");
        check(ActivityClassifier.blockUpdate(null, chest, false) == ActivityJournal.Kind.REPORTED_STORAGE,
            "unloaded reports do not claim a previous block");
        check(ActivityClassifier.blockUpdate(null, Blocks.CRAFTING_TABLE.defaultBlockState(), false) == ActivityJournal.Kind.REPORTED_FIXTURE,
            "unloaded fixtures are separate reports");
        check(ActivityClassifier.blockUpdate(null, air, true) == null && ActivityClassifier.blockUpdate(null, stone, true) == null,
            "unknown previous state cannot imply a natural block change");
        check(ActivityClassifier.blockUpdate(stone, air, false) == null, "natural changes are opt-in");
        check(ActivityClassifier.blockUpdate(stone, air, true) == ActivityJournal.Kind.REMOVED, "natural changes can be included");
        check(ActivityClassifier.blockUpdate(wire, wire.setValue(BlockStateProperties.POWER, 15), false) == ActivityJournal.Kind.CIRCUIT,
            "redstone state changes are distinct clues");
        check(ActivityClassifier.blockUpdate(chest, chest, false) == null, "unchanged states are ignored");
        check(ActivityClassifier.blockUpdate(air, Blocks.WATER.defaultBlockState(), true) == null, "fluid changes do not flood results");
        check(ActivityClassifier.blockUpdate(air, chest.setValue(BlockStateProperties.WATERLOGGED, true), false) == ActivityJournal.Kind.ADDED,
            "waterlogged storage remains a relevant block change");
        check(ActivityClassifier.storageAction(Blocks.CHEST, 1, 1) && ActivityClassifier.storageAction(Blocks.ENDER_CHEST, 1, 0),
            "recognized lid actions are included");
        check(!ActivityClassifier.storageAction(Blocks.PISTON, 1, 1) && !ActivityClassifier.storageAction(Blocks.CHEST, 2, 1)
            && !ActivityClassifier.storageAction(Blocks.CHEST, 1, -1), "unrelated or invalid actions are ignored");
        check(ActivityClassifier.breakReport(5, true) == ActivityJournal.Kind.TRACKED_BREAK
            && ActivityClassifier.breakReport(5, false) == ActivityJournal.Kind.BREAK_REPORT, "tracked and unknown actors stay distinct");
        check(ActivityClassifier.breakReport(-1, true) == null && ActivityClassifier.breakReport(10, false) == null, "clear and invalid progress are ignored");
        check(StorageSoundClues.recognizes(SoundEvents.CHEST_OPEN.location()) && !StorageSoundClues.recognizes(null),
            "storage sounds use the existing recognition list");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
