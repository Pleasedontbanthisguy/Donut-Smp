/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.misc;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.combat.KillAura;
import meteordevelopment.meteorclient.systems.modules.player.AutoClicker;
import meteordevelopment.meteorclient.systems.modules.render.StorageESP;
import meteordevelopment.meteorclient.systems.modules.world.ChunkInsights;
import meteordevelopment.meteorclient.systems.modules.world.AutoTunneler;
import meteordevelopment.meteorclient.utils.world.TickRate;
import meteordevelopment.orbit.EventHandler;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.network.Connection;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/** Local, opt-in evidence for diagnosing client and connection problems. */
public final class Troubleshooting extends Module {
    private static final int SAMPLE_INTERVAL = 20;
    private static final int MOD_LIMIT = 160;
    private static final int ACTIVE_MODULE_LIMIT = 100;
    private final TroubleshootingPackets packets = new TroubleshootingPackets();
    private final TroubleshootingErrors errors = new TroubleshootingErrors();
    private final TroubleshootingSamples samples = new TroubleshootingSamples();
    private volatile Connection trackedConnection;
    private int ticksUntilSample;
    private int connections;
    private long startedAt;

    public Troubleshooting() {
        super(Categories.Misc, "troubleshooting", "Captures local diagnostics for a report you can copy and share.");
        runInMainMenu = true;
        serialize = false;
    }

    @Override
    public void onActivate() {
        packets.clear();
        samples.clear();
        errors.start();
        startedAt = System.currentTimeMillis();
        ticksUntilSample = 0;
        trackedConnection = currentConnection();
        connections = trackedConnection == null ? 0 : 1;
    }

    @Override
    public void onDeactivate() {
        trackedConnection = null;
        errors.stop();
    }

    @EventHandler
    private void onJoin(GameJoinedEvent event) {
        Connection connection = currentConnection();
        if (connection != null && connection != trackedConnection) {
            trackedConnection = connection;
            if (connections < Integer.MAX_VALUE) connections++;
        }
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        trackedConnection = null;
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        if (event.connection != null && event.connection == trackedConnection && event.packet != null)
            packets.record(TroubleshootingPackets.Direction.Incoming, event.packet.getClass());
    }

    @EventHandler
    private void onSend(PacketEvent.Send event) {
        if (event.connection != null && event.connection == trackedConnection && event.packet != null)
            packets.record(TroubleshootingPackets.Direction.OutgoingAttempt, event.packet.getClass());
    }

    @EventHandler
    private void onSent(PacketEvent.Sent event) {
        if (event.connection != null && event.connection == trackedConnection && event.packet != null)
            packets.record(TroubleshootingPackets.Direction.OutgoingDispatch, event.packet.getClass());
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (ticksUntilSample-- > 0) return;
        ticksUntilSample = SAMPLE_INTERVAL - 1;
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;
        var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        int ping = info == null ? -1 : info.getLatency();
        double tps = TickRate.INSTANCE.getObservedTickRate().orElse(Double.NaN);
        Runtime runtime = Runtime.getRuntime();
        KillAura aura = Modules.get().get(KillAura.class);
        String status = aura != null && aura.isActive() ? aura.getCombatStatusText() : "disabled";
        AutoClicker clicker = Modules.get().get(AutoClicker.class);
        String clickerStatus = clicker == null ? "unavailable" : clicker.troubleshootingStatus();
        samples.add(new TroubleshootingSamples.Sample(System.currentTimeMillis(), mc.getFps(), ping, tps,
            runtime.totalMemory() - runtime.freeMemory(), status, clickerStatus));
    }

    private Connection currentConnection() {
        return mc.getConnection() == null ? null : mc.getConnection().getConnection();
    }

