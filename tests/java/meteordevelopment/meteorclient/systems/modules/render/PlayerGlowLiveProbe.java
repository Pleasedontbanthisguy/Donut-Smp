/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import com.mojang.authlib.GameProfile;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiThemes;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.EntityTypeListSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.client.CameraType;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Renders a synthetic client-side player behind a server-created wall on a disposable loopback server. */
public final class PlayerGlowLiveProbe {
    private final Map<Module, Boolean> previousModules = new LinkedHashMap<>();
    private final Map<String, String> previousSettings = new LinkedHashMap<>();
    private ESP esp;
    private RemotePlayer target;
    private Set<EntityType<?>> previousTypes;
    private SettingColor previousColor;
    private CameraType previousCamera;
    private volatile boolean screenshotComplete;
    private int phase, ticks, phaseTicks;

    public static void install() {
        var probe = new PlayerGlowLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
    }

    private void tick() {
        if (phase == 6) return;
        if (++ticks > 1200) throw new AssertionError("Glow fixture timed out in phase " + phase);
        var mc = MeteorClient.mc;
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;
        var address = mc.getConnection().getConnection().getRemoteAddress();
        check(address instanceof InetSocketAddress inet && inet.getAddress().isLoopbackAddress(), "requires loopback");
        if (phase == 0) {
            if (!mc.player.onGround() || mc.gui.screen() != null
                || !mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)
                || Math.abs(mc.player.getX() - 0.5) > 0.1 || Math.abs(mc.player.getZ() - 0.5) > 0.1) return;
            var modules = Modules.get();
            for (Module module : List.of(modules.get(RaidView.class), modules.get(Freecam.class),
                modules.get(Xray.class), modules.get(WallHack.class), modules.get(Chams.class), modules.get(NoRender.class))) {
                previousModules.put(module, module.isActive());
            }
            for (Module module : previousModules.keySet()) module.disable();
            esp = modules.get(ESP.class);
            previousModules.put(esp, esp.isActive());
            esp.disable();
            for (String name : new String[]{"mode", "entity-radar", "live-render-range", "soft-glow", "shader-entity-labels", "shader-label-height", "color-mode", "fade-distance"}) {
                previousSettings.put(name, esp.settings.get(name).get().toString());
            }
            var selected = (EntityTypeListSetting) esp.settings.get("entities");
            previousTypes = new HashSet<>(selected.get());
            selected.set(Set.of(EntityTypes.PLAYER));
            var color = (ColorSetting) esp.settings.get("players-color");
            previousColor = new SettingColor(color.get());
            color.set(new SettingColor(40, 240, 210, 255));
            setting("mode", "Box");
            setting("entity-radar", "true");
            setting("live-render-range", "32");
            setting("soft-glow", "false");
            setting("shader-entity-labels", "false");
            setting("color-mode", "Entity Type");
            setting("fade-distance", "0");
            previousCamera = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.player.setYRot(0);
            mc.player.setXRot(0);
            target = new RemotePlayer(mc.level, new GameProfile(UUID.randomUUID(), "GlowProbe"));
            target.setId(1_900_010);
            target.setPos(0.5, 80, 3.5);
            mc.level.addEntity(target);
            mc.getConnection().sendCommand("fill -1 80 2 1 83 2 minecraft:stone");
            phase = 1;
        } else if (phase == 1) {
            if (!mc.level.getBlockState(new BlockPos(0, 81, 2)).is(Blocks.STONE)) return;
            Vec3 center = target.getBoundingBox().getCenter();
            var hit = mc.level.clip(new ClipContext(mc.player.getEyePosition(), center,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
            check(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().getZ() == 2, "a solid wall must occlude the player");
            if (++phaseTicks < 40) return;
            mc.getTutorial().stop();
            mc.gui.toastManager().clear();
            phaseTicks = 0;
            phase = 2;
        } else if (phase == 2) {
            if (++phaseTicks < 6) return;
            screenshot("glow-off.png");
            phase = 3;
        } else if (phase == 3) {
            if (!screenshotComplete) return;
            check(Files.isRegularFile(Path.of("/tmp/player-glow-live/screenshots/glow-off.png")), "baseline screenshot must exist");
            WButton button = findButton(esp.getWidget(GuiThemes.get()), "Set Up Player Glow");
            check(button != null && button.action != null, "glow setup button must be available");
            button.action.run();
            check(esp.mode.get() == ESP.Mode.Glow && esp.softGlow.get()
                && esp.settings.get("live-render-range").get().equals(0)
                && esp.settings.get("entity-radar").get().equals(false), "glow setup must select the intended settings");
            setting("shader-entity-labels", "true");
            setting("shader-label-height", "true");
            esp.enable();
            phaseTicks = 0;
            phase = 4;
        } else if (phase == 4) {
            if (++phaseTicks == 30) {
                check(!esp.shouldSkip(target) && esp.getColor(target) != null && esp.isGlow(), "synthetic player must be eligible for Glow");
                check(ESP.shaderLabelHeightSuffix(target.getY(), mc.gameRenderer.mainCamera().position().y).endsWith(" below"),
                    "height label must describe the target relative to the camera");
                screenshot("glow-on.png");
                return;
            }
            if (phaseTicks < 30 || !screenshotComplete) return;
            check(Files.isRegularFile(Path.of("/tmp/player-glow-live/screenshots/glow-on.png")), "glow screenshot must exist");
            Vec3 camera = mc.gameRenderer.mainCamera().position();
            target.setPos(camera.x, camera.y, camera.z + 1024);
            double distanceSquared = target.distanceToSqr(camera);
            check(!target.shouldRenderAtSqrDistance(distanceSquared), "fixture must exceed vanilla entity distance");
            check(target.shouldRender(camera.x, camera.y, camera.z), "Glow must keep selected received players eligible beyond vanilla entity distance");
            setting("live-render-range", "32");
            check(!target.shouldRender(camera.x, camera.y, camera.z), "a configured ESP distance limit must still apply");
            setting("live-render-range", "0");
            esp.disable();
            check(!target.shouldRender(camera.x, camera.y, camera.z), "distance override must stop when ESP is disabled");
            target.setPos(0.5, 80, 3.5);
            setting("mode", "Shader");
            esp.enable();
            phaseTicks = 0;
            phase = 5;
        } else if (phase == 5) {
            if (++phaseTicks == 30) {
                check(esp.isShader() && !esp.shouldSkip(target), "synthetic player must be eligible for Shader");
                screenshot("shader-height.png");
                return;
            }
            if (phaseTicks < 30 || !screenshotComplete) return;
            check(Files.isRegularFile(Path.of("/tmp/player-glow-live/screenshots/shader-height.png")),
                "shader screenshot must exist");
            esp.disable();
            mc.level.removeEntity(target.getId(), Entity.RemovalReason.DISCARDED);
            previousSettings.forEach(this::setting);
            ((EntityTypeListSetting) esp.settings.get("entities")).set(previousTypes);
            ((ColorSetting) esp.settings.get("players-color")).set(previousColor);
            mc.options.setCameraType(previousCamera);
            previousModules.forEach((module, active) -> { if (active) module.enable(); else module.disable(); });
            phase = 6;
            MeteorClient.LOG.info("PLAYER_GLOW_LIVE_PASS");
            mc.stop();
        }
    }

    private void screenshot(String name) {
        screenshotComplete = false;
        var mc = MeteorClient.mc;
        net.minecraft.client.Screenshot.grab(Path.of("/tmp/player-glow-live").toFile(), name,
            mc.gameRenderer.mainRenderTarget(), 1, _ -> screenshotComplete = true);
    }

    private void setting(String name, String value) {
        check(esp.settings.get(name) != null && esp.settings.get(name).parse(value), "could not set " + name);
    }

    private static WButton findButton(WWidget widget, String text) {
        if (widget instanceof WButton button && text.equals(button.getText())) return button;
        if (widget instanceof WContainer container) for (var cell : container.cells) {
            WButton found = findButton(cell.widget(), text);
            if (found != null) return found;
        }
        return null;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
