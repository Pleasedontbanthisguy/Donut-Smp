/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.misc;

import meteordevelopment.meteorclient.events.entity.EntityAddedEvent;
import meteordevelopment.meteorclient.events.entity.EntityRemovedEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.ServerBreakProgressEvent;
import meteordevelopment.meteorclient.events.packets.ServerUntrackedEntityEvent;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.containers.WVerticalList;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.waypoints.Waypoint;
import meteordevelopment.meteorclient.systems.waypoints.Waypoints;
import meteordevelopment.meteorclient.utils.entity.fakeplayer.FakePlayerEntity;
import meteordevelopment.meteorclient.utils.player.PlayerUtils;
import meteordevelopment.meteorclient.utils.render.WorldMarkerHudSpace;
import meteordevelopment.meteorclient.utils.render.WorldMarkerLabel;
import meteordevelopment.meteorclient.utils.render.WorldMarkerLabelLayout;
import meteordevelopment.meteorclient.utils.render.RenderUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.waypoints.TrackedWaypoint;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Finds identities and locations only when they have been supplied to this client. */
public final class PlayerFinder extends Module {
    private final PlayerFinderHistory history = new PlayerFinderHistory();
    private final UnknownBreakReports unknownBreaks = new UnknownBreakReports();
    private final BreakReportTrails breakTrails = new BreakReportTrails();
    private final UntrackedEntityPositions untrackedPositions = new UntrackedEntityPositions();
    private final SettingGroup general = settings.getDefaultGroup();
    private final SettingGroup display = settings.createGroup("Display");

    private final Setting<String> query = general.add(new StringSetting.Builder()
        .name("search").description("Filter received names or UUIDs. Refresh the list after changing.")
        .defaultValue("").wide().build());
    private final Setting<Boolean> locatorReports = general.add(new BoolSetting.Builder()
        .name("server-locator-reports")
        .description("Include UUID-based position, chunk, or bearing reports supplied by the server's locator system.")
        .defaultValue(true).build());
    private final Setting<Boolean> unknownBreakReports = general.add(new BoolSetting.Builder()
        .name("unknown-break-reports")
        .description("Show break reports whose actor is not tracked. The actor may not be a player.")
        .defaultValue(true).onChanged(enabled -> {
            if (!enabled) {
                unknownBreaks.clear();
                breakTrails.clear();
            }
        }).build());
    private final Setting<Integer> unknownSeconds = general.add(new IntSetting.Builder()
        .name("unknown-report-seconds").description("How long to retain an unresolved break report.")
        .defaultValue(20).range(1, 120).sliderRange(1, 60).visible(unknownBreakReports::get).build());
    private final Setting<Boolean> untrackedReports = general.add(new BoolSetting.Builder()
        .name("untracked-position-reports")
        .description("Record absolute sync and teleport positions for entity IDs the client is not tracking. The entity may not be a player.")
        .defaultValue(true).onChanged(enabled -> { if (!enabled) untrackedPositions.clear(); }).build());
    private final Setting<Integer> untrackedSeconds = general.add(new IntSetting.Builder()
        .name("untracked-position-seconds").description("How long to retain an unidentified entity position report.")
        .defaultValue(20).range(1, 120).sliderRange(1, 60).visible(untrackedReports::get).build());
    private final Setting<Boolean> remember = general.add(new BoolSetting.Builder()
        .name("remember-last-seen").description("Retain recent tracked positions for this world session.")
        .defaultValue(true).onChanged(enabled -> { if (!enabled) history.clear(); }).build());
    private final Setting<Integer> lifetime = general.add(new IntSetting.Builder()
        .name("last-seen-seconds").description("How long a tracked position remains in session history.")
        .defaultValue(300).range(1, 3600).sliderRange(10, 900).visible(remember::get).build());
    private final Setting<Integer> capacity = general.add(new IntSetting.Builder()
        .name("history-capacity").description("Maximum remembered player identities; older observations are evicted.")
        .defaultValue(1024).range(32, 8192).sliderRange(32, 2048).visible(remember::get).build());
    private final Setting<Integer> resultLimit = general.add(new IntSetting.Builder()
        .name("result-limit").description("Maximum matching identities to show; the total and truncation are displayed.")
        .defaultValue(256).range(16, 4096).sliderRange(16, 1024).build());
    private final Setting<Boolean> trackedMarkers = display.add(new BoolSetting.Builder()
        .name("tracked-markers").description("Mark matching player entities currently tracked by the client.")
        .defaultValue(true).build());
    private final Setting<Boolean> historyMarkers = display.add(new BoolSetting.Builder()
        .name("last-seen-markers").description("Mark historical positions after a player is no longer tracked.")
        .defaultValue(false).visible(remember::get).build());
    private final Setting<Boolean> tracers = display.add(new BoolSetting.Builder()
        .name("tracers").description("Draw lines to tracked or explicitly enabled last-seen markers.")
        .defaultValue(false).build());
    private final Setting<Boolean> unknownMarkers = display.add(new BoolSetting.Builder()
        .name("unknown-break-markers")
        .description("Mark reported block positions for unknown break actors; this is not the actor's position.")
        .defaultValue(true).visible(unknownBreakReports::get).build());
    private final Setting<Boolean> unknownTrails = display.add(new BoolSetting.Builder()
        .name("unknown-break-trails")
        .description("Connect recent block reports with the same unresolved actor ID. IDs can be reused.")
        .defaultValue(true).visible(unknownBreakReports::get).build());
    private final Setting<Boolean> untrackedMarkers = display.add(new BoolSetting.Builder()
        .name("untracked-position-markers").description("Mark received positions for unidentified entity IDs.")
        .defaultValue(true).visible(untrackedReports::get).build());
    private final Setting<Boolean> labels = display.add(new BoolSetting.Builder()
        .name("labels").description("Label tracked and historical markers with their source.")
        .defaultValue(true).build());
    private final Setting<Integer> markerLimit = display.add(new IntSetting.Builder()
        .name("marker-limit").description("Maximum number of matching player markers to draw.")
        .defaultValue(32).range(1, 128).sliderRange(1, 64).build());
    private final Setting<SettingColor> trackedColor = display.add(new ColorSetting.Builder()
        .name("tracked-color").description("Color for currently tracked player markers.")
        .defaultValue(new SettingColor(95, 230, 190, 230)).build());
    private final Setting<SettingColor> historyColor = display.add(new ColorSetting.Builder()
        .name("last-seen-color").description("Color for historical player markers.")
        .defaultValue(new SettingColor(255, 185, 80, 210)).visible(remember::get).build());
    private final Setting<SettingColor> unknownColor = display.add(new ColorSetting.Builder()
        .name("unknown-break-color").description("Color for reported block positions from unknown actors.")
        .defaultValue(new SettingColor(255, 185, 80, 210)).visible(unknownBreakReports::get).build());
    private final Setting<SettingColor> untrackedColor = display.add(new ColorSetting.Builder()
        .name("untracked-position-color").description("Color for unidentified entity position reports.")
        .defaultValue(new SettingColor(255, 110, 160, 220)).visible(untrackedReports::get).build());