    @Override
    public WWidget getWidget(GuiTheme theme) {
        var list = theme.verticalList();
        list.add(theme.label("Enable Troubleshooting, reproduce the issue, then copy the report."));
        list.add(theme.label("Packet counts exclude contents and may miss canceled or silent packets."));
        list.add(theme.label("Warning/error excerpts and notes may contain private information; review before sharing."));
        var expected = list.add(theme.textBox("", "What did you expect?")).minWidth(220).expandX().widget();
        var observed = list.add(theme.textBox("", "What happened instead?")).minWidth(220).expandX().widget();
        var status = list.add(theme.label(captureStatus())).widget();
        var buttons = list.add(theme.horizontalList()).widget();
        buttons.add(theme.button("Copy report")).widget().action = () -> {
            mc.keyboardHandler.setClipboard(report(expected.get(), observed.get()));
            status.set("Report copied. Review it before sharing.");
        };
        buttons.add(theme.button("Clear capture")).widget().action = () -> {
            packets.clear();
            samples.clear();
            errors.clear();
            startedAt = isActive() ? System.currentTimeMillis() : 0;
            connections = trackedConnection == null ? 0 : 1;
            ticksUntilSample = 0;
            status.set("Capture cleared.");
        };
        list.add(theme.button("Copy latest crash report")).widget().action = () -> {
            try {
                var crash = TroubleshootingCrashReports.newest(mc.gameDirectory.toPath());
                if (crash == null) {
                    status.set("No local crash report found.");
                    return;
                }
                String prefix = "Minecraft crash report (review before sharing)\n";
                if (crash.partialSelection()) prefix += "Selection was limited; a newer report may exist.\n";
                String suffix = crash.truncated() ? "\n[Report truncated at 64 KiB.]\n" : "";
                mc.keyboardHandler.setClipboard(prefix + crash.text() + suffix);
                status.set("Crash report copied. Review it before sharing.");
            } catch (IOException | DirectoryIteratorException | SecurityException error) {
                status.set("Could not read a local crash report.");
            }
        };
        return list;
    }

    private String captureStatus() {
        if (!isActive()) return startedAt == 0 ? "Capture is off." : "Capture stopped; the report is still available.";
        return errors.snapshot().attached() ? "Capture is running." : "Packet and sample capture is running; error capture is unavailable.";
    }

    private String report(String expected, String observed) {
        StringBuilder out = new StringBuilder("Pastagamer08 troubleshooting report\n");
        out.append("Expected: ").append(note(expected)).append('\n');
        out.append("Observed: ").append(note(observed)).append('\n');
        out.append("Minecraft: ").append(SharedConstants.getCurrentVersion().name())
            .append(" | Client: ").append(MeteorClient.VERSION).append('\n');
        // Runtime.Version exposes numeric components, so a four-part version is not mistaken for an IP address.
        String javaVersion = String.join(".", Runtime.version().version().stream().map(String::valueOf).toList());
        out.append("Java: ").append(javaVersion)
            .append(" | OS: ").append(TroubleshootingErrors.clean(System.getProperty("os.name", "unknown")))
            .append(" ").append(TroubleshootingErrors.clean(System.getProperty("os.arch", "unknown"))).append('\n');
        out.append("Capture: ").append(captureStatus());
        if (startedAt != 0) out.append(" | started ").append(Instant.ofEpochMilli(startedAt));
        out.append(" | play connections observed: ").append(connections).append('\n');
        out.append("Current world: ").append(mc.level == null ? "none" : mc.isLocalServer() ? "singleplayer" : "multiplayer").append('\n');
        appendMods(out);
        appendModules(out);
        appendSamples(out);
        appendPackets(out);
        appendErrors(out);
        KillAura aura = Modules.get().get(KillAura.class);
        if (aura != null) aura.appendTroubleshootingReport(out);
        AutoClicker clicker = Modules.get().get(AutoClicker.class);
        if (clicker != null) clicker.appendTroubleshootingReport(out);
        StorageESP storage = Modules.get().get(StorageESP.class);
        if (storage != null) storage.appendTroubleshootingReport(out);
        ChunkInsights chunks = Modules.get().get(ChunkInsights.class);
        if (chunks != null) chunks.appendTroubleshootingReport(out);
        AutoTunneler tunneler = Modules.get().get(AutoTunneler.class);
        if (tunneler != null) tunneler.appendTroubleshootingReport(out);
        return out.toString();
    }

    private static String note(String text) {
        String cleaned = TroubleshootingErrors.clean(text);
        return cleaned.isEmpty() ? "not provided" : cleaned;
    }

