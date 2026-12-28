/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.ServerBlockActionEvent;
import meteordevelopment.meteorclient.events.packets.ServerBlockChangesEvent;
import meteordevelopment.meteorclient.events.packets.ServerBreakProgressEvent;
import meteordevelopment.meteorclient.events.packets.ServerLightUpdateEvent;
import meteordevelopment.meteorclient.events.packets.ServerParticleEvent;
import meteordevelopment.meteorclient.events.packets.ServerSignalEvent;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.containers.WVerticalList;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.waypoints.Waypoint;
import meteordevelopment.meteorclient.systems.waypoints.Waypoints;
import meteordevelopment.meteorclient.utils.player.PlayerUtils;
import meteordevelopment.meteorclient.utils.render.WorldMarkerHudSpace;
import meteordevelopment.meteorclient.utils.render.WorldMarkerLabel;
import meteordevelopment.meteorclient.utils.render.WorldMarkerLabelLayout;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.List;

/** Correlates recent client-visible reports; most reports do not identify their cause. */
public final class PlayerActivityScanner extends Module {
    private final SettingGroup sources = settings.getDefaultGroup();
    private final SettingGroup filters = settings.createGroup("Filters");
    private final SettingGroup display = settings.createGroup("Display");

    private final Setting<Boolean> blockUpdates = sources.add(new BoolSetting.Builder()
        .name("block-updates")
        .description("Record relevant block updates received from the server. Changes can have natural causes.")
        .defaultValue(true).build());
    private final Setting<Boolean> naturalChanges = sources.add(new BoolSetting.Builder()
        .name("include-natural-block-changes")
        .description("Include non-fluid changes to ordinary terrain. This can produce many environmental clues.")
        .defaultValue(false).visible(blockUpdates::get).build());
    private final Setting<Boolean> unloadedUpdates = sources.add(new BoolSetting.Builder()
        .name("unloaded-state-reports")
        .description("Record reported storage and fixture states outside loaded chunks; their previous state is unknown.")
        .defaultValue(true).visible(blockUpdates::get).build());
    private final Setting<Boolean> breakReports = sources.add(new BoolSetting.Builder()
        .name("break-reports")
        .description("Record break progress reported by the server, including reports with an unknown actor.")
        .defaultValue(true).build());
    private final Setting<Boolean> storageActions = sources.add(new BoolSetting.Builder()
        .name("storage-actions")
        .description("Record received storage lid actions. They do not identify an actor or reveal contents.")
        .defaultValue(true).build());
    private final Setting<Boolean> storageSounds = sources.add(new BoolSetting.Builder()
        .name("storage-sounds")
        .description("Record received chest, barrel, ender chest, and shulker sounds.")
        .defaultValue(true).build());
    private final Setting<Boolean> packetContext = sources.add(new BoolSetting.Builder()
        .name("packet-context")
        .description("Use received block particles and block light updates in loaded sections as supporting clues. They can have natural causes.")
        .defaultValue(false).onChanged(_ -> resetPacketContext()).build());
    private final Setting<Boolean> trackedPlayers = sources.add(new BoolSetting.Builder()
        .name("tracked-players")
        .description("Sample other player entities currently tracked by the client once per second.")
        .defaultValue(true).build());
    private final Setting<Boolean> terrainLeads = sources.add(new BoolSetting.Builder()
        .name("chunk-insights-leads")
        .description("Include complete nearby Chunk Insights base-lead surveys. Requires that module and Base Leads to be enabled.")
        .defaultValue(false).onChanged(_ -> { terrainTicks = 0; terrainStatus = "Waiting for Chunk Insights"; }).build());
    private final Setting<Integer> terrainRadius = sources.add(new IntSetting.Builder()
        .name("chunk-insights-radius")
        .description("Horizontal radius for the Chunk Insights survey. Only received chunks can contribute.")
        .defaultValue(128).range(16, 512).sliderRange(16, 256).visible(terrainLeads::get)
        .onChanged(_ -> { terrainTicks = 0; terrainStatus = "Waiting for Chunk Insights"; }).build());
    private final Setting<Integer> lifetime = sources.add(new IntSetting.Builder()
        .name("observation-seconds")
        .description("How long to retain observations in the current world.")
        .defaultValue(120).range(1, 3600).sliderRange(10, 600).build());
    private final Setting<Integer> capacity = sources.add(new IntSetting.Builder()
        .name("observation-capacity")
        .description("Maximum distinct recent observations; the oldest is discarded when full.")
        .defaultValue(4096).range(128, 32768).sliderRange(128, 8192).build());
    private final Setting<Integer> perTick = sources.add(new IntSetting.Builder()
        .name("reports-per-tick")
        .description("Maximum reports processed per source per client tick. Skipped reports are counted.")
        .defaultValue(4096).range(64, 32768).sliderRange(64, 8192).build());
    private final Setting<Integer> captureDistance = sources.add(new IntSetting.Builder()
        .name("capture-distance")
        .description("Maximum 3D distance to record; zero accepts every received position.")
        .defaultValue(0).range(0, 30000).sliderRange(0, 2048).build());