    private final WorldMarkerLabelLayout labelLayout = new WorldMarkerLabelLayout();
    private final Vector3d labelPosition = new Vector3d();
    private ClientLevel level;
    private ClientPacketListener connection;
    private PlayerFinderIndex.Result result = new PlayerFinderIndex.Result(List.of(), 0);
    private int ticks;

    public PlayerFinder() {
        super(Categories.Misc, "player-finder", "Searches received player identities, tracked positions, and available server locator reports.");
    }

    @Override public void onActivate() { clear(); }
    @Override public void onDeactivate() { clear(); }
    @EventHandler private void onLeave(GameLeftEvent event) { clear(); }

    private void clear() {
        history.clear();
        unknownBreaks.clear();
        breakTrails.clear();
        untrackedPositions.clear();
        labelLayout.clear();
        result = new PlayerFinderIndex.Result(List.of(), 0);
        level = null;
        connection = null;
        ticks = 0;
    }

    private boolean syncWorld() {
        if (mc.level == null || mc.player == null || mc.getConnection() == null) {
            clear();
            return false;
        }
        if (level != mc.level || connection != mc.getConnection()) {
            clear();
            level = mc.level;
            connection = mc.getConnection();
        }
        return true;
    }

    private static long now() { return System.nanoTime() / 1_000_000L; }

    public boolean wantsUnknownBreakReports() { return isActive() && unknownBreakReports.get(); }
    public boolean wantsUntrackedPositions() { return isActive() && untrackedReports.get(); }
    public boolean wantsUntrackedLifecycle() { return wantsUntrackedPositions() && untrackedPositions.size() > 0; }

    private boolean watched(Entity entity) {
        return entity instanceof Player && entity != mc.player && !(entity instanceof FakePlayerEntity) && entity.level() == level;
    }

    private void remember(Player player) {
        if (!remember.get()) return;
        history.observe(new PlayerFinderHistory.Sighting(player.getUUID(), player.getGameProfile().name(), player.blockPosition(), now()), capacity.get());
    }

