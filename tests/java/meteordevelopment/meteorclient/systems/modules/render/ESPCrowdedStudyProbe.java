/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import com.mojang.authlib.GameProfile;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.EntityTypeListSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.render.WorldMarkerLabelLayout;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Captures one synthetic local scene in both ESP detail modes for a human pilot. */
public final class ESPCrowdedStudyProbe {
    private final Path output = Path.of("/tmp/esp-crowded-study");
    private final AtomicBoolean chestPlaced = new AtomicBoolean();
    private final AtomicReference<Throwable> serverFailure = new AtomicReference<>();
    private volatile boolean screenshotDone;
    private ESP esp;
    private StorageESP storage;
    private BlockPos chest;
    private List<WorldMarkerLabelLayout.Rect> entityRects;
    private int phase, ticks, wait;

    public static void install() {
        var probe = new ESPCrowdedStudyProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
    }

    private void tick() {
        if (phase == 5) return;
        try {
            runTick();
        } catch (Throwable failure) {
            MeteorClient.LOG.error("ESP_STUDY_FAIL: phase={} reason={}", phase, failure.toString());
            phase = 5;
            MeteorClient.mc.stop();
        }
    }

    private void runTick() throws Exception {
        if (++ticks > 3000) throw new AssertionError("fixture timed out");
        if (serverFailure.get() != null) throw new AssertionError("server scene placement", serverFailure.get());
        var client = MeteorClient.mc;
        if (phase == 0) {
            if (client.gui.screen() == null || client.gui.overlay() != null) return;
            phase++;
            var settings = new LevelSettings("ESP visual study", GameType.CREATIVE,
                LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
            client.createWorldOpenFlows().createFreshLevel("esp-study-" + System.nanoTime(), settings,
                WorldOptions.testWorldWithRandomSeed(), WorldPresets::createTestWorldDimensions, client.gui.screen());
            return;
        }
        var server = client.getSingleplayerServer();
        if (client.player == null || client.level == null || server == null || client.gui.screen() != null) return;
        if (phase == 1) {
            check(!server.isPublished(), "fixture requires a private local world");
            if (!client.player.onGround()) return;
            Files.createDirectories(output.resolve("screenshots"));
            List.copyOf(Modules.get().getActive()).forEach(Module::disable);
            esp = Modules.get().get(ESP.class);
            storage = Modules.get().get(StorageESP.class);
            ((EntityTypeListSetting) esp.settings.get("entities")).set(Set.of(EntityTypes.PLAYER));
            setting(esp, "mode", "2D");
            setting(esp, "2d-entity-labels", "true");
            setting(esp, "group-overlapping-labels", "false");
            setting(esp, "live-label-detail", "Full");
            setting(esp, "label-background", "false");
            setting(esp, "dropped-item-finder", "true");
            setting(esp, "drop-labels", "true");
            setting(esp, "drop-count-panel", "false");
            setting(esp, "drop-beams", "true");
            setting(storage, "mode", "Box");
            setting(storage, "shape-mode", "Lines");
            setting(storage, "live-storage-labels", "true");
            setting(storage, "high-contrast-labels", "true");
            setting(storage, "label-background", "false");
            setting(storage, "highlight-range", "0");
            setting(storage, "fade-distance", "0");
            setting(storage, "storage-blocks", "minecraft:chest");
            storage.enable();
            esp.enable();
            double x = client.player.getX(), y = client.player.getY(), z = client.player.getZ();
            client.player.setYRot(0);
            client.player.setXRot(15);
            client.getTutorial().stop();
            client.gui.toastManager().clear();
            for (int i = 0; i < 12; i++) {
                var entity = new RemotePlayer(client.level, new GameProfile(UUID.randomUUID(), String.format("Scout%02d", i + 1)));
                entity.setId(1901000 + i);
                entity.setPos(x + (i % 6 - 2.5) * 3.4, y, z + 15 + (i / 6) * 6);
                entity.setNoGravity(true);
                client.level.addEntity(entity);
            }
            for (int i = 0; i < 8; i++) {
                var stack = new ItemStack(i == 0 ? Items.DIAMOND : Items.COBBLESTONE, i == 0 ? 7 : 2);
                var item = new ItemEntity(client.level, x + (i % 4 - 1.5) * 2.4, y + 1,
                    z + 7 + (i / 4) * 4, stack);
                item.setId(1902000 + i);
                item.setNoGravity(true);
                item.setDeltaMovement(0, 0, 0);
                client.level.addEntity(item);
            }
            chest = new BlockPos((int)Math.floor(x) + 3, Math.max(client.level.getMinY(), Math.min(0, (int)Math.floor(y) - 3)),
                (int)Math.floor(z) + 8);
            server.execute(() -> {
                try {
                    server.overworld().setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
                    check(server.overworld().getBlockState(chest).is(Blocks.CHEST), "server placed chest");
                    chestPlaced.set(true);
                } catch (Throwable failure) {
                    serverFailure.set(failure);
                }
            });
            phase++;
        } else if (phase == 2) {
            if (!chestPlaced.get() || !client.level.getBlockState(chest).is(Blocks.CHEST)
                || !"1".equals(storage.getInfoString())) return;
            int candidates = onScreen();
            if (candidates < 8 || dropCount() < 8 || ++wait < 30) return;
            setting(esp, "drop-labels", "false");
            wait = 0;
            phase = 7;
        } else if (phase == 7) {
            if (++wait < 10) return;
            entityRects = labelRectangles();
            check(entityRects.size() >= 2, "expected multiple visible entity labels, got " + entityRects.size());
            setting(esp, "drop-labels", "true");
            wait = 0;
            phase = 8;
        } else if (phase == 8) {
            if (++wait < 10) return;
            var combined = labelRectangles();
            check(combined.size() >= entityRects.size() + 3, "expected multiple visible item labels, got " + (combined.size() - entityRects.size()));
            check(combined.subList(0, entityRects.size()).equals(entityRects), "entity labels changed when items were enabled");
            for (var item : combined.subList(entityRects.size(), combined.size())) {
                for (var entity : entityRects) {
                    check(!overlaps(item, entity), "item label overlaps an entity label");
                }
            }
            MeteorClient.LOG.info("ESP_STUDY_SCENE: onScreenPlayerCandidates={} drops={} storageOutlines={} chestY={}", onScreen(), dropCount(), storage.getInfoString(), chest.getY());
            MeteorClient.LOG.info("ESP_LABEL_SEPARATION_PASS: entityRectangles={} combinedRectangles={}", entityRects.size(), combined.size());
            capture(client, "full.png");
            phase = 3;
        } else if (phase == 3 && screenshotDone) {
            check(Files.isRegularFile(output.resolve("screenshots/full.png")), "Full screenshot exists");
            setting(esp, "live-label-detail", "Automatic");
            screenshotDone = false;
            wait = 0;
            phase++;
        } else if (phase == 4) {
            if (++wait < 30) return;
            if (!screenshotDone) {
                capture(client, "automatic.png");
                phase = 6;
            }
        } else if (phase == 6 && screenshotDone) {
            check(Files.isRegularFile(output.resolve("screenshots/automatic.png")), "Automatic screenshot exists");
            check(onScreen() >= 8 && isCrowded(), "Automatic entered crowded state");
            check(dropCount() >= 8 && "1".equals(storage.getInfoString()), "targets still tracked");
            setting(esp, "2d-entity-labels", "false");
            setting(esp, "drop-labels", "false");
            wait = 0;
            phase = 9;
        } else if (phase == 9) {
            if (++wait < 10) return;
            check(labelRectangles().isEmpty(), "old labels must clear when both label types are off");
            setting(esp, "drop-labels", "true");
            wait = 0;
            phase = 10;
        } else if (phase == 10) {
            if (++wait < 10) return;
            check(labelRectangles().size() >= 3, "item labels should still appear without entity labels");
            MeteorClient.LOG.info("ESP_LABEL_RESET_PASS: disabled labels clear and item labels work alone");
            MeteorClient.LOG.info("ESP_STUDY_PASS: full and automatic captures written; automatic crowd state active, targets remain tracked");
            phase = 5;
            client.stop();
        }
    }

    private int onScreen() throws ReflectiveOperationException {
        var method = ESP.class.getDeclaredMethod("onScreenLabelCount");
        method.setAccessible(true);
        return (int)method.invoke(esp);
    }

    private List<WorldMarkerLabelLayout.Rect> labelRectangles() throws ReflectiveOperationException {
        var layoutField = ESP.class.getDeclaredField("entityLabelLayout");
        layoutField.setAccessible(true);
        var rectsField = WorldMarkerLabelLayout.class.getDeclaredField("rectangles");
        rectsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        var rects = (List<WorldMarkerLabelLayout.Rect>) rectsField.get(layoutField.get(esp));
        return List.copyOf(rects);
    }

    private static boolean overlaps(WorldMarkerLabelLayout.Rect a, WorldMarkerLabelLayout.Rect b) {
        return a.left() < b.right() && a.right() > b.left() && a.top() < b.bottom() && a.bottom() > b.top();
    }

    private boolean isCrowded() throws ReflectiveOperationException {
        var field = ESP.class.getDeclaredField("labelCrowd");
        field.setAccessible(true);
        var crowd = field.get(esp);
        var crowded = crowd.getClass().getDeclaredField("crowded");
        crowded.setAccessible(true);
        return crowded.getBoolean(crowd);
    }

    private int dropCount() throws ReflectiveOperationException {
        var field = ESP.class.getDeclaredField("dropSnapshot");
        field.setAccessible(true);
        var snapshot = field.get(esp);
        if (snapshot == null) return 0;
        var points = snapshot.getClass().getDeclaredMethod("points");
        points.setAccessible(true);
        return ((List<?>)points.invoke(snapshot)).size();
    }

    private void capture(net.minecraft.client.Minecraft client, String name) {
        screenshotDone = false;
        Screenshot.grab(output.toFile(), name, client.gameRenderer.mainRenderTarget(), 1,
            _ -> client.execute(() -> screenshotDone = true));
    }

    private static void setting(Module module, String name, String value) {
        check(module.settings.get(name) != null && module.settings.get(name).parse(value), "invalid setting " + name);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