    private final Setting<ActivityRegions.Order> order = filters.add(new EnumSetting.Builder<ActivityRegions.Order>()
        .name("order").description("Order the activity regions by clue score, recency, or distance.")
        .defaultValue(ActivityRegions.Order.Strongest).build());
    private final Setting<Integer> minimumScore = filters.add(new IntSetting.Builder()
        .name("minimum-clue-score").description("Minimum heuristic score to display. Scores are not probabilities.")
        .defaultValue(1).range(0, 100).sliderRange(0, 40).build());
    private final Setting<Integer> minimumKinds = filters.add(new IntSetting.Builder()
        .name("minimum-signal-types").description("Require this many distinct kinds of received observation.")
        .defaultValue(1).range(1, ActivityJournal.Kind.values().length).sliderRange(1, ActivityJournal.Kind.values().length).build());
    private final Setting<Integer> displayDistance = filters.add(new IntSetting.Builder()
        .name("display-distance").description("Maximum 3D distance for displayed regions; zero shows all retained regions.")
        .defaultValue(0).range(0, 30000).sliderRange(0, 2048).build());

    private final Setting<Boolean> markers = display.add(new BoolSetting.Builder()
        .name("region-markers").description("Outline the 16 by 16 chunk containing each recent region.")
        .defaultValue(true).build());
    private final Setting<Boolean> beams = display.add(new BoolSetting.Builder()
        .name("region-beams").description("Draw a vertical line at the latest observation in each shown region.")
        .defaultValue(true).build());
    private final Setting<Boolean> labels = display.add(new BoolSetting.Builder()
        .name("region-labels").description("Show the clue score, observation count, and age near each marker.")
        .defaultValue(true).build());
    private final Setting<Boolean> summary = display.add(new BoolSetting.Builder()
        .name("summary-panel").description("Show a compact activity summary in the upper left corner.")
        .defaultValue(false).build());
    private final Setting<Integer> markerLimit = display.add(new IntSetting.Builder()
        .name("marker-limit").description("Maximum number of ranked regions to draw.")
        .defaultValue(16).range(1, 128).sliderRange(1, 64).build());
    private final Setting<Integer> beamHeight = display.add(new IntSetting.Builder()
        .name("beam-height").description("Height of a region marker in blocks.")
        .defaultValue(12).range(1, 128).sliderRange(1, 48).visible(beams::get).build());
    private final Setting<SettingColor> markerColor = display.add(new ColorSetting.Builder()
        .name("marker-color").description("Color of activity outlines and labels.")
        .defaultValue(new SettingColor(255, 181, 74, 220)).build());

    private final ActivityJournal journal = new ActivityJournal();
    private final ActivityPacketContext context = new ActivityPacketContext();
    private final ActivityBudget budget = new ActivityBudget();
    private final WorldMarkerLabelLayout labelLayout = new WorldMarkerLabelLayout();
    private final Vector3d labelPosition = new Vector3d();
    private ClientLevel level;
    private List<ActivityRegions.Region> shown = List.of();
    private List<ActivityBreakMatches.Match> matchedBreaks = List.of();
    private int refreshTicks;
    private int playerTicks;
    private int terrainTicks;
    private String terrainStatus = "Waiting for Chunk Insights";