    @EventHandler
    private void onEntityAdded(EntityAddedEvent event) {
        if (!syncWorld() || event.entity == null || event.entity.level() != level) return;
        unknownBreaks.resolve(event.entity.getId());
        breakTrails.resolve(event.entity.getId());
        untrackedPositions.resolve(event.entity.getId());
        if (watched(event.entity)) remember((Player) event.entity);
    }

    @EventHandler
    private void onEntityRemoved(EntityRemovedEvent event) {
        if (syncWorld() && watched(event.entity)) remember((Player) event.entity);
    }

    @EventHandler
    private void onBreakReport(ServerBreakProgressEvent event) {
        if (!wantsUnknownBreakReports() || !syncWorld()) return;
        var packet = event.packet();
        if (packet.getId() == mc.player.getId()) {
            unknownBreaks.resolve(packet.getId());
            breakTrails.resolve(packet.getId());
            return;
        }
        BlockPos block = packet.getPos();
        boolean unloaded = !level.getChunkSource().hasChunk(block.getX() >> 4, block.getZ() >> 4);
        boolean unresolved = level.getEntity(packet.getId()) == null;
        long time = now();
        unknownBreaks.observe(packet.getId(), block, packet.getProgress(), unresolved, unloaded, time);
        breakTrails.observe(packet.getId(), block, packet.getProgress(), unresolved, time);
    }

