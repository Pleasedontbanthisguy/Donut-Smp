/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.commands.Commands;
import meteordevelopment.meteorclient.events.entity.EntityDestroyEvent;
import meteordevelopment.meteorclient.events.entity.player.PickItemsEvent;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.SendMessageEvent;
import meteordevelopment.meteorclient.events.packets.ContainerSlotUpdateEvent;
import meteordevelopment.meteorclient.events.packets.InventoryEvent;
import meteordevelopment.meteorclient.events.packets.PlaySoundPacketEvent;
import meteordevelopment.meteorclient.events.world.ChunkDataEvent;
import meteordevelopment.meteorclient.events.world.ChunkUnloadingEvent;
import meteordevelopment.meteorclient.mixininterface.IPlayPing;
import meteordevelopment.meteorclient.pathing.BaritoneUtils;
import meteordevelopment.meteorclient.systems.config.Config;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.combat.Backtrack;
import meteordevelopment.meteorclient.systems.modules.combat.HitSounds;
import meteordevelopment.meteorclient.systems.modules.movement.Velocity;
import meteordevelopment.meteorclient.systems.modules.player.NoRotate;
import meteordevelopment.meteorclient.systems.modules.render.Freecam;
import meteordevelopment.meteorclient.systems.modules.render.NoRender;
import meteordevelopment.meteorclient.utils.network.PlayPingProbe;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
import net.minecraft.network.protocol.ping.ServerboundPingRequestPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import meteordevelopment.meteorclient.events.packets.*;
import meteordevelopment.meteorclient.systems.modules.misc.PlayerWatch;
import meteordevelopment.meteorclient.systems.modules.misc.PlayerFinder;
import meteordevelopment.meteorclient.systems.modules.render.ServerSignals;
import meteordevelopment.meteorclient.systems.modules.render.StorageESP;
import meteordevelopment.meteorclient.systems.modules.render.ESP;
import meteordevelopment.meteorclient.systems.modules.player.AutoRtp;
import meteordevelopment.meteorclient.systems.modules.world.AutoTunneler;
import meteordevelopment.meteorclient.systems.modules.world.StorageActivity;
import meteordevelopment.meteorclient.systems.modules.world.ChunkInsights;
import meteordevelopment.meteorclient.systems.modules.world.PlayerActivityScanner;
import meteordevelopment.meteorclient.systems.modules.world.SpawnerFinder;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import java.util.List;
import java.util.Set;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin extends ClientCommonPacketListenerImpl implements IPlayPing {
    @Unique private final PlayPingProbe meteor$playPing = new PlayPingProbe();

    @Shadow
    private ClientLevel level;

    protected ClientPacketListenerMixin(Minecraft client, Connection connection, CommonListenerCookie connectionState) {
        super(client, connection, connectionState);
    }

    @Override
    public PlayPingProbe.@Nullable Sample meteor$samplePlayPing() {
        long token = meteor$playPing.poll(System.nanoTime());
        if (token != PlayPingProbe.NO_REQUEST) send(new ServerboundPingRequestPacket(token));
        return meteor$playPing.latest(System.nanoTime());
    }

    @Inject(method = "handlePongResponse", at = @At("HEAD"), cancellable = true)
    private void meteor$receivePlayPing(ClientboundPongResponsePacket packet, CallbackInfo ci) {
        if (meteor$playPing.receive(packet.time(), System.nanoTime())) ci.cancel();
    }

    @Inject(method = "sendUnattendedCommand", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;send(Lnet/minecraft/network/protocol/Packet;)V"), cancellable = true)
    private void meteor$confirmDirectCommand(String command, Screen previous, CallbackInfo ci) {
        ci.cancel();
        var listener = (ClientPacketListener) (Object) this;
        minecraft.gui.setScreen(new ConfirmScreen(accepted -> {
            if (minecraft.getConnection() != listener) return;
            minecraft.gui.setScreen(previous);
            // Vanilla already checked this command is valid and needs no signature or extra permissions.
            if (accepted) listener.send(new ServerboundChatCommandPacket(command));
        }, Component.literal("Run server command?"), Component.literal("/" + command)));
    }

    @Inject(method = "handleSoundEvent", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$observeSound(ClientboundSoundPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level) return;
        Modules modules = Modules.get();
        if (!modules.isActive(ServerSignals.class) && !modules.isActive(StorageActivity.class)
            && !modules.get(PlayerActivityScanner.class).wantsStorageSounds()) return;
        MeteorClient.EVENT_BUS.post(new ServerSignalEvent(ServerSignalEvent.Type.Sound, packet.getX(), packet.getY(), packet.getZ(), packet.getSound().value()));
    }

    @Inject(method = "handleSoundEntityEvent", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$observeSoundEntity(ClientboundSoundEntityPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level || !Modules.get().isActive(ServerSignals.class)) return;
        Entity entity = level.getEntity(packet.getId());
        if (entity != null) MeteorClient.EVENT_BUS.post(new ServerSignalEvent(ServerSignalEvent.Type.EntitySound, entity.getX(), entity.getY(), entity.getZ(), packet.getSound().value()));
    }

    @Inject(method = "handleParticleEvent", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$observeLevelParticles(ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level) return;
        Modules modules = Modules.get();
        PlayerActivityScanner activity = modules.get(PlayerActivityScanner.class);
        if (modules.isActive(ServerSignals.class) || activity != null && activity.wantsPacketContext()) {
            MeteorClient.EVENT_BUS.post(new ServerParticleEvent(packet));
        }
    }

    @Inject(method = "handleLevelEvent", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$observeLevelEvent(ClientboundLevelEventPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level) return;
        SpawnerFinder spawners = Modules.get().get(SpawnerFinder.class);
        if (!Modules.get().isActive(ServerSignals.class) && (spawners == null || !spawners.wantsWorldEvent(packet))) return;
        MeteorClient.EVENT_BUS.post(new ServerWorldEvent(packet));
    }

    @Inject(method = "handleBlockEvent", at = @At("TAIL"))
    private void meteor$observeBlockEvent(ClientboundBlockEventPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level) return;
        StorageESP storage = Modules.get().get(StorageESP.class);
        PlayerActivityScanner activity = Modules.get().get(PlayerActivityScanner.class);
        SpawnerFinder spawners = Modules.get().get(SpawnerFinder.class);
        if (!Modules.get().isActive(ServerSignals.class) && (storage == null || !storage.wantsPacketReports())
            && (activity == null || !activity.wantsStorageActions()) && (spawners == null || !spawners.wantsBlockEvent(packet))) return;
        MeteorClient.EVENT_BUS.post(new ServerBlockActionEvent(packet));
    }

    @Inject(method = "handleBlockEntityData", at = @At("TAIL"))
    private void meteor$observeStorageData(ClientboundBlockEntityDataPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level) return;
        StorageESP storage = Modules.get().get(StorageESP.class);
        if (storage != null && storage.wantsPacketReports()) MeteorClient.EVENT_BUS.post(new ServerStorageDataEvent(packet));
        SpawnerFinder spawners = Modules.get().get(SpawnerFinder.class);
        if (spawners != null && spawners.wantsSpawnerData(packet)) MeteorClient.EVENT_BUS.post(new ServerSpawnerDataEvent(packet));
    }

    @Inject(method = "handleDamageEvent", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$observeDamageEvent(ClientboundDamageEventPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level) return;
        Modules modules = Modules.get();
        if (!modules.isActive(ServerSignals.class) && !modules.isActive(HitSounds.class)) return;
        MeteorClient.EVENT_BUS.post(new ServerEntityDamageEvent(packet));
    }

    @Inject(method = "handleSwingAnimation", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$observeAnimate(ClientboundSwingAnimationPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level || !Modules.get().isActive(ServerSignals.class)) return;
        MeteorClient.EVENT_BUS.post(new ServerEntityAnimationEvent(packet));
    }

    @Inject(method = "handleLightUpdatePacket", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$observeLightUpdate(ClientboundLightUpdatePacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level) return;
        Modules modules = Modules.get();
        ServerSignals signals = modules.get(ServerSignals.class);
        PlayerActivityScanner activity = modules.get(PlayerActivityScanner.class);
        if (signals != null && signals.wantsUnloadedLightReports()
            || activity != null && activity.wantsPacketContext() && level.getChunkSource().hasChunk(packet.x(), packet.z())) {
            MeteorClient.EVENT_BUS.post(new ServerLightUpdateEvent(packet));
        }
    }

    @Inject(method = "handleBlockUpdate", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$observeBlockUpdate(ClientboundBlockUpdatePacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level) return;
        var modules = Modules.get();
        if (!modules.isActive(ServerSignals.class) && !modules.get(AutoTunneler.class).watchesServerBlocks()
            && !modules.get(StorageESP.class).watchesStorageBlockUpdates()
            && !modules.get(SpawnerFinder.class).watchesSpawnerBlockUpdates()
            && !modules.get(PlayerActivityScanner.class).wantsBlockUpdates()) return;
        MeteorClient.EVENT_BUS.post(new ServerBlockChangesEvent(packet));
    }

    @Inject(method = "handleChunkBlocksUpdate", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$observeSectionBlocksUpdate(ClientboundSectionBlocksUpdatePacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level) return;
        var modules = Modules.get();
        if (!modules.isActive(ServerSignals.class) && !modules.get(AutoTunneler.class).watchesServerBlocks()
            && !modules.get(StorageESP.class).watchesStorageBlockUpdates()
            && !modules.get(SpawnerFinder.class).watchesSpawnerBlockUpdates()
            && !modules.get(PlayerActivityScanner.class).wantsBlockUpdates()) return;
        MeteorClient.EVENT_BUS.post(new ServerBlockChangesEvent(packet));
    }

    @Inject(method = "handleBlockDestruction", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$observeBreakProgress(ClientboundBlockDestructionPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level) return;
        ServerSignals signals = Modules.get().get(ServerSignals.class);
        PlayerActivityScanner activity = Modules.get().get(PlayerActivityScanner.class);
        PlayerFinder finder = Modules.get().get(PlayerFinder.class);
        if ((signals != null && signals.wantsBreakReports()) || (activity != null && activity.wantsBreakReports())
            || (finder != null && finder.wantsUnknownBreakReports())) {
            MeteorClient.EVENT_BUS.post(new ServerBreakProgressEvent(packet));
        }
    }

    // Handle packets on the client thread so replay cannot race the network thread or
    // reorder a newer relative delta ahead of a deferred one.
    @Inject(method = "handleMoveEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER), cancellable = true)
    private void meteor$backtrackMove(ClientboundMoveEntityPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level) return;
        Backtrack backtrack = Modules.get().get(Backtrack.class);
        if (backtrack != null && backtrack.isActive() && backtrack.defer(packet.getEntity(level), packet, level, (ClientPacketListener) (Object) this)) ci.cancel();
    }

    @Inject(method = "handleEntityPositionSync", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER), cancellable = true)
    private void meteor$backtrackPositionSync(ClientboundEntityPositionSyncPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level) return;
        ESP esp = Modules.get().get(ESP.class);
        if (esp != null && esp.wantsPlayerPacketUpdates()) esp.observePlayerPacketSync(packet);
        PlayerFinder finder = Modules.get().get(PlayerFinder.class);
        if (finder != null && finder.wantsUntrackedPositions() && level.getEntity(packet.id()) == null) {
            MeteorClient.EVENT_BUS.post(new ServerUntrackedEntityEvent(packet));
        }
        Backtrack backtrack = Modules.get().get(Backtrack.class);
        if (backtrack != null && backtrack.isActive() && backtrack.defer(level.getEntity(packet.id()), packet, level, (ClientPacketListener) (Object) this)) ci.cancel();
    }

    @Inject(method = "handleRotateMob", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER), cancellable = true)
    private void meteor$backtrackHeadRotation(ClientboundRotateHeadPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level) return;
        Backtrack backtrack = Modules.get().get(Backtrack.class);
        if (backtrack != null && backtrack.isActive() && backtrack.defer(packet.getEntity(level), packet, level, (ClientPacketListener) (Object) this)) ci.cancel();
    }

    @Inject(method = "handleTeleportEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$backtrackTeleportBoundary(ClientboundTeleportEntityPacket packet, CallbackInfo ci) {
        ESP esp = Modules.get().get(ESP.class);
        if (level != null && level == minecraft.level && esp != null && esp.wantsPlayerPacketUpdates()) esp.observePlayerPacketTeleport(packet);
        PlayerFinder finder = Modules.get().get(PlayerFinder.class);
        if (level != null && level == minecraft.level && finder != null && finder.wantsUntrackedPositions()
            && level.getEntity(packet.id()) == null) {
            MeteorClient.EVENT_BUS.post(new ServerUntrackedEntityEvent(packet));
        }
        Backtrack backtrack = Modules.get().get(Backtrack.class);
        if (backtrack != null && backtrack.isActive()) backtrack.boundary(packet.id(), level, (ClientPacketListener) (Object) this);
    }

    @Inject(method = "handleRemoveEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$backtrackRemoveBoundary(ClientboundRemoveEntitiesPacket packet, CallbackInfo ci) {
        ESP esp = Modules.get().get(ESP.class);
        if (level != null && level == minecraft.level && esp != null && esp.wantsPlayerPacketUpdates()) esp.observePlayerPacketRemove(packet);
        PlayerFinder finder = Modules.get().get(PlayerFinder.class);
        if (level != null && level == minecraft.level && finder != null && finder.wantsUntrackedLifecycle()) {
            MeteorClient.EVENT_BUS.post(new ServerUntrackedEntityEvent(packet));
        }
        Backtrack backtrack = Modules.get().get(Backtrack.class);
        if (backtrack != null && backtrack.isActive()) for (int id : packet.entityIds()) backtrack.boundary(id, level, (ClientPacketListener) (Object) this);
    }

    @Inject(method = "handleAddEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$backtrackAddBoundary(ClientboundAddEntityPacket packet, CallbackInfo ci) {
        ESP esp = Modules.get().get(ESP.class);
        if (level != null && level == minecraft.level && esp != null && esp.wantsPlayerPacketUpdates()) esp.forgetPlayerPacketId(packet.getId());
        if (level != null && level == minecraft.level && esp != null && esp.wantsDropSpawnReports()) {
            MeteorClient.EVENT_BUS.post(new ServerEntitySpawnEvent(packet));
        }
        PlayerFinder finder = Modules.get().get(PlayerFinder.class);
        if (level != null && level == minecraft.level && finder != null && finder.wantsUntrackedLifecycle()) {
            MeteorClient.EVENT_BUS.post(new ServerUntrackedEntityEvent(packet));
        }
        Backtrack backtrack = Modules.get().get(Backtrack.class);
        if (backtrack != null && backtrack.isActive()) backtrack.boundary(packet.getId(), level, (ClientPacketListener) (Object) this);
    }

    @Inject(method = "handleAddEntity", at = @At("TAIL"))
    private void meteor$observeAddEntity(ClientboundAddEntityPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level) return;
        ESP esp = Modules.get().get(ESP.class);
        if (esp != null && esp.wantsPlayerPacketReports()) esp.observePlayerPacketSpawn(packet);
        if (!Modules.get().isActive(ServerSignals.class)) return;
        if (level.getEntity(packet.getId()) instanceof Projectile) MeteorClient.EVENT_BUS.post(new ServerEntityActivityEvent(packet));
    }

    @Inject(method = "handleWaypoint", at = @At("TAIL"))
    private void meteor$observeTrackedWaypoint(ClientboundTrackedWaypointPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level || !Modules.get().isActive(ServerSignals.class)) return;
        MeteorClient.EVENT_BUS.post(ServerLocatorChangedEvent.INSTANCE);
    }

    @Inject(method = "handleSetEquipment", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$observeSetEquipment(ClientboundSetEquipmentPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level || !Modules.get().isActive(ServerSignals.class)) return;
        MeteorClient.EVENT_BUS.post(new ServerEntityActivityEvent(packet));
    }

    @Inject(method = "handleEntityEvent", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$observeEntityEvent(ClientboundEntityEventPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level || !Modules.get().isActive(ServerSignals.class)) return;
        MeteorClient.EVENT_BUS.post(new ServerEntityActivityEvent(packet));
    }

    @Inject(method = "handleSetEntityPassengersPacket", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$observeSetPassengers(ClientboundSetPassengersPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level || !Modules.get().isActive(ServerSignals.class)) return;
        MeteorClient.EVENT_BUS.post(new ServerEntityActivityEvent(packet));
    }

    @Inject(method = "handleEntityLinkPacket", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$observeSetEntityLink(ClientboundSetEntityLinkPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level || !Modules.get().isActive(ServerSignals.class)) return;
        MeteorClient.EVENT_BUS.post(new ServerEntityActivityEvent(packet));
    }

    @Inject(method = "handleExplosion", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$observeExplode(ClientboundExplodePacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level || !Modules.get().isActive(ServerSignals.class)) return;
        Vec3 center = packet.center();
        MeteorClient.EVENT_BUS.post(new ServerSignalEvent(ServerSignalEvent.Type.Explosion, center.x, center.y, center.z, null));
    }

    @WrapOperation(method = "handleSetEntityData", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/syncher/SynchedEntityData;assignValues(Ljava/util/List;)V"))
    private void meteor$observeTrackedState(SynchedEntityData data, List<SynchedEntityData.DataValue<?>> values, Operation<Void> original, @Local Entity entity) {
        if (entity instanceof net.minecraft.world.entity.item.ItemEntity item && level != null && level == minecraft.level) {
            original.call(data, values);
            ESP esp = Modules.get().get(ESP.class);
            AutoRtp rtp = Modules.get().get(AutoRtp.class);
            if ((esp != null && esp.wantsDroppedItemUpdates()) || (rtp != null && rtp.wantsItemUpdates())) {
                MeteorClient.EVENT_BUS.post(new ServerDroppedItemDataEvent(item));
            }
            return;
        }
        if (!(entity instanceof LivingEntity living) || entity == minecraft.player || level != minecraft.level
            || (!Modules.get().get(ServerSignals.class).tracksEntityStateChanges()
                && (!(entity instanceof Player) || !Modules.get().get(PlayerWatch.class).tracksPlayerVisibility()))) {
            original.call(data, values);
            return;
        }

        int received = 0;
        for (var value : values) {
            if (value.id() == EntityAccessor.meteor$getTrackedFlags().id()) received |= ServerEntityStateEvent.MOVEMENT_AND_VISIBILITY;
            if (value.id() == LivingEntityAccessor.meteor$getLivingFlags().id()) received |= ServerEntityStateEvent.ITEM_USE;
        }
        int before = received == 0 ? 0 : ServerEntityStateEvent.snapshot(living);
        original.call(data, values);
        if (received != 0) MeteorClient.EVENT_BUS.post(new ServerEntityStateEvent(living, received, before, ServerEntityStateEvent.snapshot(living)));
    }

    @WrapOperation(method = "handleMovePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientPacketListener;setValuesFromPositionPacket(Lnet/minecraft/world/entity/PositionMoveRotation;Ljava/util/Set;Lnet/minecraft/world/entity/Entity;Z)Z"))
    private boolean meteor$observePosition(PositionMoveRotation change, Set<Relative> flags, Entity entity, boolean interpolate, Operation<Boolean> original) {
        Vec3 before = entity.position();
        boolean result = original.call(change, flags, entity, interpolate);
        if (entity == minecraft.player && level != null && level == minecraft.level) {
            Vec3 delta = entity.position().subtract(before);
            MeteorClient.EVENT_BUS.post(new ServerPositionChangeEvent(delta.x, delta.y, delta.z));
        }
        return result;
    }

    @Inject(method = "handleAddEntity", at = @At("HEAD"), cancellable = true)
    private void onHandleAddEntity(ClientboundAddEntityPacket packet, CallbackInfo ci) {
        if (packet != null) {
            if (Modules.get().get(NoRender.class).noEntity(packet.getType()) && Modules.get().get(NoRender.class).getDropSpawnPacket()) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "handleLogin", at = @At("HEAD"))
    private void onHandleLoginHead(ClientboundLoginPacket packet, CallbackInfo ci, @Share("worldNotNull") LocalBooleanRef worldNotNull) {
        worldNotNull.set(level != null);
    }

    @Inject(method = "handleLogin", at = @At("TAIL"))
    private void onHandleLoginTail(ClientboundLoginPacket packet, CallbackInfo ci, @Share("worldNotNull") LocalBooleanRef worldNotNull) {
        if (worldNotNull.get()) {
            MeteorClient.EVENT_BUS.post(GameLeftEvent.get());
        }

        MeteorClient.EVENT_BUS.post(GameJoinedEvent.get());
    }

    // the server sends a GameJoin packet after the reconfiguration phase
    @Inject(method = "handleConfigurationStart", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void onHandleConfigurationStart(ClientboundStartConfigurationPacket packet, CallbackInfo ci) {
        MeteorClient.EVENT_BUS.post(GameLeftEvent.get());
    }

    @Inject(method = "handleSoundEvent", at = @At("HEAD"))
    private void onHandleSoundEvent(ClientboundSoundPacket packet, CallbackInfo ci) {
        MeteorClient.EVENT_BUS.post(PlaySoundPacketEvent.get(packet));
    }

    @Inject(method = "handleForgetLevelChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void meteor$observeChunkUnloading(ClientboundForgetLevelChunkPacket packet, CallbackInfo ci) {
        if (level == null || level != minecraft.level) return;
        StorageESP storage = Modules.get().get(StorageESP.class);
        ChunkInsights insights = Modules.get().get(ChunkInsights.class);
        Freecam freecam = Modules.get().get(Freecam.class);
        SpawnerFinder spawners = Modules.get().get(SpawnerFinder.class);
        if ((storage == null || !storage.wantsChunkUnloadEvents()) && (insights == null || !insights.isActive())
            && (freecam == null || !freecam.wantsTunnelOverlay()) && (spawners == null || !spawners.isActive())) return;
        var pos = packet.pos();
        LevelChunk chunk = level.getChunkSource().getChunk(pos.x(), pos.z(), ChunkStatus.FULL, false);
        if (chunk != null) MeteorClient.EVENT_BUS.post(new ChunkUnloadingEvent(chunk));
    }

    @Inject(method = "handleLevelChunkWithLight", at = @At("TAIL"))
    private void onHandleLevelChunkWithLight(ClientboundLevelChunkWithLightPacket packet, CallbackInfo ci) {
        LevelChunk chunk = minecraft.level.getChunk(packet.x(), packet.z());
        MeteorClient.EVENT_BUS.post(new ChunkDataEvent(chunk));
        StorageESP storage = Modules.get().get(StorageESP.class);
        if (storage != null && storage.wantsPacketReports()) storage.observeChunkStorage(packet, chunk);
        SpawnerFinder spawners = Modules.get().get(SpawnerFinder.class);
        if (spawners != null && spawners.wantsChunkSpawnerReports()) spawners.observeChunkSpawners(packet, chunk);
    }

    @Inject(method = "handleContainerSetSlot", at = @At("TAIL"))
    private void onHandleContainerSetSlot(ClientboundContainerSetSlotPacket packet, CallbackInfo ci) {
        MeteorClient.EVENT_BUS.post(ContainerSlotUpdateEvent.get(packet));
    }

    @Inject(method = "handleContainerContent", at = @At("TAIL"))
    private void onHandleContainerContent(ClientboundContainerSetContentPacket packet, CallbackInfo ci) {
        MeteorClient.EVENT_BUS.post(InventoryEvent.get(packet));
    }

    @Inject(method = "handleRemoveEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundRemoveEntitiesPacket;entityIds()Lit/unimi/dsi/fastutil/ints/IntList;"))
    private void onHandleRemoveEntities(ClientboundRemoveEntitiesPacket packet, CallbackInfo ci) {
        for (int id : packet.entityIds()) {
            MeteorClient.EVENT_BUS.post(EntityDestroyEvent.get(minecraft.level.getEntity(id)));
        }
    }

    @ModifyExpressionValue(method = "handleAddEntityMotion", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundAddEntityMotionPacket;impulse()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 meteor$scaleExplosionImpulse(Vec3 impulse, ClientboundAddEntityMotionPacket packet) {
        Entity entity = level.getEntity(packet.id());
        if (minecraft.player == null || entity == null || entity.getControllingPassengerOrSelf() != minecraft.player) return impulse;
        Velocity velocity = Modules.get().get(Velocity.class);
        if (!velocity.isActive() || !velocity.explosions.get()) return impulse;
        return impulse.multiply(velocity.getHorizontal(velocity.explosionsHorizontal), velocity.getVertical(velocity.explosionsVertical), velocity.getHorizontal(velocity.explosionsHorizontal));
    }

    @Inject(method = "handleTakeItemEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getEntity(I)Lnet/minecraft/world/entity/Entity;", ordinal = 0))
    private void onHandleTakeItemEntity(ClientboundTakeItemEntityPacket packet, CallbackInfo ci) {
        if (level == minecraft.level && Modules.get().isActive(ServerSignals.class)) MeteorClient.EVENT_BUS.post(new ServerEntityActivityEvent(packet));
        Entity itemEntity = minecraft.level.getEntity(packet.itemId());
        Entity entity = minecraft.level.getEntity(packet.playerId());

        ESP esp = Modules.get().get(ESP.class);
        if (itemEntity instanceof ItemEntity item && level == minecraft.level && esp != null && esp.wantsDropPickupReports()) {
            MeteorClient.EVENT_BUS.post(new ServerDroppedItemPickupEvent(item, packet.amount()));
        }
        if (itemEntity instanceof ItemEntity item && entity == minecraft.player) {
            MeteorClient.EVENT_BUS.post(PickItemsEvent.get(item.getItem(), packet.amount()));
        }
    }

    @Inject(method = "handleMovePlayer", at = @At("HEAD"))
    private void onHandleMovePlayerHead(ClientboundPlayerPositionPacket packet, CallbackInfo ci, @Share("noRotateYaw") LocalFloatRef yawRef, @Share("noRotatePitch") LocalFloatRef pitchRef) {
        NoRotate noRotate = Modules.get().get(NoRotate.class);
        if (!noRotate.isActive() || minecraft.player == null) return;

        yawRef.set(minecraft.player.getYRot());
        pitchRef.set(minecraft.player.getXRot());
    }

    @Inject(method = "handleMovePlayer", at = @At("RETURN"))
    private void onHandleMovePlayerReturn(ClientboundPlayerPositionPacket packet, CallbackInfo ci, @Share("noRotateYaw") LocalFloatRef yawRef, @Share("noRotatePitch") LocalFloatRef pitchRef) {
        NoRotate noRotate = Modules.get().get(NoRotate.class);
        if (!noRotate.isActive() || minecraft.player == null) return;

        float savedYaw = yawRef.get();
        float savedPitch = pitchRef.get();

        //not noticeable by player but forces a server update
        minecraft.player.setYRot(savedYaw + 0.000001f);
        minecraft.player.setXRot(savedPitch + 0.000001f);
        minecraft.player.yHeadRot = savedYaw;
        minecraft.player.yBodyRot = savedYaw;
    }

    @Inject(method = "sendChat", at = @At("HEAD"), cancellable = true)
    private void onSendChatMessage(String message, CallbackInfo ci, @Local(argsOnly = true, name = "content") LocalRef<String> messageRef) {
        if (!message.startsWith(Config.get().prefix.get()) && !(BaritoneUtils.IS_AVAILABLE && message.startsWith(BaritoneUtils.getPrefix()))) {
            SendMessageEvent event = MeteorClient.EVENT_BUS.post(SendMessageEvent.get(message));

            if (!event.isCancelled()) {
                messageRef.set(event.message);
            } else {
                ci.cancel();
            }

            return;
        }

        if (message.startsWith(Config.get().prefix.get())) {
            try {
                Commands.dispatch(message.substring(Config.get().prefix.get().length()));
            } catch (CommandSyntaxException e) {
                ChatUtils.error(e.getMessage());
            }

            minecraft.gui.hud.getChat().addRecentChat(message);
            ci.cancel();
        }
    }
}