    public PlayerActivityScanner() {
        super(Categories.World, "player-activity-scanner",
            "Groups recent received activity clues; reports can have non-player causes.");
    }

    @Override
    public void onActivate() { clear(); }

    @Override
    public void onDeactivate() { clear(); }

    @EventHandler
    private void onLeave(GameLeftEvent event) { clear(); }

    private void clear() {
        journal.clear();
        context.clear();
        shown = List.of();
        matchedBreaks = List.of();
        labelLayout.clear();
        level = null;
        budget.clear();
        refreshTicks = 0;
        playerTicks = 0;
        terrainTicks = 0;
        terrainStatus = "Waiting for Chunk Insights";
    }

    private void syncLevel() {
        if (level == mc.level) return;
        clear();
        level = mc.level;
    }

    public boolean wantsBlockUpdates() { return isActive() && blockUpdates.get(); }
    public boolean wantsBreakReports() { return isActive() && breakReports.get(); }
    public boolean wantsStorageActions() { return isActive() && storageActions.get(); }
    public boolean wantsStorageSounds() { return isActive() && storageSounds.get(); }

    public boolean wantsPacketContext() { return isActive() && packetContext.get(); }

    private void resetPacketContext() {
        context.clear();
        refreshTicks = 0;
    }

    private static long now() { return System.nanoTime() / 1_000_000L; }

    private boolean inCaptureRange(BlockPos pos) {
        if (mc.player == null) return false;
        int maximum = captureDistance.get();
        if (maximum == 0) return true;
        Vec3 origin = mc.player.position();
        return ActivityRegions.distanceSquared(pos, origin.x, origin.y, origin.z) <= (double) maximum * maximum;
    }

    private void observe(ActivityJournal.Kind kind, BlockPos pos, boolean unloaded) {
        if (kind == null || pos == null || !inCaptureRange(pos)) return;
        journal.record(new ActivityJournal.Observation(kind, pos, now(), unloaded), capacity.get());
    }

    @EventHandler
    private void onBlockChanges(ServerBlockChangesEvent event) {
        if (!wantsBlockUpdates() || mc.level == null) return;
        syncLevel();
        switch (event.packet()) {
            case ClientboundBlockUpdatePacket packet -> observeBlockUpdate(packet.getPos(), packet.getBlockState());
            case ClientboundSectionBlocksUpdatePacket packet -> packet.runUpdates(this::observeBlockUpdate);
            default -> {}
        }
    }

    private void observeBlockUpdate(BlockPos pos, BlockState reported) {
        if (!budget.accept(ActivityBudget.Source.BLOCK, perTick.get())) return;
        boolean loaded = level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
        if (!loaded && !unloadedUpdates.get()) return;
        BlockState previous = loaded ? level.getBlockState(pos) : null;
        observe(ActivityClassifier.blockUpdate(previous, reported, naturalChanges.get()), pos, !loaded);
    }

    @EventHandler
    private void onBreak(ServerBreakProgressEvent event) {
        if (!wantsBreakReports() || mc.level == null) return;
        syncLevel();
        var packet = event.packet();
        if (mc.player != null && packet.getId() == mc.player.getId()) return;
        if (!budget.accept(ActivityBudget.Source.BREAK, perTick.get())) return;
        Entity actor = level.getEntity(packet.getId());
        ActivityJournal.Kind kind = ActivityClassifier.breakReport(packet.getProgress(), actor instanceof Player);
        BlockPos pos = packet.getPos();
        boolean unloaded = !level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
        observe(kind, pos, unloaded);
    }

    @EventHandler
    private void onStorageAction(ServerBlockActionEvent event) {
        if (!wantsStorageActions() || mc.level == null) return;
        syncLevel();
        var packet = event.packet();
        if (!ActivityClassifier.storageAction(packet.getBlock(), packet.getB0(), packet.getB1())) return;
        if (!budget.accept(ActivityBudget.Source.STORAGE_ACTION, perTick.get())) return;
        BlockPos pos = packet.getPos();
        boolean unloaded = !level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
        observe(ActivityJournal.Kind.STORAGE_ACTION, pos, unloaded);
    }

