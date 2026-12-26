/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.misc;

import it.unimi.dsi.fastutil.Pair;
import it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.multiplayer.ServerData;

public class AutoReconnect extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    public final Setting<Double> time = sgGeneral.add(new DoubleSetting.Builder()
        .name("delay")
        .description("The amount of seconds to wait before reconnecting to the server.")
        .defaultValue(3.5)
        .min(0)
        .decimalPlaces(1)
        .build()
    );

    public final Setting<Boolean> button = sgGeneral.add(new BoolSetting.Builder()
        .name("hide-buttons")
        .description("Will hide the buttons related to Auto Reconnect.")
        .defaultValue(false)
        .build()
    );

    public final Setting<Integer> retryLimit = sgGeneral.add(new IntSetting.Builder()
        .name("retry-limit")
        .description("Maximum automatic attempts per interruption. Set to 0 to keep trying.")
        .defaultValue(0)
        .min(0)
        .sliderMax(20)
        .build()
    );

    public Pair<ServerAddress, ServerData> lastServerConnection;
    private final ReconnectPolicy policy = new ReconnectPolicy();
    private Screen connectScreen;
    private Screen disconnectScreen;
    private boolean automaticAttempt;

    public AutoReconnect() {
        super(Categories.Misc, "auto-reconnect", "Retries temporary multiplayer connection failures with increasing delays.");
        runInMainMenu = true;
        MeteorClient.EVENT_BUS.subscribe(new StaticListener());
    }

    public void onConnect(Screen screen, ServerAddress address, ServerData server, boolean transfer) {
        if (!automaticAttempt) policy.reset();
        disconnectScreen = null;
        if (transfer || server == null || server.isRealm()) {
            lastServerConnection = null;
            connectScreen = null;
            return;
        }
        lastServerConnection = new ObjectObjectImmutablePair<>(address, server);
        connectScreen = screen;
    }

    public void onConnectFailure(Screen screen) {
        if (connectScreen != null && mc.gui.screen() == connectScreen) matchDisconnect(screen);
    }

    public void onDisconnect(Screen screen, ServerData server) {
        if (!(screen instanceof DisconnectedScreen) || lastServerConnection == null
            || lastServerConnection.right() != server) return;
        matchDisconnect(screen);
    }

    private void matchDisconnect(Screen screen) {
        disconnectScreen = screen;
        connectScreen = null;
        policy.onDisconnect(System.nanoTime());
    }

    public boolean canReconnect(Screen screen) {
        return disconnectScreen == screen && lastServerConnection != null;
    }

    public boolean canRetry() {
        return policy.canRetry(retryLimit.get());
    }

    public long retryDelayNanos() {
        return policy.delayNanos(time.get());
    }

    public void reconnect(Screen screen, Screen parent, boolean automatic) {
        if (mc.gui.screen() != screen || !canReconnect(screen)) return;
        if (automatic && (!isActive() || !canRetry())) return;

        var destination = lastServerConnection;
        if (automatic) policy.onAutomaticAttempt();
        automaticAttempt = automatic;
        try {
            ConnectScreen.startConnecting(parent, mc, destination.left(), destination.right(), false, null);
        } finally {
            automaticAttempt = false;
        }
    }

    private class StaticListener {
        @EventHandler
        private void onGameJoined(GameJoinedEvent event) {
            connectScreen = null;
            if (lastServerConnection != null && lastServerConnection.right() == mc.getCurrentServer()) {
                policy.onJoin(System.nanoTime());
            }
        }
    }
}
