/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.testing.mixin;

import meteordevelopment.meteorclient.systems.modules.world.TunnelChunkWaitLiveProbe;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Test-only simulation of a chunk not yet available to the client. */
@Mixin(ClientChunkCache.class)
public abstract class SimulatedMissingChunkMixin {
    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/LevelChunk;",
        at = @At("HEAD"), cancellable = true)
    private void simulateMissingChunk(int x, int z, ChunkStatus status, boolean required, CallbackInfoReturnable<LevelChunk> callback) {
        if (!required && TunnelChunkWaitLiveProbe.hideChunk(x, z)) callback.setReturnValue(null);
    }
}
