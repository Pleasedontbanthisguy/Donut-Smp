/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.utils.world;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.utils.PreInit;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;

import java.util.OptionalDouble;

import static meteordevelopment.meteorclient.MeteorClient.mc;

/**
 * Copied from <a href="https://github.com/S-B99/kamiblue/blob/feature/master/src/main/java/me/zeroeightsix/kami/util/LagCompensator.java">KAMI Blue</a>
 */
public class TickRate {
    public static TickRate INSTANCE = new TickRate();

    private final ServerTickSamples samples = new ServerTickSamples();
    private Connection connection;

    private TickRate() {}

    @PreInit
    public static void init() {
        MeteorClient.EVENT_BUS.subscribe(INSTANCE);
    }

    @EventHandler
    private synchronized void onReceivePacket(PacketEvent.Receive event) {
        if (connection != null && connection == event.connection && event.packet instanceof ClientboundSetTimePacket time) {
            samples.receive(time.gameTime(), System.nanoTime());
        }
    }

    @EventHandler
    private synchronized void onGameJoined(GameJoinedEvent event) {
        var listener = mc.getConnection();
        connection = listener == null ? null : listener.getConnection();
        samples.start(System.nanoTime());
    }

    @EventHandler
    private synchronized void onGameLeft(GameLeftEvent event) {
        connection = null;
        samples.stop();
    }

    public synchronized float getTickRate() {
        return Utils.canUpdate() ? samples.rate() : 0;
    }

    public synchronized OptionalDouble getObservedTickRate() {
        return connection != null && samples.hasEstimate() ? OptionalDouble.of(samples.rate()) : OptionalDouble.empty();
    }

    public synchronized float getTimeSinceLastTick() {
        return samples.secondsSinceUpdate(System.nanoTime());
    }
}
