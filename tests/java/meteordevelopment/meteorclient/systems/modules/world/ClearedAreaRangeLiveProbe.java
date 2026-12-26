/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.net.InetSocketAddress;
import java.util.LinkedHashMap;
import java.util.Map;

/** Exercises a received floor six chunks away on a disposable loopback server. */
public final class ClearedAreaRangeLiveProbe {
    private int phase;
    private int ticks;
    private int phaseTicks;
    private ClearedAreas scanner;
    private Integer previousRenderDistance;
    private boolean scannerWasActive;
    private final Map<String, String> previousSettings = new LinkedHashMap<>();

    public static void install() {
        var probe = new ClearedAreaRangeLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
    }

    private void tick() {
        if (phase == 3) return;
        if (++ticks > 1600) throw new AssertionError("Cleared-area range fixture timed out in phase " + phase);
        var mc = MeteorClient.mc;
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;
        var address = mc.getConnection().getConnection().getRemoteAddress();
        check(address instanceof InetSocketAddress inet && inet.getAddress().isLoopbackAddress(), "requires loopback");
        if (phase == 0) {
            if (previousRenderDistance == null) {
                previousRenderDistance = mc.options.renderDistance().get();
                if (previousRenderDistance < 8) mc.options.renderDistance().set(8);
            }
            if (mc.player.getX() < 0 || mc.player.getX() >= 1 || mc.player.getZ() < 0 || mc.player.getZ() >= 1
                || mc.level.getChunkSource().getChunk(6, 0, ChunkStatus.FULL, false) == null) return;
            scanner = Modules.get().get(ClearedAreas.class);
            scannerWasActive = scanner.isActive();
            scanner.disable();
            for (String name : new String[]{"scan-origin", "chunk-radius", "scan-height", "stone-floor-y", "blocks-per-tick"}) {
                previousSettings.put(name, scanner.settings.get(name).get().toString());
            }
            setting("scan-origin", "Player");
            setting("chunk-radius", "4");
            setting("scan-height", "1");
            setting("stone-floor-y", "5");
            setting("blocks-per-tick", "32768");
            scanner.enable();
            phase = 1;
            phaseTicks = 0;
        } else if (phase == 1) {
            if (++phaseTicks < 100) return;
            check(!hasFarFloor(), "the floor must be outside a four-chunk radius");
            setting("chunk-radius", "8");
            phase = 2;
            phaseTicks = 0;
        } else if (phase == 2) {
            if (++phaseTicks > 900) throw new AssertionError("six-chunk floor was not detected");
            if (!hasFarFloor()) return;
            setting("chunk-radius", "4");
            phase = 3;
            MeteorClient.LOG.info("CLEARED_AREA_RANGE_LIVE_PASS");
            scanner.disable();
            previousSettings.forEach(this::setting);
            if (scannerWasActive) scanner.enable();
            mc.options.renderDistance().set(previousRenderDistance);
            mc.stop();
        }
    }

    private boolean hasFarFloor() {
        return scanner.currentFloorClues(MeteorClient.mc.level).stream()
            .anyMatch(pos -> pos.getX() >= 96 && pos.getX() < 112 && pos.getZ() >= 0 && pos.getZ() < 16 && pos.getY() == 6);
    }

    private void setting(String name, String value) {
        check(scanner.settings.get(name) != null && scanner.settings.get(name).parse(value), "could not set " + name);
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
