/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.server.permissions.Permissions;

import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;

/** Exercises actual global events sent by a disposable loopback server. */
public final class GlobalEventLiveProbe {
    private int phase;
    private int ticks;
    private int shownTicks;
    private ServerSignals module;
    private GlobalEventReports reports;

    public static void install() {
        var probe = new GlobalEventLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
    }

    private void tick() {
        if (phase == 4) return;
        if (++ticks > 1800) throw new AssertionError("Global event fixture timed out at phase " + phase);
        var mc = MeteorClient.mc;
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;
        var address = mc.getConnection().getConnection().getRemoteAddress();
        check(address instanceof InetSocketAddress inet && inet.getAddress().isLoopbackAddress(), "requires loopback");
        if (phase == 0) {
            if (!mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER) || !mc.player.onGround() || mc.gui.screen() != null) return;
            module = Modules.get().get(ServerSignals.class);
            module.disable();
            check(module.settings.get("world-events").parse("true"), "enable world events");
            check(module.settings.get("global-event-bearings").parse("true"), "enable global reports");
            try {
                var field = ServerSignals.class.getDeclaredField("globalReports");
                field.setAccessible(true);
                reports = (GlobalEventReports) field.get(module);
            } catch (ReflectiveOperationException error) {
                throw new AssertionError(error);
            }
            module.enable();
            phase = 1;
            MeteorClient.LOG.info("GLOBAL_EVENT_READY");
        } else if (phase == 1 && !reports.isEmpty()) {
            var report = reports.newestFirst().iterator().next();
            check(report.name().equals("Wither spawn") && report.hasDirection() && report.dx() > 0.95,
                "same-dimension event should give an approximate eastern direction");
            try {
                var field = ServerSignals.class.getDeclaredField("worldEventBuffer");
                field.setAccessible(true);
                var worldEvents = (ServerSignalBuffer) field.get(module);
                check(worldEvents.signals().stream().noneMatch(signal -> signal.label().contains("1023")),
                    "global audio positions must not create a world marker");
            } catch (ReflectiveOperationException error) {
                throw new AssertionError(error);
            }
            phase = 2;
            MeteorClient.LOG.info("GLOBAL_EVENT_SAME_DIM_PASS");
        } else if (phase == 2 && reports.size() >= 2) {
            var report = reports.newestFirst().iterator().next();
            check(report.name().equals("Wither spawn") && !report.hasDirection(),
                "cross-dimension event must not invent a direction from listener position");
            phase = 3;
            MeteorClient.LOG.info("GLOBAL_EVENT_CROSS_DIM_PASS");
        } else if (phase == 3 && ++shownTicks > 30) {
            if (shownTicks == 31) MeteorClient.LOG.info("GLOBAL_EVENT_VISUAL_READY");
            if (!Files.exists(Path.of("/tmp/global-event-live/continue"))) return;
            module.disable();
            check(reports.isEmpty(), "disabling must clear the reports");
            phase = 4;
            MeteorClient.LOG.info("GLOBAL_EVENT_LIVE_PASS");
            mc.stop();
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
