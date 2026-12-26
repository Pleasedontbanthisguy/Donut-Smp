/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.FluidTags;

public final class XrayFluidTagsTest {
    @SuppressWarnings("deprecation")
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Tag keys are interned, and Minecraft's holder membership uses reference identity.
        check(Xray.WATER_FLUID_TAG == FluidTags.WATER, "water membership must retain the original tag");
        check(Xray.LAVA_FLUID_TAG == FluidTags.LAVA, "lava membership must retain the original tag");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