    @EventHandler
    private void onUntrackedEntity(ServerUntrackedEntityEvent event) {
        if (!wantsUntrackedPositions() || !syncWorld()) return;
        long time = now();
        untrackedPositions.expire(time, untrackedSeconds.get() * 1000L);
        boolean untracked = switch (event.packet()) {
            case ClientboundEntityPositionSyncPacket packet -> packet.id() != mc.player.getId() && level.getEntity(packet.id()) == null;
            case ClientboundTeleportEntityPacket packet -> packet.id() != mc.player.getId() && level.getEntity(packet.id()) == null;
            default -> true;
        };
        untrackedPositions.accept(event.packet(), untracked, time);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!syncWorld()) return;
        unknownBreaks.expire(now(), unknownSeconds.get() * 1000L);
        breakTrails.expire(now(), unknownSeconds.get() * 1000L);
        untrackedPositions.expire(now(), untrackedSeconds.get() * 1000L);
        for (var report : unknownBreaks.newestFirst()) {
            if (level.getEntity(report.actorId()) != null) unknownBreaks.resolve(report.actorId());
        }
        for (var trail : breakTrails.newestFirst()) {
            if (level.getEntity(trail.actorId()) != null) breakTrails.resolve(trail.actorId());
        }
        for (var report : untrackedPositions.newestFirst()) {
            if (level.getEntity(report.id()) != null) untrackedPositions.resolve(report.id());
        }
        if (remember.get()) {
            history.trim(capacity.get());
            history.expire(now(), lifetime.get() * 1000L);
        }
        if (ticks-- <= 0) {
            ticks = 19;
            refresh(true);
        }
    }

    private void refresh(boolean samplePlayers) {
        if (level == null || level != mc.level || connection != mc.getConnection() || mc.player == null) {
            result = new PlayerFinderIndex.Result(List.of(), 0);
            return;
        }
        if (remember.get()) history.expire(now(), lifetime.get() * 1000L);
        Set<UUID> listedIds = new HashSet<>();
        for (var info : connection.getListedOnlinePlayers()) listedIds.add(info.getProfile().id());
        List<PlayerFinderIndex.Profile> profiles = new ArrayList<>();
        for (var info : connection.getOnlinePlayers()) {
            var profile = info.getProfile();
            profiles.add(new PlayerFinderIndex.Profile(profile.id(), profile.name(), listedIds.contains(profile.id())));
        }
        List<PlayerFinderIndex.Tracked> tracked = new ArrayList<>();
        for (Player player : level.players()) {
            if (!watched(player) || player.isRemoved()) continue;
            tracked.add(new PlayerFinderIndex.Tracked(player.getUUID(), player.getGameProfile().name(), player.blockPosition()));
            if (samplePlayers) remember(player);
        }
        List<PlayerFinderIndex.Locator> locators = new ArrayList<>();
        if (locatorReports.get()) {
            connection.getWaypointManager().forEachWaypoint(mc.player, waypoint -> addLocator(locators, waypoint));
        }
        result = PlayerFinderIndex.build(profiles, tracked, locators, remember.get() ? history.snapshot() : List.of(),
            mc.player.getUUID(), query.get(), resultLimit.get());
    }

    private static void addLocator(List<PlayerFinderIndex.Locator> locators, TrackedWaypoint waypoint) {
        UUID id = waypoint.id().map(uuid -> uuid, ignored -> null);
        if (id == null) return;
        if (waypoint instanceof TrackedWaypoint.Vec3iWaypoint point) {
            var pos = point.vector;
            locators.add(new PlayerFinderIndex.Locator(id, PlayerFinderIndex.LocatorKind.Position,
                new BlockPos(pos.getX(), pos.getY(), pos.getZ()), null, 0));
        } else if (waypoint instanceof TrackedWaypoint.ChunkWaypoint area) {
            locators.add(new PlayerFinderIndex.Locator(id, PlayerFinderIndex.LocatorKind.Chunk, null, area.chunkPos, 0));
        } else if (waypoint instanceof TrackedWaypoint.AzimuthWaypoint bearing && Float.isFinite(bearing.angle)) {
            double degrees = Math.floorMod(Math.round(Math.toDegrees(bearing.angle) + 180), 360);
            locators.add(new PlayerFinderIndex.Locator(id, PlayerFinderIndex.LocatorKind.Bearing, null, null, degrees));
        }
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (level == null || level != mc.level || mc.player == null) return;
        int drawn = 0;
        for (var row : result.rows()) {
            BlockPos pos = markerPosition(row);
            if (pos == null) continue;
            SettingColor color = row.tracked() != null ? trackedColor.get() : historyColor.get();
            double x = pos.getX() + 0.5, y = pos.getY() + 0.15, z = pos.getZ() + 0.5;
            event.renderer.line(x - 0.35, y, z, x + 0.35, y, z, color);
            event.renderer.line(x, y, z - 0.35, x, y, z + 0.35, color);
            event.renderer.line(x, y, z, x, y + 1.5, z, color);
            if (tracers.get() && RenderUtils.center != null) {
                event.renderer.line(RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z, x, y + 1, z, color);
            }
            if (++drawn >= markerLimit.get()) break;
        }
        if (unknownBreakReports.get() && unknownMarkers.get()) {
            int count = 0;
            long time = now();
            for (var report : unknownBreaks.newestFirst()) {
                if (!currentUnknown(report, time)) continue;
                BlockPos pos = report.block();
                double x = pos.getX() + 0.5, y = pos.getY() + 0.5, z = pos.getZ() + 0.5;
                event.renderer.line(x - 0.4, y, z, x + 0.4, y, z, unknownColor.get());
                event.renderer.line(x, y, z - 0.4, x, y, z + 0.4, unknownColor.get());
                if (tracers.get() && RenderUtils.center != null) {
                    event.renderer.line(RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z, x, y, z, unknownColor.get());
                }
                if (++count >= markerLimit.get()) break;
            }
        }
        if (unknownBreakReports.get() && unknownTrails.get()) {
            long time = now();
            int drawnTrails = 0;
            for (var trail : breakTrails.newestFirst()) {
                if (level.getEntity(trail.actorId()) != null) continue;
                BreakReportTrails.Point previous = null;
                boolean hasSegment = false;
                for (var point : trail.points()) {
                    if (BreakReportTrails.expired(point, time, unknownSeconds.get() * 1000L)) continue;
                    if (previous != null && BreakReportTrails.connected(previous, point)) {
                        var a = previous.block();
                        var b = point.block();
                        event.renderer.line(a.getX() + 0.5, a.getY() + 0.5, a.getZ() + 0.5,
                            b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5, unknownColor.get());
                        hasSegment = true;
                    }
                    previous = point;
                }
                if (hasSegment && ++drawnTrails >= markerLimit.get()) break;
            }
        }
        if (untrackedReports.get() && untrackedMarkers.get()) {
            int count = 0;
            long time = now();
            for (var report : untrackedPositions.newestFirst()) {
                if (!currentUntracked(report, time)) continue;
                Vec3 pos = report.pos();
                event.renderer.line(pos.x - 0.35, pos.y, pos.z, pos.x + 0.35, pos.y, pos.z, untrackedColor.get());
                event.renderer.line(pos.x, pos.y, pos.z - 0.35, pos.x, pos.y, pos.z + 0.35, untrackedColor.get());
                event.renderer.line(pos.x, pos.y, pos.z, pos.x, pos.y + 1.0, pos.z, untrackedColor.get());
                if (tracers.get() && RenderUtils.center != null) {
                    event.renderer.line(RenderUtils.center.x, RenderUtils.center.y, RenderUtils.center.z,
                        pos.x, pos.y, pos.z, untrackedColor.get());
                }
                if (++count >= markerLimit.get()) break;
            }
        }
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (!labels.get() || level == null || level != mc.level || mc.player == null) return;
        labelLayout.clear();
        WorldMarkerHudSpace.reserve(labelLayout, event.graphics);
        int drawn = 0;
        for (var row : result.rows()) {
            BlockPos pos = markerPosition(row);
            if (pos == null) continue;
            boolean live = row.tracked() != null;
            String name = row.name() + (live ? " · tracked" : " · last seen " + age(now(), row.lastSeen().time()) + " ago");
            labelPosition.set(pos.getX() + 0.5, pos.getY() + 2.0, pos.getZ() + 0.5);
            WorldMarkerLabel.drawCondensed(event.graphics, labelPosition, name, live ? trackedColor.get() : historyColor.get(), labelLayout);
            if (++drawn >= markerLimit.get()) break;
        }
        if (unknownBreakReports.get() && unknownMarkers.get()) {
            int count = 0;
            long time = now();
            for (var report : unknownBreaks.newestFirst()) {
                if (!currentUnknown(report, time)) continue;
                BlockPos pos = report.block();
                labelPosition.set(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5);
                String text = "Unknown breaker #" + report.actorId() + " · block report · " + age(time, report.time()) + " ago";
                WorldMarkerLabel.drawCondensed(event.graphics, labelPosition, text, unknownColor.get(), labelLayout);
                if (++count >= markerLimit.get()) break;
            }
        }
        if (untrackedReports.get() && untrackedMarkers.get()) {
            int count = 0;
            long time = now();
            for (var report : untrackedPositions.newestFirst()) {
                if (!currentUntracked(report, time)) continue;
                Vec3 pos = report.pos();
                labelPosition.set(pos.x, pos.y + 1.2, pos.z);
                String text = "Untracked entity #" + report.id() + " · " + report.source().label + " · " + age(time, report.time()) + " ago";
                WorldMarkerLabel.drawCondensed(event.graphics, labelPosition, text, untrackedColor.get(), labelLayout);
                if (++count >= markerLimit.get()) break;
            }
        }
    }

    private boolean currentUntracked(UntrackedEntityPositions.Report report, long time) {
        long elapsed = time - report.time();
        return untrackedReports.get() && elapsed >= 0 && elapsed < untrackedSeconds.get() * 1000L
            && level.getEntity(report.id()) == null && untrackedPositions.contains(report);
    }

    private boolean currentUnknown(UnknownBreakReports.Report report, long time) {
        long elapsed = time - report.time();
        return elapsed >= 0 && elapsed < unknownSeconds.get() * 1000L && level.getEntity(report.actorId()) == null;
    }

    private BlockPos markerPosition(PlayerFinderIndex.Row row) {
        if (row.tracked() != null && trackedMarkers.get()) {
            Entity entity = level.getEntity(row.id());
            if (watched(entity) && !entity.isRemoved()) return entity.blockPosition();
            return null;
        }
        if (row.tracked() == null && historyMarkers.get() && remember.get() && row.lastSeen() != null) {
            long elapsed = now() - row.lastSeen().time();
            if (elapsed >= 0 && elapsed < lifetime.get() * 1000L) return row.lastSeen().pos();
        }
        return null;
    }

    @Override
    public WWidget getWidget(GuiTheme theme) {
        WVerticalList list = theme.verticalList();
        list.add(theme.label("Locations appear only when sent or previously observed in this world."));
        int[] page = { 0 };
        WTable table = list.add(theme.table()).widget();
        WTable unknownTable = list.add(theme.table()).widget();
        WTable untrackedTable = list.add(theme.table()).widget();
        var controls = list.add(theme.horizontalList()).widget();
        controls.add(theme.button("Previous")).widget().action = () -> {
            page[0] = Math.max(0, page[0] - 1);
            fillRows(theme, table, page);
        };
        controls.add(theme.button("Next")).widget().action = () -> {
            page[0]++;
            fillRows(theme, table, page);
        };
        controls.add(theme.button("Refresh")).widget().action = () -> {
            fillRows(theme, table, page);
            fillUnknown(theme, unknownTable);
            fillUntracked(theme, untrackedTable);
        };
        list.add(theme.button("Clear last-seen history")).widget().action = () -> {
            if (isActive() && level != null && level == mc.level) history.clear();
            page[0] = 0;
            fillRows(theme, table, page);
        };
        fillRows(theme, table, page);
        fillUnknown(theme, unknownTable);
        fillUntracked(theme, untrackedTable);
        return list;
    }

    private void fillUntracked(GuiTheme theme, WTable table) {
        table.clear();
        if (!isActive() || level == null || level != mc.level || !untrackedReports.get()) return;
        long time = now();
        untrackedPositions.expire(time, untrackedSeconds.get() * 1000L);
        table.add(theme.label("Untracked entity position reports: " + untrackedPositions.size() + " · evicted " + untrackedPositions.evicted()));
        table.row();
        table.add(theme.label("Entity type and identity are unknown; reports may be stale or use reused IDs."));
        table.row();
        ClientLevel menuLevel = level;
        ClientPacketListener menuConnection = connection;
        int shown = 0;
        for (var report : untrackedPositions.newestFirst()) {
            if (!currentUntracked(report, time)) continue;
            Vec3 pos = report.pos();
            String coords = String.format(Locale.ROOT, "%.1f, %.1f, %.1f", pos.x, pos.y, pos.z);
            table.add(theme.label("Entity #" + report.id() + " · " + report.source().label + " · " + coords + " · " + age(time, report.time()) + " ago"));
            table.row();
            if (hasRecentBreakId(report.id(), time)) {
                table.add(theme.label("Same ID as a recent break report; IDs can be reused."));
                table.row();
            }
            table.add(theme.button("Copy entity report")).widget().action = () -> copyUntracked(menuLevel, menuConnection, report);
            table.row();
            if (++shown >= 8) break;
        }
        if (untrackedPositions.size() > shown) {
            table.add(theme.label("Showing up to 8 recent unresolved reports."));
            table.row();
        }
    }

    private boolean hasRecentBreakId(int id, long time) {
        if (!unknownBreakReports.get()) return false;
        for (var report : unknownBreaks.newestFirst()) {
            if (report.actorId() == id && currentUnknown(report, time)) return true;
        }
        return false;
    }

    private void copyUntracked(ClientLevel menuLevel, ClientPacketListener menuConnection, UntrackedEntityPositions.Report report) {
        if (!isActive() || menuLevel == null || menuLevel != level || menuLevel != mc.level || menuConnection == null
            || menuConnection != connection || menuConnection != mc.getConnection() || !currentUntracked(report, now())) {
            warning("That entity report changed or expired; refresh the list.");
            return;
        }
        Vec3 pos = report.pos();
        mc.keyboardHandler.setClipboard("X " + pos.x + " Y " + pos.y + " Z " + pos.z
            + " (" + menuLevel.dimension().identifier() + ") - unidentified entity #" + report.id() + " " + report.source().label + " report");
        info("Copied the unidentified entity position report.");
    }

    private void fillUnknown(GuiTheme theme, WTable table) {
        table.clear();
        if (!isActive() || level == null || level != mc.level || !unknownBreakReports.get()) return;
        unknownBreaks.expire(now(), unknownSeconds.get() * 1000L);
        table.add(theme.label("Unknown break actors: " + unknownBreaks.size() + " · evicted " + unknownBreaks.evicted()));
        table.row();
        table.add(theme.label("These are block reports; the actor may not be a player."));
        table.row();
        ClientLevel menuLevel = level;
        ClientPacketListener menuConnection = connection;
        int shown = 0;
        for (var report : unknownBreaks.newestFirst()) {
            if (!currentUnknown(report, now())) continue;
            table.add(theme.label("Actor #" + report.actorId() + " · block " + report.block().toShortString()
                + " · " + age(now(), report.time()) + " ago" + (report.unloaded() ? " · chunk not loaded" : "")));
            table.row();
            table.add(theme.button("Copy reported block")).widget().action = () -> copyUnknown(menuLevel, menuConnection, report);
            table.row();
            if (++shown >= 8) break;
        }
        if (unknownBreaks.size() > shown) {
            table.add(theme.label("Showing up to 8 recent unresolved reports."));
            table.row();
        }
        breakTrails.expire(now(), unknownSeconds.get() * 1000L);
        table.add(theme.label("Recent block sequences by unknown actor ID · evicted " + breakTrails.evictedActors()));
        table.row();
        table.add(theme.label("IDs can be reused; reported blocks are not actor positions."));
        table.row();
        int shownTrails = 0;
        for (var trail : breakTrails.newestFirst()) {
            if (level.getEntity(trail.actorId()) != null) continue;
            var points = trail.points();
            if (points.size() < 2) continue;
            var latest = points.getLast();
            table.add(theme.label("ID #" + trail.actorId() + " · " + points.size() + " block reports · "
                + trail.chunks() + " chunks · latest " + latest.block().toShortString() + " · " + age(now(), latest.time()) + " ago"));
            table.row();
            table.add(theme.button("Copy latest reported block")).widget().action = () -> copyTrail(menuLevel, menuConnection, trail);
            table.row();
            if (++shownTrails >= 8) break;
        }
    }

    private void copyTrail(ClientLevel menuLevel, ClientPacketListener menuConnection, BreakReportTrails.Trail selected) {
        if (!isActive() || menuLevel == null || menuLevel != level || menuLevel != mc.level || menuConnection == null
            || menuConnection != connection || menuConnection != mc.getConnection() || !unknownBreakReports.get()
            || level.getEntity(selected.actorId()) != null) {
            warning("That report sequence is no longer available; refresh the list.");
            return;
        }
        var latest = selected.points().getLast();
        boolean current = !BreakReportTrails.expired(latest, now(), unknownSeconds.get() * 1000L)
            && breakTrails.newestFirst().stream().anyMatch(trail -> trail.actorId() == selected.actorId()
                && trail.points().getLast().equals(latest));
        if (!current) {
            warning("That report sequence changed or expired; refresh the list.");
            return;
        }
        var pos = latest.block();
        mc.keyboardHandler.setClipboard("X " + pos.getX() + " Y " + pos.getY() + " Z " + pos.getZ()
            + " (" + menuLevel.dimension().identifier() + ") - reported block, unknown actor ID #" + selected.actorId());
        info("Copied the latest reported block position.");
    }

    private void copyUnknown(ClientLevel menuLevel, ClientPacketListener menuConnection, UnknownBreakReports.Report report) {
        if (!isActive() || menuLevel == null || menuLevel != level || menuLevel != mc.level || menuConnection == null
            || menuConnection != connection || menuConnection != mc.getConnection() || !unknownBreakReports.get()
            || !unknownBreaks.contains(report) || !currentUnknown(report, now())) {
            warning("That break report changed or expired; refresh the list.");
            return;
        }
        BlockPos pos = report.block();
        mc.keyboardHandler.setClipboard("X " + pos.getX() + " Y " + pos.getY() + " Z " + pos.getZ()
            + " (" + menuLevel.dimension().identifier() + ") - reported block, unknown actor");
        info("Copied the reported block position.");
    }

    private void fillRows(GuiTheme theme, WTable table, int[] page) {
        table.clear();
        if (!isActive() || !syncWorld()) {
            page[0] = 0;
            table.add(theme.label("Enable Player Finder in a world."));
            return;
        }
        refresh(false);
        int pages = Math.max(1, (result.rows().size() + 5) / 6);
        page[0] = Math.clamp(page[0], 0, pages - 1);
        table.add(theme.label(result.total() + " matches" + (result.truncated() ? " · results limited" : "")
            + " · page " + (page[0] + 1) + "/" + pages + " · history evicted " + history.evicted()));
        table.row();
        if (result.rows().isEmpty()) {
            table.add(theme.label("No matching received identities."));
            return;
        }
        ClientLevel menuLevel = level;
        ClientPacketListener menuConnection = connection;
        int start = page[0] * 6;
        for (var row : result.rows().subList(start, Math.min(start + 6, result.rows().size()))) {
            table.add(theme.label(row.name() + " · " + row.id().toString().substring(0, 8)));
            table.row();
            table.add(theme.label(row.listed() ? "Listed by server" : row.profile() ? "Server profile received; not listed" : "No current server profile"));
            table.row();
            if (row.tracked() != null) {
                table.add(theme.label("Tracked position: " + row.tracked().toShortString()));
                table.row();
            } else if (row.lastSeen() != null) {
                table.add(theme.label("Last seen: " + row.lastSeen().pos().toShortString() + " · " + age(now(), row.lastSeen().time()) + " ago"));
                table.row();
            }
            if (row.locator() != null) {
                table.add(theme.label(locatorText(row.locator())));
                table.row();
            } else if (row.tracked() == null && row.lastSeen() == null) {
                table.add(theme.label("Location not received."));
                table.row();
            }
            var actions = table.add(theme.horizontalList()).widget();
            actions.add(theme.button("Copy ID")).widget().action = () -> copyId(menuLevel, menuConnection, row);
            if (row.locator() != null) actions.add(theme.button("Copy locator")).widget().action = () -> copyLocator(menuLevel, menuConnection, row);
            if (row.tracked() != null || row.lastSeen() != null) {
                actions.add(theme.button("Copy XYZ")).widget().action = () -> copyPosition(menuLevel, menuConnection, row);
                actions.add(theme.button("Save waypoint")).widget().action = () -> savePosition(menuLevel, menuConnection, row);
            }
            table.row();
        }
    }

    private static String locatorText(PlayerFinderIndex.Locator locator) {
        return switch (locator.kind()) {
            case Position -> "Server locator position: " + locator.position().toShortString() + " (dimension not supplied)";
            case Chunk -> "Server locator chunk: " + locator.chunk().x() + ", " + locator.chunk().z() + " (height not supplied)";
            case Bearing -> "Server locator bearing: " + Math.round(locator.bearing()) + "° (distance not supplied)";
        };
    }

    private PlayerFinderIndex.Row current(ClientLevel menuLevel, ClientPacketListener menuConnection, UUID id) {
        if (!isActive() || menuLevel == null || menuLevel != mc.level || menuLevel != level
            || menuConnection == null || menuConnection != mc.getConnection() || menuConnection != connection || mc.player == null) return null;
        refresh(false);
        for (var row : result.rows()) if (row.id().equals(id)) return row;
        return null;
    }

    private BlockPos currentPosition(ClientLevel menuLevel, ClientPacketListener menuConnection, PlayerFinderIndex.Row previous) {
        PlayerFinderIndex.Row current = current(menuLevel, menuConnection, previous.id());
        if (current == null) return null;
        if (previous.tracked() != null && previous.tracked().equals(current.tracked())) return current.tracked();
        if (previous.tracked() == null && current.tracked() == null && previous.lastSeen() != null
            && previous.lastSeen().equals(current.lastSeen())) return current.lastSeen().pos();
        return null;
    }

    private void copyId(ClientLevel menuLevel, ClientPacketListener menuConnection, PlayerFinderIndex.Row row) {
        if (current(menuLevel, menuConnection, row.id()) == null) {
            warning("That identity is no longer in the current results; refresh the list.");
            return;
        }
        mc.keyboardHandler.setClipboard(row.id().toString());
        info("Copied the received UUID.");
    }

    private void copyPosition(ClientLevel menuLevel, ClientPacketListener menuConnection, PlayerFinderIndex.Row row) {
        BlockPos pos = currentPosition(menuLevel, menuConnection, row);
        if (pos == null) {
            warning("That position changed or expired; refresh the list.");
            return;
        }
        String source = row.tracked() == null ? "last observed" : "tracked";
        mc.keyboardHandler.setClipboard("X " + pos.getX() + " Y " + pos.getY() + " Z " + pos.getZ()
            + " (" + menuLevel.dimension().identifier() + ") - " + source + " player position");
        info("Copied the %s position.", source);
    }

    private void copyLocator(ClientLevel menuLevel, ClientPacketListener menuConnection, PlayerFinderIndex.Row row) {
        PlayerFinderIndex.Row latest = current(menuLevel, menuConnection, row.id());
        if (latest == null || row.locator() == null || !row.locator().equals(latest.locator())) {
            warning("That locator report changed; refresh the list.");
            return;
        }
        mc.keyboardHandler.setClipboard(locatorText(row.locator()));
        info("Copied the server locator report.");
    }

    private void savePosition(ClientLevel menuLevel, ClientPacketListener menuConnection, PlayerFinderIndex.Row row) {
        BlockPos pos = currentPosition(menuLevel, menuConnection, row);
        if (pos == null) {
            warning("That position changed or expired; refresh the list.");
            return;
        }
        if (menuLevel.dimension() != Level.OVERWORLD && menuLevel.dimension() != Level.NETHER && menuLevel.dimension() != Level.END) {
            warning("This dimension is not supported by saved waypoints.");
            return;
        }
        var dimension = PlayerUtils.getDimension();
        String name = "Player observation - " + row.name();
        for (Waypoint waypoint : Waypoints.get()) {
            if (waypoint.dimension.get() == dimension && waypoint.pos.get().equals(pos) && waypoint.name.get().equals(name)) {
                info("This observation is already saved.");
                return;
            }
        }
        var waypoint = new Waypoint.Builder().name(name).pos(pos).icon("diamond").dimension(dimension).build();
        waypoint.opposite.set(false);
        Waypoints.get().add(waypoint);
        info("Saved the observed position at %s.", pos.toShortString());
    }

    private static String age(long now, long seen) {
        long elapsed = now < seen ? 0 : now - seen;
        if (elapsed < 0) elapsed = Long.MAX_VALUE;
        long seconds = elapsed / 1000;
        return seconds < 60 ? seconds + "s" : seconds / 60 + "m " + seconds % 60 + "s";
    }

    @Override
    public String getInfoString() { return result.total() + " matches"; }
}
