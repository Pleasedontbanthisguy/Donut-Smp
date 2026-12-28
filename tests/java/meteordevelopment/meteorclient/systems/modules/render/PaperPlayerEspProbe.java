/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.EntityTypeListSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.entity.EntityTypes;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Requires two test clients and the disposable localhost Paper player-spawn fixture. */
public final class PaperPlayerEspProbe {
    private final boolean actor = Boolean.getBoolean("projectu.paperHideActor");
    private volatile boolean hidden, injecting, removed, done;
    private int actorId = Integer.MIN_VALUE, phase, ticks, afterRemove;
    private UUID actorUuid;
    private ESP esp;
    private ESPPlayerPacketReports reports;

    public static void install() {
        var probe = new PaperPlayerEspProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(PacketEvent.Receive.class, event -> {
            if (event.packet instanceof ClientboundSystemChatPacket chat) {
                switch (chat.content().getString()) {
                    case "fixture:hidden" -> probe.hidden = true;
                    case "fixture:injecting" -> probe.injecting = true;
                    case "fixture:removed" -> probe.removed = true;
                    case "fixture:done" -> probe.done = true;
                    default -> { }
                }
            }
        }));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, _ -> probe.tick()));
    }

    private void tick() {
        if (phase == 99) return;
        try {
            if (++ticks > 1800) throw new AssertionError("Paper player ESP test timed out");
            var mc = MeteorClient.mc;
            if (phase == 0) {
                if (mc.gui.screen() == null || mc.gui.overlay() != null) return;
                List.copyOf(Modules.get().getActive()).forEach(Module::disable);
                if (!actor) {
                    esp = Modules.get().get(ESP.class);
                    ((EntityTypeListSetting) esp.settings.get("entities")).set(Set.of(EntityTypes.PLAYER));
                    check(esp.settings.get("player-packet-reports").parse("true"), "could not enable packet reports");
                    esp.enable();
                    var field = ESP.class.getDeclaredField("playerPacketReports");
                    field.setAccessible(true);
                    reports = (ESPPlayerPacketReports) field.get(esp);
                }
                var address = "127.0.0.1:25577";
                ConnectScreen.startConnecting(mc.gui.screen(), mc, ServerAddress.parseString(address),
                    new ServerData("Paper player ESP fixture", address, ServerData.Type.OTHER), false, null);
                phase = 1;
                return;
            }
            if (mc.player == null || mc.level == null) return;
            if (actor) {
                if (done) { phase = 99; mc.stop(); }
                return;
            }
            if (!hidden) {
                for (var player : mc.level.players()) {
                    if (player.getGameProfile().name().equals("FixtureActor")) {
                        actorId = player.getId();
                        actorUuid = player.getUUID();
                    }
                }
                return;
            }
            check(actorId != Integer.MIN_VALUE && actorUuid != null, "actor was never tracked before hiding");
            if (!injecting) return;
            if (!removed) {
                if (mc.level.getEntity(actorId) != null) return;
                var report = reports.newestFirst().stream().filter(r -> r.id() == actorId).findFirst().orElse(null);
                if (report == null) return;
                check(mc.getConnection().getPlayerInfo(actorUuid) == null, "player info still present");
                check(report.uuid().equals(actorUuid) && report.pos().y == -56
                    && report.source() == ESPPlayerPacketReports.Source.SPAWN, "wrong injected spawn report");
                var current = ESP.class.getDeclaredMethod("currentPlayerPacketReport", ESPPlayerPacketReports.Report.class, long.class);
                current.setAccessible(true);
                check((boolean) current.invoke(esp, report, System.nanoTime() / 1_000_000L), "report is not eligible for rendering");
                phase = 3;
                return;
            }
            check(phase == 3, "injected report was not observed before removal");
            if (++afterRemove < 5) return;
            check(reports.newestFirst().stream().noneMatch(r -> r.id() == actorId), "removal left a stale report");
            MeteorClient.LOG.info("PAPER_PLAYER_ESP_PASS: hidden player spawn without info became unverified report; removal cleared it");
            phase = 99;
            mc.stop();
        } catch (Throwable error) {
            MeteorClient.LOG.error("PAPER_PLAYER_ESP_FAIL: {}", error.toString());
            phase = 99;
            MeteorClient.mc.stop();
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
