/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Keeps opened coordinates for this connection only, with a separate set for each dimension. */
final class OpenedStorageHistory {
    private WeakReference<Object> session = new WeakReference<>(null);
    private final Map<ResourceKey<Level>, Set<BlockPos>> dimensions = new HashMap<>();

    Set<BlockPos> in(Object connection, ResourceKey<Level> dimension) {
        if (session.get() != connection) {
            clear();
            session = new WeakReference<>(connection);
        }
        return connection == null ? Set.of() : dimensions.computeIfAbsent(dimension, key -> new HashSet<>());
    }

    /** Keep opened status through state changes, but forget a replaced storage block. */
    void onBlockChanged(Object connection, ResourceKey<Level> dimension, BlockPos pos, BlockState oldState, BlockState newState) {
        if (connection == null || session.get() != connection || oldState == null || newState == null) return;
        Set<BlockPos> opened = dimensions.get(dimension);
        if (opened != null && opened.contains(pos)
            && StorageBlockStates.type(oldState) != StorageBlockStates.type(newState)) opened.remove(pos);
    }

    void clear() {
        dimensions.clear();
        session.clear();
    }
}
