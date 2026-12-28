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
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.PositionPath;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** A private server sends a player spawn without the player-info entry Minecraft requires. */
public final class ESPPlayerPacketLiveProbe {
    private static final int ID = 1_900_101;
    private final UUID uuid = UUID.randomUUID();
    private final AtomicInteger spawns = new AtomicInteger(), syncs = new AtomicInteger(), teleports = new AtomicInteger(), removes = new AtomicInteger();
    private final AtomicReference<Throwable> failure = new AtomicReference<>();
    private ESP esp;
    private Vec3 initial, moved;
    private int phase, ticks, stable;

    public static void install() {
        var probe = new ESPPlayerPacketLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(PacketEvent.Receive.class, event -> {
            if (event.packet instanceof ClientboundAddEntityPacket packet && packet.getId() == ID) probe.spawns.incrementAndGet();
            if (event.packet instanceof ClientboundEntityPositionSyncPacket packet && packet.id() == ID) probe.syncs.incrementAndGet();
            if (event.packet instanceof ClientboundTeleportEntityPacket packet && packet.id() == ID) probe.teleports.incrementAndGet();
            if (event.packet instanceof ClientboundRemoveEntitiesPacket packet && packet.entityIds().contains(ID)) probe.removes.incrementAndGet();
        }));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, _ -> probe.tick()));
    }

    private void tick() {
        if (phase == 99) return;
        try { run(); }
        catch (Throwable error) {
            MeteorClient.LOG.error("PLAYER_PACKET_FAIL phase={} reason={}", phase, error.toString());
            phase = 99;
            MeteorClient.mc.stop();
        }
    }

    private void run() throws ReflectiveOperationException {
        if (++ticks > 1500) throw new AssertionError("fixture timed out");
        if (failure.get() != null) throw new AssertionError("server operation failed", failure.get());
        var mc = MeteorClient.mc;
        if (phase == 0) {
            if (mc.gui.screen() == null || mc.gui.overlay() != null) return;
            var settings = new LevelSettings("Player packet test", GameType.CREATIVE,
                LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("player-packet-" + System.nanoTime(), settings,
                WorldOptions.testWorldWithRandomSeed(), WorldPresets::createTestWorldDimensions, mc.gui.screen());
            phase = 1;
            return;
        }
        var server = mc.getSingleplayerServer();
        if (mc.player == null || mc.level == null || server == null || mc.gui.screen() != null) return;
        if (phase == 1) {
            if (!mc.player.onGround()) return;
            check(!server.isPublished(), "private integrated world required");
            List.copyOf(Modules.get().getActive()).forEach(Module::disable);
            esp = Modules.get().get(ESP.class);
            ((EntityTypeListSetting) esp.settings.get("entities")).set(Set.of(EntityTypes.PLAYER));
            var setting = esp.settings.get("player-packet-reports");
            boolean expectMissing = Boolean.getBoolean("projectu.playerSpawnExpectMissing");
            check(expectMissing || setting != null, "player packet setting missing");
            if (setting != null) check(setting.parse("true"), "enable player packet reports");
            esp.enable();
            initial = new Vec3(mc.player.getX() + 4, mc.level.getMinY() + 5, mc.player.getZ());
            moved = initial.add(2, 0, 0);
            sendSpawn();
            phase = 2;
            return;
        }
        if (phase == 2 && spawns.get() >= 1 && ++stable >= 10) {
            check(mc.getConnection().getPlayerInfo(uuid) == null && mc.level.getEntity(ID) == null,
                "vanilla must skip the player without a profile");
            boolean expectMissing = Boolean.getBoolean("projectu.playerSpawnExpectMissing");
            check((reportPos() != null) != expectMissing, "unexpected spawn report");
            if (expectMissing) {
                MeteorClient.LOG.info("PLAYER_PACKET_REPRO: player spawn packet received, player info missing, no ESP report");
                phase = 99;
                mc.stop();
                return;
            }
            check(reportPos().equals(initial), "spawn coordinates differ");
            check(renderable(), "spawn report is not eligible for rendering");
            UUID local = mc.player.getUUID();
            server.execute(() -> {
                try {
                    var player = server.getPlayerList().getPlayer(local);
                    check(player != null, "player missing");
                    player.connection.send(new ClientboundEntityPositionSyncPacket(ID, PositionPath.of(moved), 0, 0, 0, false));
                } catch (Throwable error) { failure.set(error); }
            });
            phase = 3;
            return;
        }
        if (phase == 3 && syncs.get() >= 1 && moved.equals(reportPos())) {
            UUID local = mc.player.getUUID();
            server.execute(() -> {
                try {
                    var player = server.getPlayerList().getPlayer(local);
                    check(player != null, "player missing");
                    player.connection.send(new ClientboundTeleportEntityPacket(ID,
                        new PositionMoveRotation(new Vec3(100, 100, 100), Vec3.ZERO, 0, 0), Set.of(Relative.X), false));
                } catch (Throwable error) { failure.set(error); }
            });
            phase = 4;
            stable = 0;
            return;
        }
        if (phase == 4 && teleports.get() >= 1 && ++stable >= 10) {
            check(moved.equals(reportPos()), "relative teleport changed the reported position");
            UUID local = mc.player.getUUID();
            server.execute(() -> {
                try {
                    var player = server.getPlayerList().getPlayer(local);
                    check(player != null, "player missing");
                    player.connection.send(new ClientboundRemoveEntitiesPacket(ID));
                } catch (Throwable error) { failure.set(error); }
            });
            phase = 5;
            return;
        }
        if (phase == 5 && removes.get() >= 1 && reportPos() == null) {
            check(esp.settings.get("player-packet-reports").parse("false"), "disable player packet reports");
            sendSpawn();
            stable = 0;
            phase = 6;
            return;
        }
        if (phase == 6 && spawns.get() >= 2 && ++stable >= 10) {
            check(reportPos() == null, "disabled reports accepted a spawn");
            MeteorClient.LOG.info("PLAYER_PACKET_PASS: missing player info reported, sync updated, removal and opt-out cleared it");
            phase = 99;
            mc.stop();
        }
    }

    private void sendSpawn() {
        var mc = MeteorClient.mc;
        var server = mc.getSingleplayerServer();
        UUID local = mc.player.getUUID();
        server.execute(() -> {
            try {
                var player = server.getPlayerList().getPlayer(local);
                check(player != null, "player missing");
                player.connection.send(new ClientboundAddEntityPacket(ID, uuid, initial.x, initial.y, initial.z,
                    0, 0, EntityTypes.PLAYER, 0, Vec3.ZERO, 0));
            } catch (Throwable error) { failure.set(error); }
        });
    }

    private Vec3 reportPos() throws ReflectiveOperationException {
        Object report = report();
        if (report == null) return null;
        var pos = report.getClass().getDeclaredMethod("pos");
        pos.setAccessible(true);
        return (Vec3) pos.invoke(report);
    }

    private boolean renderable() throws ReflectiveOperationException {
        Object report = report();
        if (report == null) return false;
        var method = ESP.class.getDeclaredMethod("currentPlayerPacketReport", report.getClass(), long.class);
        method.setAccessible(true);
        return (boolean) method.invoke(esp, report, System.nanoTime() / 1_000_000L);
    }

    private Object report() throws ReflectiveOperationException {
        try {
            var field = ESP.class.getDeclaredField("playerPacketReports");
            field.setAccessible(true);
            Object reports = field.get(esp);
            var list = reports.getClass().getDeclaredMethod("newestFirst");
            list.setAccessible(true);
            for (Object report : (List<?>) list.invoke(reports)) {
                var id = report.getClass().getDeclaredMethod("id");
                id.setAccessible(true);
                if ((int) id.invoke(report) == ID) return report;
            }
            return null;
        } catch (NoSuchFieldException missing) {
            if (Boolean.getBoolean("projectu.playerSpawnExpectMissing")) return null;
            throw missing;
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