    @EventHandler
    private void onSound(ServerSignalEvent event) {
        if (!wantsStorageSounds() || event.type() != ServerSignalEvent.Type.Sound || event.sound() == null || mc.level == null) return;
        if (!StorageSoundClues.recognizes(event.sound().location())) return;
        if (!Double.isFinite(event.x()) || !Double.isFinite(event.y()) || !Double.isFinite(event.z())) return;
        syncLevel();
        if (!budget.accept(ActivityBudget.Source.STORAGE_SOUND, perTick.get())) return;
        BlockPos pos = BlockPos.containing(event.x(), event.y(), event.z());
        boolean unloaded = !level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
        observe(ActivityJournal.Kind.STORAGE_SOUND, pos, unloaded);
    }

    @EventHandler
    private void onPacketParticle(ServerParticleEvent event) {
        if (!wantsPacketContext() || mc.level == null) return;
        var packet = event.packet();
        if (!(packet.particle() instanceof BlockParticleOption) || !Double.isFinite(packet.x())
            || !Double.isFinite(packet.y()) || !Double.isFinite(packet.z())) return;
        syncLevel();
        BlockPos pos = BlockPos.containing(packet.x(), packet.y(), packet.z());
        if (level.isOutsideBuildHeight(pos) || !level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
            || !inCaptureRange(pos) || !budget.accept(ActivityBudget.Source.PARTICLE, Math.min(64, perTick.get()))) return;
        context.record(ActivityPacketContext.Kind.BLOCK_PARTICLE, pos, now());
    }

