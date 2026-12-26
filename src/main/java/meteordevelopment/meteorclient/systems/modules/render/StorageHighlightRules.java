/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

final class StorageHighlightRules {
    private StorageHighlightRules() {}

    static boolean inRange(Vec3 camera, double x, double y, double z, int range) {
        return range == 0 || camera.distanceToSqr(x, y, z) <= (double) range * range;
    }

    static boolean isModdedContainer(BlockEntity entity) {
        if (!(entity instanceof Container) || entity.isRemoved()) return false;
        var id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType());
        return id != null && !id.getNamespace().equals("minecraft");
    }

    static AABB outlineBounds(BlockPos pos, VoxelShape outline, AABB fallback) {
        return outline.isEmpty() ? fallback : outline.bounds().move(pos.getX(), pos.getY(), pos.getZ());
    }
}
