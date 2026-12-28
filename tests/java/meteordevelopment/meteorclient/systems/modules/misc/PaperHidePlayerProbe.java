/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.misc;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;

import java.util.List;

/** Requires the disposable localhost Paper hide-player fixture and two test clients. */
public final class PaperHidePlayerProbe {
    private final boolean actor = Boolean.getBoolean("projectu.paperHideActor");
    private volatile boolean hidden, injecting, removed, mining, done;
    private volatile boolean syncBeforeInjection, teleportBeforeInjection, breakBeforeInjection;
    private volatile int actorId = Integer.MIN_VALUE;
    private int phase, ticks, afterRemove;
    private boolean startedMining;
    private PlayerFinder finder;
    private UntrackedEntityPositions reports;

    public static void install() {
        var probe = new PaperHidePlayerProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(PacketEvent.Receive.class, probe::packet));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, _ -> probe.tick()));
    }

    private void packet(PacketEvent.Receive event) {
        if (event.packet instanceof ClientboundSystemChatPacket chat) {
            switch (chat.content().getString()) {
                case "fixture:hidden" -> hidden = true;
                case "fixture:injecting" -> injecting = true;
                case "fixture:removed" -> removed = true;
                case "fixture:mine" -> mining = true;
                case "fixture:done" -> done = true;
                default -> { }
            }
        } else if (!actor && hidden && !injecting) {
            if (event.packet instanceof ClientboundEntityPositionSyncPacket packet && packet.id() == actorId) syncBeforeInjection = true;
            if (event.packet instanceof ClientboundTeleportEntityPacket packet && packet.id() == actorId) teleportBeforeInjection = true;
            if (event.packet instanceof ClientboundBlockDestructionPacket packet && packet.getId() == actorId) breakBeforeInjection = true;
        }
    }

    private void tick() {
        if (phase == 2) return;
        try {
            if (++ticks > 1800) throw new AssertionError("hide player test timed out");
            var mc = MeteorClient.mc;
            if (phase == 0) {
                if (mc.gui.screen() == null || mc.gui.overlay() != null) return;
                List.copyOf(Modules.get().getActive()).forEach(Module::disable);
                if (!actor) {
                    finder = Modules.get().get(PlayerFinder.class);
                    finder.enable();
                    var field = PlayerFinder.class.getDeclaredField("untrackedPositions");
                    field.setAccessible(true);
                    reports = (UntrackedEntityPositions) field.get(finder);
                }
                var address = "127.0.0.1:25577";
                ConnectScreen.startConnecting(mc.gui.screen(), mc, ServerAddress.parseString(address),
                    new ServerData("Paper hide fixture", address, ServerData.Type.OTHER), false, null);
                phase = 1;
                return;
            }
            if (mc.player == null || mc.level == null) return;
            if (actor) {
                if (mining && !done && mc.gameMode != null) {
                    var block = new BlockPos(4, -56, 6);
                    if (!startedMining) {
                        mc.gameMode.startDestroyBlock(block, Direction.NORTH);
                        startedMining = true;
                    } else mc.gameMode.continueDestroyBlock(block, Direction.NORTH);
                }
                if (done) { phase = 2; mc.stop(); }
                return;
            }
            if (!hidden) {
                for (var player : mc.level.players()) {
                    if (player.getGameProfile().name().equals("FixtureActor")) actorId = player.getId();
                }
                return;
            }
            if (actorId == Integer.MIN_VALUE) throw new AssertionError("actor was never tracked before hiding");
            if (!injecting) return;
            if (!removed) {
                if (mc.level.getEntity(actorId) != null) return;
                var found = reports.newestFirst().stream().filter(r -> r.id() == actorId).findFirst().orElse(null);
                if (found == null) return;
                if (found.source() != UntrackedEntityPositions.Source.TELEPORT || found.pos().y != -56) {
                    throw new AssertionError("wrong injected teleport report");
                }
                phase = 3;
                return;
            }
            if (phase != 3) throw new AssertionError("injected report was not observed before removal");
            if (++afterRemove < 5) return;
            if (reports.newestFirst().stream().anyMatch(r -> r.id() == actorId)) throw new AssertionError("removal left a stale report");
            MeteorClient.LOG.info("HIDE_FIXTURE_PASS: pre-injection sync={} teleport={} break={}; injected teleport reported at Y=-56; removal cleared it",
                syncBeforeInjection, teleportBeforeInjection, breakBeforeInjection);
            phase = 2;
            mc.stop();
        } catch (Throwable error) {
            MeteorClient.LOG.error("HIDE_FIXTURE_FAIL: {}", error.toString());
            phase = 2;
            MeteorClient.mc.stop();
        }
    }
}