    @EventHandler
    private void onPacketLight(ServerLightUpdateEvent event) {
        if (!wantsPacketContext() || mc.level == null) return;
        syncLevel();
        var packet = event.packet();
        var chunks = level.getChunkSource();
        if (!chunks.hasChunk(packet.x(), packet.z())) return;
        var engine = chunks.getLightEngine();
        var data = packet.lightData();
        var block = data.blockYMask();
        var emptyBlock = data.emptyBlockYMask();
        long time = now();
        for (int bit = 0; bit < engine.getLightSectionCount(); bit++) {
            // Ignore sky light and the padding sections outside the build height.
            if (!block.get(bit) && !emptyBlock.get(bit)) continue;
            int sectionY = engine.getMinLightSection() + bit;
            BlockPos center = new BlockPos(packet.x() * 16 + 8, sectionY * 16 + 8, packet.z() * 16 + 8);
            if (level.isOutsideBuildHeight(center) || !inCaptureRange(center)) continue;
            if (!budget.accept(ActivityBudget.Source.LIGHT, Math.min(64, perTick.get()))) break;
            context.record(ActivityPacketContext.Kind.BLOCK_LIGHT, center, time);
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        syncLevel();
        if (level == null || mc.player == null) {
            budget.nextTick();
            return;
        }
        long beforePrune = journal.revision();
        journal.trim(capacity.get());
        journal.expire(now(), lifetime.get() * 1000L);
        if (journal.revision() != beforePrune) refreshTicks = 0;
        if (trackedPlayers.get() && playerTicks-- <= 0) {
            playerTicks = 19;
            for (Player player : level.players()) {
                if (player == mc.player || player.isRemoved()) continue;
                if (!budget.accept(ActivityBudget.Source.TRACKED_PLAYER, perTick.get())) continue;
                observe(ActivityJournal.Kind.TRACKED_PLAYER, player.blockPosition(), false);
            }
        }
        if (terrainLeads.get() && terrainTicks-- <= 0) {
            terrainTicks = 39;
            sampleTerrainLeads();
        }
        if (refreshTicks-- <= 0) {
            refreshTicks = 19;
            refresh();
        }
        budget.nextTick();
    }

    private void sampleTerrainLeads() {
        ChunkInsights insights = Modules.get().get(ChunkInsights.class);
        if (insights == null || !insights.isActive()) {
            terrainStatus = "Enable Chunk Insights and Base Leads";
            return;
        }
        var survey = insights.surveyBaseLeads(mc.player.blockPosition(), terrainRadius.get(), 9, 3, true);
        if (!survey.available()) {
            terrainStatus = "Enable Chunk Insights and Base Leads";
            return;
        }
        if (survey.truncated()) {
            terrainStatus = "Chunk Insights survey incomplete";
            return;
        }
        if (!survey.ready()) {
            terrainStatus = "Chunk Insights survey scanning";
            return;
        }
        terrainStatus = "Chunk Insights survey ready";
        for (var lead : survey.leads()) {
            if (!budget.accept(ActivityBudget.Source.TERRAIN, perTick.get())) continue;
            observe(ActivityJournal.Kind.TERRAIN_LEAD, lead.position(), false);
        }
    }

    private List<ActivityRegions.Region> currentRegions() {
        if (level == null || level != mc.level || mc.player == null) return List.of();
        long time = now();
        journal.expire(time, lifetime.get() * 1000L);
        Vec3 pos = mc.player.position();
        return ActivityRegions.select(ActivityRegions.collect(journal.snapshot(), packetContext.get() ? context : null, time),
            order.get(), minimumScore.get(),
            minimumKinds.get(), pos.x, pos.y, pos.z, displayDistance.get());
    }

    private List<ActivityBreakMatches.Match> currentBreakMatches() {
        if (level == null || level != mc.level || mc.player == null) return List.of();
        journal.expire(now(), lifetime.get() * 1000L);
        return ActivityBreakMatches.collect(journal.snapshot());
    }

    private void refresh() {
        shown = currentRegions();
        matchedBreaks = currentBreakMatches();
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (level == null || level != mc.level || mc.player == null || (!markers.get() && !beams.get())) return;
        for (int i = 0; i < Math.min(markerLimit.get(), shown.size()); i++) {
            ActivityRegions.Region region = shown.get(i);
            BlockPos anchor = region.anchor();
            double x = (double) region.key().chunkX() * 16;
            double z = (double) region.key().chunkZ() * 16;
            double y = anchor.getY() + 0.05;
            if (markers.get()) {
                event.renderer.line(x, y, z, x + 16, y, z, markerColor.get());
                event.renderer.line(x + 16, y, z, x + 16, y, z + 16, markerColor.get());
                event.renderer.line(x + 16, y, z + 16, x, y, z + 16, markerColor.get());
                event.renderer.line(x, y, z + 16, x, y, z, markerColor.get());
            }
            if (beams.get()) {
                event.renderer.line(anchor.getX() + 0.5, y, anchor.getZ() + 0.5,
                    anchor.getX() + 0.5, y + beamHeight.get(), anchor.getZ() + 0.5, markerColor.get());
            }
        }
    }

    @EventHandler
    private void onRender2D(Render2DEvent event) {
        if (level == null || level != mc.level || mc.player == null) return;
        labelLayout.clear();
        WorldMarkerHudSpace.reserve(labelLayout, event.graphics);
        if (summary.get() && !mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden) drawSummary(event);
        if (!labels.get()) return;
        long time = now();
        for (int i = 0; i < Math.min(markerLimit.get(), shown.size()); i++) {
            ActivityRegions.Region region = shown.get(i);
            BlockPos pos = region.anchor();
            labelPosition.set(pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5);
            String text = "Activity clues " + region.score() + " | " + region.observations() + " reports | "
                + ActivityRegions.age(time, region.latest()) + " ago"
                + (region.context().isEmpty() ? "" : " | packet context");
            WorldMarkerLabel.drawCondensed(event.graphics, labelPosition, text, markerColor.get(), labelLayout);
        }
    }

    private void drawSummary(Render2DEvent event) {
        List<String> lines = List.of("Activity scanner", shown.size() + " matching regions · " + journal.size() + " observations",
            "Evicted " + journal.evicted() + " · skipped " + budget.skipped());
        int maxWidth = event.screenWidth - 16;
        if (maxWidth < 24 || event.screenHeight < 60) return;
        int lineHeight = mc.font.lineHeight + 2;
        int width = 0;
        for (String line : lines) width = Math.max(width, mc.font.width(line));
        width = Math.min(width, maxWidth - 8);
        int height = 8 + lineHeight * lines.size();
        event.graphics.fill(4, 4, 12 + width, 4 + height, 0xD0181B21);
        event.graphics.fill(4, 4, 6, 4 + height, markerColor.get().getPacked());
        double scale = mc.getWindow().getGuiScale();
        labelLayout.reserve(4 * scale, 4 * scale, (8 + width) * scale, height * scale);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (mc.font.width(line) > width) line = mc.font.plainSubstrByWidth(line, width);
            event.graphics.text(mc.font, line, 8, 8 + i * lineHeight,
                i == 0 ? markerColor.get().getPacked() : 0xFFF0F2F5);
        }
    }

