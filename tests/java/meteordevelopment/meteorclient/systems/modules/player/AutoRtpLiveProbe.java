/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.player;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiThemes;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.world.ChunkInsights;
import meteordevelopment.meteorclient.systems.waypoints.Waypoint;
import meteordevelopment.meteorclient.systems.waypoints.Waypoints;
import meteordevelopment.meteorclient.utils.world.Dimension;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.core.BlockPos;
import net.minecraft.server.permissions.Permissions;

import java.net.InetSocketAddress;

/** Opt-in integration fixture for a disposable loopback server. */
public final class AutoRtpLiveProbe {
    private enum Phase { Waiting, Arrival, FinalSurvey, SurveyComplete, Timeout, Complete }
    private final boolean local;
    private Phase phase = Phase.Waiting;
    private int ticks;
    private AutoRtp module;
    private AutoRtpJournal journal;
    private BlockPos origin;
    private WButton oldCopy;

    private AutoRtpLiveProbe(boolean local) {
        this.local = local;
    }

    public static void install(boolean local) {
        AutoRtpLiveProbe probe = new AutoRtpLiveProbe(local);
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
    }

    private void tick() {
        if (phase == Phase.Complete) return;
        var mc = MeteorClient.mc;
        if (++ticks > 1600) throw new AssertionError("Auto RTP live fixture timed out in " + phase);
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;
        if (local) {
            check(mc.getSingleplayerServer() != null && !mc.getSingleplayerServer().isPublished(), "local fixture requires a private world");
        } else {
            var address = mc.getConnection().getConnection().getRemoteAddress();
            check(address instanceof InetSocketAddress inet && inet.getAddress() != null && inet.getAddress().isLoopbackAddress(),
                "live fixture requires a loopback multiplayer server");
        }
        if (phase == Phase.Waiting) {
            if (!mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)
                || !mc.player.onGround() || mc.gui.screen() != null) return;
            module = Modules.get().get(AutoRtp.class);
            module.disable();
            setting("allow-multiplayer", Boolean.class, true);
            setting("start-immediately", Boolean.class, true);
            setting("minimum-hearts", Integer.class, 0);
            setting("radius", Integer.class, 16);
            setting("stop-on-item", Boolean.class, false);
            setting("stop-on-base-lead", Boolean.class, false);
            setting("arrival-timeout-seconds", Integer.class, 5);
            setting("server-rtp-command", String.class, "tp @s 48 80 0");
            origin = mc.player.blockPosition().immutable();
            try {
                var field = AutoRtp.class.getDeclaredField("journal");
                field.setAccessible(true);
                journal = (AutoRtpJournal) field.get(module);
            } catch (ReflectiveOperationException error) {
                throw new AssertionError(error);
            }
            module.enable();
            phase = Phase.Arrival;
            return;
        }
        if (phase == Phase.Arrival && !journal.newestFirst().isEmpty()) {
            check(module.isActive(), "a completed trip must not stop Auto RTP");
            module.disable();
            var trips = journal.newestFirst();
            check(trips.size() == 1, "one observed server arrival must be recorded");
            var trip = trips.getFirst();
            check(trip.origin().equals(origin), "the trip must retain the observed origin");
            if (!local) check(trip.destination().equals(new BlockPos(48, 80, 0)), "the trip must record the observed destination");
            WWidget widget = module.getWidget(GuiThemes.get());
            check(hasLabel(widget, "Trip 1 |"), "the journal must show the completed trip");
            oldCopy = findButton(widget, "Copy XYZ");
            WButton save = findButton(widget, "Save waypoint");
            check(oldCopy != null && save != null, "journal actions must be available after stopping");
            oldCopy.action.run();
            BlockPos destination = trip.destination();
            check(mc.keyboardHandler.getClipboard().contains("X " + destination.getX() + " Y " + destination.getY()
                + " Z " + destination.getZ() + " (Overworld)"), "copy must use the recorded coordinates");
            save.action.run();
            boolean found = false;
            for (Waypoint waypoint : Waypoints.get()) {
                if (waypoint.name.get().equals("Auto RTP trip 1") && waypoint.pos.get().equals(trip.destination())
                    && waypoint.dimension.get() == Dimension.Overworld) found = true;
            }
            check(found, "save must create an Overworld waypoint at the observed destination");
            setting("server-rtp-command", String.class, "say no-teleport");
            module.enable();
            mc.keyboardHandler.setClipboard("unchanged");
            oldCopy.action.run();
            check(mc.keyboardHandler.getClipboard().equals("unchanged"), "an old journal action must not cross activations");
            if (local) {
                module.disable();
                check(journal.newestFirst().isEmpty(), "new local activations must start with an empty journal");
                MeteorClient.LOG.info("AUTO_RTP_SINGLEPLAYER_JOURNAL_PASS");
                phase = Phase.Complete;
                mc.stop();
                return;
            }
            setting("stop-on-base-lead", Boolean.class, true);
            setting("lead-radius", Integer.class, 16);
            setting("lead-minimum-score", Integer.class, 17);
            setting("lead-minimum-categories", Integer.class, 7);
            Modules.get().get(ChunkInsights.class).disable();
            simulateLastRemoteArrival();
            check(module.isActive(), "a final arrival must wait for the enabled base lead survey");
            check(mc.player.blockPosition().equals(readField("awaitingArrival")),
                "the base lead survey must wait for the recorded server destination");
            phase = Phase.FinalSurvey;
            return;
        }
        if (phase == Phase.FinalSurvey) {
            check(module.isActive(), "Auto RTP stopped before the base lead survey");
            if (!module.getInfoString().contains("enable Chunk Insights and Base Leads")) return;
            ChunkInsights insights = Modules.get().get(ChunkInsights.class);
            check(insights.settings.get("base-leads", Boolean.class).set(true), "could not enable base leads");
            check(insights.settings.get("blocks-per-tick", Integer.class).set(65536), "could not set scan budget");
            insights.enable();
            phase = Phase.SurveyComplete;
            return;
        }
        if (phase == Phase.SurveyComplete && Boolean.TRUE.equals(readField("surveyReady"))) {
            check(module.isActive(), "Auto RTP must continue after the survey completes");
            module.disable();
            Modules.get().get(ChunkInsights.class).disable();
            setting("stop-on-base-lead", Boolean.class, false);
            module.enable();
            phase = Phase.Timeout;
            return;
        }
        if (phase == Phase.Timeout && !module.isActive()) {
            check(journal.newestFirst().isEmpty(), "a request without an observed teleport must not record a trip");
            MeteorClient.LOG.info("AUTO_RTP_MULTIPLAYER_JOURNAL_PASS");
            phase = Phase.Complete;
            mc.stop();
        }
    }

    private void simulateLastRemoteArrival() {
        var mc = MeteorClient.mc;
        var position = mc.player.position();
        var start = position.add(-32, 0, 0);
        try {
            writeField("pending", true);
            writeField("remotePending", true);
            writeField("remoteOrigin", start);
            writeField("remoteLevel", mc.level);
            writeField("remoteConnection", mc.getConnection().getConnection());
            AutoRtpRemoteArrival arrival = (AutoRtpRemoteArrival) readField("remoteArrival");
            arrival.observe(start, position, 32, 0, 0);
            var method = AutoRtp.class.getDeclaredMethod("checkRemoteArrival");
            method.setAccessible(true);
            method.invoke(module);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private Object readField(String name) {
        try {
            var field = AutoRtp.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(module);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private void writeField(String name, Object value) throws ReflectiveOperationException {
        var field = AutoRtp.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(module, value);
    }

    private <T> void setting(String name, Class<T> type, T value) {
        var setting = module.settings.get(name, type);
        check(setting != null && setting.set(value), "could not set " + name);
    }

    private static boolean hasLabel(WWidget widget, String prefix) {
        if (widget instanceof WLabel label && label.get().startsWith(prefix)) return true;
        if (widget instanceof WContainer container) {
            for (var cell : container.cells) if (hasLabel(cell.widget(), prefix)) return true;
        }
        return false;
    }

    private static WButton findButton(WWidget widget, String text) {
        if (widget instanceof WButton button && text.equals(button.getText())) return button;
        if (widget instanceof WContainer container) {
            for (var cell : container.cells) {
                WButton result = findButton(cell.widget(), text);
                if (result != null) return result;
            }
        }
        return null;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
