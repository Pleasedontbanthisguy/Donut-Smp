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
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;

import java.util.List;

/** Requires the disposable localhost Paper burst fixture. */
public final class PlayerFinderBurstProbe {
    private volatile boolean burstFinished, updated;
    private int phase, ticks;
    private BreakReportTrails trails;
    private List<BreakReportTrails.Trail> oldSnapshot;
    private PlayerFinder finder;

    public static void install() {
        var probe = new PlayerFinderBurstProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(PacketEvent.Receive.class, event -> {
            if (event.packet instanceof ClientboundSystemChatPacket packet) {
                if (packet.content().getString().equals("fixture:burst-finished")) probe.burstFinished = true;
                if (packet.content().getString().equals("fixture:burst-updated")) probe.updated = true;
            }
        }));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, _ -> probe.tick()));
    }

    private void tick() {
        if (phase == 4) return;
        try {
            if (++ticks > 1800) throw new AssertionError("burst test timed out");
            var mc = MeteorClient.mc;
            if (phase == 0) {
                if (mc.gui.screen() == null || mc.gui.overlay() != null) return;
                List.copyOf(Modules.get().getActive()).forEach(Module::disable);
                finder = Modules.get().get(PlayerFinder.class);
                finder.enable();
                var field = PlayerFinder.class.getDeclaredField("breakTrails");
                field.setAccessible(true);
                trails = (BreakReportTrails) field.get(finder);
                var address = "127.0.0.1:25577";
                ConnectScreen.startConnecting(mc.gui.screen(), mc, ServerAddress.parseString(address),
                    new ServerData("Paper burst fixture", address, ServerData.Type.OTHER), false, null);
                phase = 1;
                return;
            }
            if (mc.player == null || mc.level == null) return;
            if (phase == 1 && burstFinished) {
                var current = trails.newestFirst();
                if (current.size() != BreakReportTrails.ACTOR_CAPACITY
                    || current.stream().anyMatch(trail -> trail.points().size() != BreakReportTrails.POINT_CAPACITY)) return;
                for (var trail : current) {
                    if (trail.points().getFirst().block().getX() != 0 || trail.points().getLast().block().getX() != 23) {
                        throw new AssertionError("unexpected packet sequence");
                    }
                }
                oldSnapshot = current;
                phase = 2;
            }
            if (phase == 2 && updated) {
                var current = trails.newestFirst();
                var changed = current.stream().filter(trail -> trail.actorId() == 10_000).findFirst().orElse(null);
                if (changed == null || changed.points().getLast().block().getX() != 30) return;
                if (current == oldSnapshot || changed.points().getFirst().block().getX() != 1
                    || oldSnapshot.getLast().points().getFirst().block().getX() != 0) {
                    throw new AssertionError("snapshot did not refresh safely");
                }
                var setting = finder.settings.get("unknown-report-seconds");
                if (setting == null || !setting.parse("1")) throw new AssertionError("could not set test expiry");
                phase = 3;
            }
            if (phase == 3 && trails.newestFirst().isEmpty()) {
                MeteorClient.LOG.info("FINDER_BURST_PASS: 3072 block reports, 128 bounded trails, update refreshed snapshot, expiry cleared history");
                phase = 4;
                mc.stop();
            }
        } catch (Throwable error) {
            MeteorClient.LOG.error("FINDER_BURST_FAIL: {}", error.toString());
            phase = 4;
            MeteorClient.mc.stop();
        }
    }
}