    @Override
    public WWidget getWidget(GuiTheme theme) {
        WVerticalList list = theme.verticalList();
        list.add(theme.label("Recent received clues; changes can have non-player causes."));
        list.add(theme.label("Source settings affect new observations; older reports expire or can be cleared."));
        int[] page = { 0 };
        WTable table = list.add(theme.table()).widget();
        WTable breakTable = list.add(theme.table()).widget();
        var controls = list.add(theme.horizontalList()).widget();
        controls.add(theme.button("Previous")).widget().action = () -> {
            page[0] = Math.max(0, page[0] - 1);
            fillRegions(theme, table, page);
        };
        controls.add(theme.button("Next")).widget().action = () -> {
            page[0]++;
            fillRegions(theme, table, page);
        };
        controls.add(theme.button("Refresh")).widget().action = () -> {
            fillRegions(theme, table, page);
            fillBreakMatches(theme, breakTable);
        };
        list.add(theme.button("Clear observations")).widget().action = () -> {
            if (isActive() && level != null && level == mc.level) {
                journal.clear();
                context.clear();
                budget.clear();
                shown = List.of();
                matchedBreaks = List.of();
            }
            page[0] = 0;
            fillRegions(theme, table, page);
            fillBreakMatches(theme, breakTable);
        };
        fillRegions(theme, table, page);
        fillBreakMatches(theme, breakTable);
        return list;
    }

    private void fillBreakMatches(GuiTheme theme, WTable table) {
        table.clear();
        if (!isActive() || level == null || level != mc.level || mc.player == null) return;
        matchedBreaks = currentBreakMatches();
        table.add(theme.label("Unattributed break report + block removal: " + matchedBreaks.size()));
        table.row();
        table.add(theme.label("These paired reports do not identify the actor or prove a player was present."));
        table.row();
        if (!naturalChanges.get()) {
            table.add(theme.label("Enable Include Natural Block Changes to include ordinary blocks."));
            table.row();
        }
        ClientLevel menuLevel = level;
        long time = now();
        for (var match : matchedBreaks.subList(0, Math.min(8, matchedBreaks.size()))) {
            table.add(theme.label(match.block().toShortString() + " · removed " + ActivityRegions.age(time, match.removalTime())
                + " ago · " + match.delay() + "ms after report" + (match.unloadedReport() ? " · initially unloaded" : "")));
            table.row();
            table.add(theme.button("Copy matched block")).widget().action = () -> copyBreakMatch(menuLevel, match);
            table.row();
        }
        if (matchedBreaks.size() > 8) {
            table.add(theme.label("Showing the 8 most recent matches."));
            table.row();
        }
    }

    private void copyBreakMatch(ClientLevel menuLevel, ActivityBreakMatches.Match match) {
        if (!isActive() || menuLevel == null || menuLevel != level || menuLevel != mc.level
            || mc.player == null || !currentBreakMatches().contains(match)) {
            warning("That matched report changed or expired; refresh the list.");
            return;
        }
        BlockPos pos = match.block();
        mc.keyboardHandler.setClipboard("X " + pos.getX() + " Y " + pos.getY() + " Z " + pos.getZ()
            + " (" + menuLevel.dimension().identifier() + ") - paired break and block removal reports");
        info("Copied the matched block coordinates.");
    }

