/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import meteordevelopment.markers.ServerMarkerPayload;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.PreInit;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.orbit.EventHandler;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

public final class ServerMarker extends Module {
    private static final Color ACCENT = new Color(92, 226, 196);
    private final ServerMarkerInbox inbox = new ServerMarkerInbox();

    public ServerMarker() {
        super(Categories.Render, "server-marker", "Displays temporary waypoints explicitly sent by a compatible server.");
    }

    @PreInit
    public static void registerReceiver() {
        PayloadTypeRegistry.clientboundPlay().register(ServerMarkerPayload.TYPE, ServerMarkerPayload.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(ServerMarkerPayload.TYPE, (payload, context) -> {
            var client = context.client();
            if (context.player() != client.player || client.level == null) return;
            var module = Modules.get().get(ServerMarker.class);
            if (module == null || !(module.isActive() || espWantsMarker())) return;
            module.inbox.receive(client.level, client.level.dimension().identifier(), payload, System.nanoTime());
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> {
            var modules = Modules.get();
            var marker = modules == null ? null : modules.get(ServerMarker.class);
            if (marker != null) marker.inbox.clear();
        });
    }

    static boolean espWantsMarker() {
        var modules = Modules.get();
        var esp = modules == null ? null : modules.get(ESP.class);
        return esp != null && esp.wantsServerMarkers();
    }

    static void releaseEspMarker() {
        var modules = Modules.get();
        var marker = modules == null ? null : modules.get(ServerMarker.class);
        if (marker != null && !marker.isActive()) marker.inbox.clear();
    }

    @Override
    public void onDeactivate() {
        if (!espWantsMarker()) inbox.clear();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        inbox.clear();
    }

    ServerMarkerPayload.@Nullable Marker currentMarker() {
        return inbox.current(mc.level, System.nanoTime());
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        var marker = currentMarker();
        if (marker == null || espWantsMarker() || mc.gui.hud.isHidden()) return;
        event.depthRenderer.box(new AABB(marker.pos()).inflate(0.04), ACCENT, ACCENT, ShapeMode.Lines, 0);
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        var marker = currentMarker();
        if (marker == null || espWantsMarker() || mc.gui.hud.isHidden() || event.screenWidth < 100) return;

        String title = mc.font.plainSubstrByWidth("Server: " + marker.label(), event.screenWidth - 24);
        String line = marker.pos().getX() + ", " + marker.pos().getY() + ", " + marker.pos().getZ();
        int width = Math.max(mc.font.width(title), mc.font.width(line)) + 14;
        int x = (event.screenWidth - width) / 2, y = 10;
        event.graphics.fill(x, y, x + width, y + 2 * mc.font.lineHeight + 9, 0xE5101D24);
        event.graphics.fill(x, y, x + 2, y + 2 * mc.font.lineHeight + 9, ACCENT.getPacked());
        event.graphics.text(mc.font, title, x + 8, y + 4, ACCENT.getPacked());
        event.graphics.text(mc.font, line, x + 8, y + 6 + mc.font.lineHeight, 0xFFFFFFFF);
    }
}
