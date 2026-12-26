/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import com.mojang.authlib.GameProfile;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.EntityTypeListSetting;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;

import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Checks the radar against a synthetic client-side player in a disposable local world. */
public final class PlayerRadarLiveProbe {
    private final UUID id = UUID.randomUUID();
    private final Map<String, String> saved = new LinkedHashMap<>();
    private ESP esp;
    private RemotePlayer target;
    private RemotePlayer nearby;
    private Set<EntityType<?>> savedTypes;
    private boolean wasActive;
    private volatile boolean screenshotComplete;
    private int phase, ticks, phaseTicks;

    public static void install() {
        var probe = new PlayerRadarLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
    }

    private void tick() {
        if (phase == 6) return;
        if (++ticks > 900) throw new AssertionError("player radar fixture timed out in phase " + phase);
        var mc = MeteorClient.mc;
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;
        var address = mc.getConnection().getConnection().getRemoteAddress();
        check(address instanceof InetSocketAddress inet && inet.getAddress().isLoopbackAddress(), "requires loopback");
        if (phase == 0) {
            if (!mc.player.onGround() || mc.gui.screen() != null) return;
            esp = Modules.get().get(ESP.class);
            wasActive = esp.isActive();
            esp.disable();
            for (String name : new String[]{"mode", "entity-radar", "radar-style", "radar-range", "radar-height", "radar-players-only", "radar-lowest-player"}) {
                saved.put(name, esp.settings.get(name).get().toString());
            }
            var selected = (EntityTypeListSetting) esp.settings.get("entities");
            savedTypes = new HashSet<>(selected.get());
            selected.set(Set.of(EntityTypes.PLAYER));
            setting("mode", "Box");
            setting("entity-radar", "true");
            setting("radar-range", "256");
            setting("radar-height", "24");
            setting("radar-players-only", "true");
            setting("radar-lowest-player", "true");
            target = new RemotePlayer(mc.level, new GameProfile(id, "DepthProbe"));
            target.setId(1_900_001);
            target.setPos(mc.player.getX() + 4, mc.level.getMinY() + 5, mc.player.getZ());
            mc.level.addEntity(target);
            nearby = new RemotePlayer(mc.level, new GameProfile(UUID.randomUUID(), "NearProbe"));
            nearby.setId(1_900_002);
            nearby.setPos(mc.player.getX() + 70, mc.player.getY() - 10, mc.player.getZ() + 40);
            mc.level.addEntity(nearby);
            esp.enable();
            phase = 1;
            phaseTicks = 0;
        } else if (phase == 1) {
            if (++phaseTicks < 12) return;
            check(!sampled(), "the default height filter must exclude the synthetic player below it");
            setting("radar-height", "0");
            phase = 2;
            phaseTicks = 0;
        } else if (phase == 2) {
            if (++phaseTicks < 100) return;
            check(sampled(), "all heights must include the loaded synthetic player near the bottom of the world");
            mc.getTutorial().stop();
            mc.gui.toastManager().clear();
            setting("radar-style", "Classic");
            phaseTicks = 0;
            phase = 3;
        } else if (phase == 3) {
            if (++phaseTicks < 5) return;
            screenshotComplete = false;
            net.minecraft.client.Screenshot.grab(Path.of("/tmp/player-radar-live").toFile(), "radar-classic.png",
                mc.gameRenderer.mainRenderTarget(), 1, _ -> screenshotComplete = true);
            phase = 4;
        } else if (phase == 4) {
            if (!screenshotComplete) return;
            check(Files.isRegularFile(Path.of("/tmp/player-radar-live/screenshots/radar-classic.png")), "classic screenshot must be saved");
            setting("radar-style", "Modern");
            phaseTicks = 0;
            phase = 5;
        } else if (phase == 5) {
            if (++phaseTicks == 5) {
                screenshotComplete = false;
                net.minecraft.client.Screenshot.grab(Path.of("/tmp/player-radar-live").toFile(), "radar-modern.png",
                    mc.gameRenderer.mainRenderTarget(), 1, _ -> screenshotComplete = true);
                return;
            }
            if (phaseTicks < 5 || !screenshotComplete) return;
            check(Files.isRegularFile(Path.of("/tmp/player-radar-live/screenshots/radar-modern.png")), "modern screenshot must be saved");
            mc.level.removeEntity(target.getId(), Entity.RemovalReason.DISCARDED);
            mc.level.removeEntity(nearby.getId(), Entity.RemovalReason.DISCARDED);
            esp.disable();
            saved.forEach(this::setting);
            ((EntityTypeListSetting) esp.settings.get("entities")).set(savedTypes);
            if (wasActive) esp.enable();
            phase = 6;
            MeteorClient.LOG.info("PLAYER_RADAR_DEPTH_LIVE_PASS");
            mc.stop();
        }
    }

    private boolean sampled() {
        try {
            var field = ESP.class.getDeclaredField("radarPoints");
            field.setAccessible(true);
            for (Object point : (List<?>) field.get(esp)) {
                var uuid = point.getClass().getDeclaredMethod("uuid");
                uuid.setAccessible(true);
                if (id.equals(uuid.invoke(point))) return true;
            }
            return false;
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private void setting(String name, String value) {
        check(esp.settings.get(name) != null && esp.settings.get(name).parse(value), "could not set " + name);
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
