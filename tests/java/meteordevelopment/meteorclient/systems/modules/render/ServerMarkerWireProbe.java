/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import meteordevelopment.markers.ServerMarkerPayload;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.render.NametagUtils;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.joml.Vector2d;
import org.joml.Vector3d;

import java.nio.file.Files;
import java.util.UUID;

/** Runs the genuine Fabric play channel against a fresh local integrated world. */
public final class ServerMarkerWireProbe {
    private int phase, ticks, projectedFrames;
    private boolean screenshotWritten;
    private String screenshotName;
    private ServerMarkerPayload.Marker expected;

    public static void install() {
        var probe = new ServerMarkerWireProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(Render2DEvent.class, event -> probe.observeProjection()));
    }

    private void tick() {
        if (phase == 7) return;
        if (++ticks > 1600) throw new AssertionError("Marker wire fixture timed out in phase " + phase);
        var client = MeteorClient.mc;
        if (phase == 0) {
            if (client.gui.screen() == null || client.gui.overlay() != null) return;
            phase = 1;
            var settings = new LevelSettings("Marker wire regression", GameType.CREATIVE,
                LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
            client.createWorldOpenFlows().createFreshLevel("marker-wire-" + System.nanoTime(), settings,
                WorldOptions.testWorldWithRandomSeed(), WorldPresets::createTestWorldDimensions, client.gui.screen());
            return;
        }

        var player = client.player;
        var server = client.getSingleplayerServer();
        if (player == null || client.level == null || server == null || client.gui.screen() != null) return;
        var esp = Modules.get().get(ESP.class);
        UUID playerId = player.getUUID();

        if (phase == 1) {
            check(!server.isPublished(), "marker fixture must use only the local integrated world");
            check(!Modules.get().get(ServerMarker.class).isActive(), "standalone marker module is off");
            check(esp.settings.get("server-markers", Boolean.class).set(true), "ESP opts in to the marker feed");
            esp.enable();
            expected = new ServerMarkerPayload.Marker(client.level.dimension().identifier(), player.blockPosition().offset(4096, 0, 4096),
                "Meeting point", 30);
            check(!hasMarkerChunk(client.level), "the server waypoint is beyond the client's loaded terrain");
            send(server, playerId, ServerMarkerPayload.show(expected));
            phase = 2;
        } else if (phase == 2) {
            if (esp.currentServerMarker() == null) return;
            check(expected.equals(esp.currentServerMarker()), "ESP receives the marker without the standalone module");
            check(!hasMarkerChunk(client.level), "displaying a server marker does not load its terrain");
            player.setYRot(-45);
            player.setXRot(0);
            phase = 3;
        } else if (phase == 3 && projectedFrames >= 2) {
            player.setYRot(90);
            projectedFrames = 0;
            phase = 4;
        } else if (phase == 4 && projectedFrames >= 2) {
            capture(client);
            phase = 5;
        } else if (phase == 5 && screenshotWritten) {
            check(Files.isRegularFile(client.gameDirectory.toPath().resolve("screenshots").resolve(screenshotName)),
                "the fixture wrote a frame with the off-screen server waypoint");
            MeteorClient.LOG.info("SERVER_MARKER_ESP_SCREENSHOT {}", screenshotName);
            send(server, playerId, ServerMarkerPayload.clear());
            phase = 6;
        } else if (phase == 6 && esp.currentServerMarker() == null) {
            phase = 7;
            esp.disable();
            MeteorClient.LOG.info("SERVER_MARKER_ESP_WIRE_PASS");
            client.stop();
        }
    }

    private void observeProjection() {
        if (phase != 3 && phase != 4) return;
        var pos = expected.pos();
        double x = pos.getX() + 0.5, y = pos.getY() + 1.3, z = pos.getZ() + 0.5;
        var projected = new Vector3d();
        boolean inFront = NametagUtils.projectHudPoint(x, y, z, projected);
        boolean edge = NametagUtils.to2DPointEdge(inFront, projected, x, y, z, 20, new Vector2d(), new Vector2d());
        if ((phase == 3 && inFront && !edge) || (phase == 4 && edge)) projectedFrames++;
    }

    private void capture(Minecraft client) {
        screenshotName = "esp-server-marker-" + System.nanoTime() + ".png";
        Screenshot.grab(client.gameDirectory, screenshotName, client.gameRenderer.mainRenderTarget(), 1,
            message -> client.execute(() -> screenshotWritten = true));
    }

    private boolean hasMarkerChunk(ClientLevel level) {
        ChunkPos pos = ChunkPos.containing(expected.pos());
        return level.getChunkSource().getChunk(pos.x(), pos.z(), ChunkStatus.FULL, false) != null;
    }

    private static void send(IntegratedServer server, UUID id, ServerMarkerPayload payload) {
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(id);
            check(player != null && ServerPlayNetworking.canSend(player, ServerMarkerPayload.TYPE),
                "local client negotiated the marker channel");
            ServerPlayNetworking.send(player, payload);
        });
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