    private void fillRegions(GuiTheme theme, WTable table, int[] page) {
        table.clear();
        if (!isActive() || level == null || level != mc.level || mc.player == null) {
            page[0] = 0;
            table.add(theme.label("Enable Player Activity Scanner in a world."));
            return;
        }
        refresh();
        int pages = Math.max(1, (shown.size() + 4) / 5);
        page[0] = Math.clamp(page[0], 0, pages - 1);
        table.add(theme.label(shown.size() + " regions · page " + (page[0] + 1) + "/" + pages
            + " · evicted " + journal.evicted() + " · skipped " + budget.skipped()));
        table.row();
        if (terrainLeads.get()) {
            table.add(theme.label(terrainStatus));
            table.row();
        }
        if (shown.isEmpty()) {
            table.add(theme.label("No received clues match the current filters."));
            return;
        }
        ClientLevel menuLevel = level;
        Vec3 origin = mc.player.position();
        long time = now();
        int start = page[0] * 5;
        for (var region : shown.subList(start, Math.min(start + 5, shown.size()))) {
            long distance = Math.round(Math.sqrt(ActivityRegions.distanceSquared(region.anchor(), origin.x, origin.y, origin.z)));
            table.add(theme.label("Chunk " + region.key().chunkX() + ", " + region.key().chunkZ()
                + " · Y " + (region.key().bandY() * 32L) + " to " + (region.key().bandY() * 32L + 31)
                + " · score " + region.score() + " · " + distance + "m · " + ActivityRegions.age(time, region.latest()) + " ago"));
            table.row();
            table.add(theme.label(ActivityRegions.evidence(region)));
            table.row();
            if (!region.context().isEmpty()) {
                table.add(theme.label("Context: " + ActivityRegions.contextEvidence(region)));
                table.row();
            }
            table.add(theme.label("Latest report: " + region.anchor().toShortString()
                + (region.unloaded() > 0 ? " · includes unloaded reports" : "")));
            table.row();
            var actions = table.add(theme.horizontalList()).widget();
            actions.add(theme.button("Copy XYZ")).widget().action = () -> copyRegion(menuLevel, region);
            actions.add(theme.button("Save waypoint")).widget().action = () -> saveRegion(menuLevel, region);
            table.row();
        }
    }

    private boolean current(ClientLevel menuLevel, ActivityRegions.Region region) {
        return isActive() && menuLevel != null && menuLevel == level && menuLevel == mc.level
            && mc.player != null && currentRegions().contains(region);
    }

    private void copyRegion(ClientLevel menuLevel, ActivityRegions.Region region) {
        if (!current(menuLevel, region)) {
            warning("That activity region changed or expired; refresh the list.");
            return;
        }
        BlockPos pos = region.anchor();
        mc.keyboardHandler.setClipboard("X " + pos.getX() + " Y " + pos.getY() + " Z " + pos.getZ()
            + " (" + menuLevel.dimension().identifier() + ") - recent activity report");
        info("Copied the latest activity report coordinates.");
    }

    private void saveRegion(ClientLevel menuLevel, ActivityRegions.Region region) {
        if (!current(menuLevel, region)) {
            warning("That activity region changed or expired; refresh the list.");
            return;
        }
        if (menuLevel.dimension() != Level.OVERWORLD && menuLevel.dimension() != Level.NETHER && menuLevel.dimension() != Level.END) {
            warning("This dimension is not supported by saved waypoints.");
            return;
        }
        var dimension = PlayerUtils.getDimension();
        BlockPos pos = region.anchor();
        for (Waypoint waypoint : Waypoints.get()) {
            if (waypoint.dimension.get() == dimension && waypoint.pos.get().equals(pos)
                && waypoint.name.get().equals("Recent activity report")) {
                info("This activity report is already saved.");
                return;
            }
        }
        var waypoint = new Waypoint.Builder().name("Recent activity report").pos(pos).icon("diamond").dimension(dimension).build();
        waypoint.opposite.set(false);
        Waypoints.get().add(waypoint);
        info("Saved the recent activity report at %s.", pos.toShortString());
    }

    @Override
    public String getInfoString() { return shown.size() + " regions"; }
}