    private void appendMods(StringBuilder out) {
        var mods = FabricLoader.getInstance().getAllMods().stream()
            .map(mod -> TroubleshootingErrors.clean(mod.getMetadata().getId() + " " + mod.getMetadata().getVersion().getFriendlyString()))
            .sorted().toList();
        out.append("\nLoaded mods: ").append(mods.size()).append('\n');
        for (int i = 0; i < Math.min(MOD_LIMIT, mods.size()); i++) out.append("- ").append(mods.get(i)).append('\n');
        if (mods.size() > MOD_LIMIT) out.append("- ").append(mods.size() - MOD_LIMIT).append(" more omitted\n");
    }

    private void appendModules(StringBuilder out) {
        var active = Modules.get().getActive().stream().map(module -> TroubleshootingErrors.clean(module.name)).sorted().toList();
        out.append("\nActive modules at copy time: ").append(active.size()).append('\n');
        for (int i = 0; i < Math.min(ACTIVE_MODULE_LIMIT, active.size()); i++) out.append("- ").append(active.get(i)).append('\n');
        if (active.size() > ACTIVE_MODULE_LIMIT) out.append("- ").append(active.size() - ACTIVE_MODULE_LIMIT).append(" more omitted\n");
    }

    private void appendSamples(StringBuilder out) {
        var history = samples.snapshot();
        out.append("\nRecent samples (roughly once per 20 client ticks; ping is server-reported): ").append(history.size()).append('\n');
        for (var sample : history) {
            out.append("- ").append(Instant.ofEpochMilli(sample.timeMillis())).append(" | FPS ").append(sample.fps())
                .append(" | ping ").append(sample.reportedPing() < 0 ? "unavailable" : sample.reportedPing() + " ms")
                .append(" | estimated TPS ").append(Double.isFinite(sample.observedTps())
                    ? String.format(Locale.ROOT, "%.1f", sample.observedTps()) : "unavailable")
                .append(" | JVM heap used ").append(sample.usedBytes() / (1024 * 1024)).append(" MiB")
                .append(" | Kill Aura ").append(sample.auraStatus())
                .append(" | Auto Clicker ").append(sample.clickerStatus()).append('\n');
        }
    }

    private void appendPackets(StringBuilder out) {
        out.append("\nPacket observations (no payloads; counts do not confirm server receipt):\n");
        out.append("Incoming is before handling; attempts are before cancellation; dispatch is after the send call.\n");
        out.append("Hooks can miss canceled or silently sent packets and do not measure delivery.\n");
        for (var direction : TroubleshootingPackets.Direction.values()) {
            var summary = packets.snapshot(direction);
            out.append(direction).append(":\n");
            for (var count : summary.types()) out.append("- ").append(count.type()).append(": ").append(count.count()).append('\n');
            if (summary.other() > 0) out.append("- other types after limit: ").append(summary.other()).append('\n');
        }
        var timeline = packets.timeline();
        out.append("Selected packet callback timeline (no payloads; position updates may be teleports, and interactions may not be attacks): ")
            .append(timeline.events().size());
        if (timeline.omitted() > 0) out.append(" | older callbacks omitted: ").append(timeline.omitted());
        out.append('\n');
        for (var event : timeline.events()) out.append("- ").append(Instant.ofEpochMilli(event.timeMillis()))
            .append(' ').append(event.direction()).append(' ').append(event.type()).append('\n');
    }

    private void appendErrors(StringBuilder out) {
        var snapshot = errors.snapshot();
        out.append("\nRecent warning/error excerpts seen by the root logger after capture started: ").append(snapshot.entries().size());
        if (snapshot.omitted() > 0) out.append(" (older entries omitted: ").append(snapshot.omitted()).append(')');
        if (isActive() && !snapshot.attached()) out.append(" (capture unavailable)");
        out.append('\n');
        for (var entry : snapshot.entries()) {
            out.append("- ").append(Instant.ofEpochMilli(entry.timeMillis())).append(" ").append(entry.level())
                .append(" ").append(entry.logger()).append(": ").append(entry.message()).append('\n');
            if (!entry.exception().isEmpty()) out.append("  ").append(entry.exception()).append('\n');
            for (String frame : entry.frames()) out.append("  at ").append(frame).append('\n');
        }
    }
}
