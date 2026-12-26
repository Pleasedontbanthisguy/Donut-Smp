/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.StorageBlockListSetting;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.core.BlockPos;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.level.block.Blocks;

import java.net.InetSocketAddress;
import java.util.ArrayList;

/** Exercises the camera-relative storage fade against a disposable loopback server. */
public final class StorageFadeLiveProbe {
    private int phase, ticks, settled;
    private Freecam freecam;
    private StorageESP storage;
    private boolean oldFreecam, oldStorage;
    private String oldMode, oldFade;
    private java.util.List<net.minecraft.world.level.block.entity.BlockEntityType<?>> oldTypes;

    public static void install() {
        var probe = new StorageFadeLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
    }

    private void tick() {
        if (phase == 3) return;
        if (++ticks > 1200) throw new AssertionError("Storage fade fixture timed out in phase " + phase);
        var mc = MeteorClient.mc;
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;
        var address = mc.getConnection().getConnection().getRemoteAddress();
        check(address instanceof InetSocketAddress inet && inet.getAddress().isLoopbackAddress(), "fixture requires loopback");
        if (phase == 0) {
            if (!mc.player.onGround() || mc.gui.screen() != null || !mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)
                || Math.abs(mc.player.getX() - 0.5) > 0.1 || Math.abs(mc.player.getZ() - 0.5) > 0.1) return;
            freecam = Modules.get().get(Freecam.class);
            storage = Modules.get().get(StorageESP.class);
            oldFreecam = freecam.isActive();
            oldStorage = storage.isActive();
            freecam.disable();
            storage.disable();
            oldMode = storage.settings.get("mode").get().toString();
            oldFade = storage.settings.get("fade-distance").get().toString();
            var types = (StorageBlockListSetting) storage.settings.get("storage-blocks");
            oldTypes = new ArrayList<>(types.get());
            setting("storage-blocks", "minecraft:chest");
            setting("mode", "Box");
            setting("fade-distance", "6");
            mc.getConnection().sendCommand("setblock 0 80 1 minecraft:chest");
            freecam.enable();
            storage.enable();
            phase = 1;
        }
        if (phase == 1) {
            freecam.pos.set(0.5, 81.62, -8.5);
            freecam.prevPos.set(freecam.pos);
            freecam.yaw = freecam.lastYaw = 0;
            freecam.pitch = freecam.lastPitch = 0;
            if (!mc.level.getBlockState(new BlockPos(0, 80, 1)).is(Blocks.CHEST)
                || mc.gameRenderer.mainCamera().position().z > -8 || ++settled < 15) return;
            check(prepared(), "a chest near the player body must remain visible to the distant camera");
            check(Integer.parseInt(storage.getInfoString()) > 0, "Storage ESP must process the loaded chest");
            settled = 0;
            phase = 2;
        } else if (phase == 2) {
            freecam.pos.set(0.5, 80.5, 1.5);
            freecam.prevPos.set(freecam.pos);
            if (mc.gameRenderer.mainCamera().position().distanceToSqr(0.5, 80.5, 1.5) > 0.01 || ++settled < 5) return;
            check(!prepared(), "a chest at the camera must fade out");
            storage.disable();
            freecam.disable();
            setting("mode", oldMode);
            setting("fade-distance", oldFade);
            ((StorageBlockListSetting) storage.settings.get("storage-blocks")).set(oldTypes);
            if (oldFreecam) freecam.enable();
            if (oldStorage) storage.enable();
            phase = 3;
            MeteorClient.LOG.info("STORAGE_FADE_LIVE_PASS");
            mc.stop();
        }
    }

    private boolean prepared() {
        try {
            var method = StorageESP.class.getDeclaredMethod("prepareColors", Color.class, double.class, double.class, double.class);
            method.setAccessible(true);
            return (boolean) method.invoke(storage, new Color(255, 255, 255, 255), 0.5, 80.5, 1.5);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private void setting(String name, String value) {
        check(storage.settings.get(name) != null && storage.settings.get(name).parse(value), "could not set " + name);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
