package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.ServerBlockChangesEvent;
import meteordevelopment.meteorclient.events.packets.ServerPositionChangeEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.mixin.ClientPacketListenerAccessor;
import meteordevelopment.meteorclient.mixin.MultiPlayerGameModeAccessor;
import meteordevelopment.meteorclient.mixininterface.IMultiPlayerGameMode;
import meteordevelopment.meteorclient.pathing.PathManagers;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.movement.AutoWalk;
import meteordevelopment.meteorclient.systems.modules.movement.Flight;
import meteordevelopment.meteorclient.systems.modules.movement.WaypointWalker;
import meteordevelopment.meteorclient.systems.modules.player.AutoClicker;
import meteordevelopment.meteorclient.systems.modules.player.AutoRtp;
import meteordevelopment.meteorclient.systems.modules.player.SpeedMine;
import meteordevelopment.meteorclient.systems.modules.render.Freecam;
import meteordevelopment.meteorclient.systems.modules.render.RaidView;
import meteordevelopment.meteorclient.systems.modules.world.TunnelCost.Heading;
import meteordevelopment.meteorclient.systems.modules.world.TunnelCost.Preference;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;

import static meteordevelopment.meteorclient.systems.modules.world.TunnelSafety.Cell;
import static meteordevelopment.meteorclient.systems.modules.world.TunnelSafety.Check;

public final class AutoTunneler extends Module {
    private static final Input SNEAK = new Input(false, false, false, false, false, true, false);
    private static final Input CREEP = new Input(true, false, false, false, false, true, false);
    private static final Input IDLE = new Input(false, false, false, false, false, false, false);
    private static final int MOVE_TIMEOUT = 100;
    private static final int MINE_TIMEOUT = 400;
    private static final int STALL_TICKS = 80;
    private static final int RAID_USE_SETTLE_TICKS = 5;
    private static final double CENTER_TOLERANCE = 0.13;
    private static final Color PREVIEW_CLEAR = new Color(86, 220, 168, 225);
    private static final Color PREVIEW_DIG = new Color(255, 195, 83, 225);
    private static final Color PREVIEW_DETOUR = new Color(96, 177, 255, 240);
    private static final Color PREVIEW_HAZARD = new Color(255, 95, 95, 245);
    private static final Color PREVIEW_DIAMOND = new Color(220, 148, 255, 250);

    private final Setting<Integer> length = settings.getDefaultGroup().add(new IntSetting.Builder()
        .name("length").description("Stop after this many blocks. Zero continues until stopped and applies immediately; finite changes apply on the next run.")
        .defaultValue(0).range(0, 256).sliderRange(0, 128).onChanged(this::lengthChanged).build());
    private final Setting<Integer> width = settings.getDefaultGroup().add(new IntSetting.Builder()
        .name("detour-width").description("Maximum sideways distance from the original line. Zero stops at the first hazard.")
        .defaultValue(3).range(0, TunnelRoute.MAX_WIDTH).sliderRange(0, TunnelRoute.MAX_WIDTH).build());
    private final Setting<Integer> detourLookAhead = settings.getDefaultGroup().add(new IntSetting.Builder()
        .name("detour-look-ahead").description("How far ahead to look for a safe return to the original line. Takes effect on the next run.")
        .defaultValue(TunnelRoute.DEFAULT_LOOK_AHEAD).range(8, TunnelRoute.MAX_LOOK_AHEAD)
        .sliderRange(8, TunnelRoute.MAX_LOOK_AHEAD).visible(() -> width.get() > 0).build());
    private final Setting<Preference> detourPreference = settings.getDefaultGroup().add(new EnumSetting.Builder<Preference>()
        .name("detour-preference").description("Fastest estimates time to walk, turn, and mine with your held tool. Shortest uses the fewest steps.")
        .defaultValue(Preference.Fastest).visible(() -> width.get() > 0).build());
    private final Setting<Integer> turnSpeed = settings.getDefaultGroup().add(new IntSetting.Builder()
        .name("turn-speed").description("Maximum aim change in degrees per tick while tunneling.")
        .defaultValue(12).range(1, 45).sliderRange(1, 30).build());
    private final Setting<Boolean> pauseOnDiamond = settings.getDefaultGroup().add(new BoolSetting.Builder()
        .name("pause-on-diamond").description("Pause at exposed diamond ore in the tunnel face when Mine Visible Diamonds is off.")
        .defaultValue(true).build());
    private final Setting<Boolean> mineVisibleDiamonds = settings.getDefaultGroup().add(new BoolSetting.Builder()
        .name("mine-visible-diamonds").description("Mine directly visible diamond ore in the face or adjacent side walls. Leave floor and ceiling ore alone.")
        .defaultValue(true).build());
    private final Setting<Boolean> previewOnly = settings.getDefaultGroup().add(new BoolSetting.Builder()
        .name("preview-only").description("Show the nearby route without mining or moving. Takes effect the next time you enable the module.")
        .defaultValue(false).build());
    private final Setting<Integer> previewDistance = settings.getDefaultGroup().add(new IntSetting.Builder()
        .name("preview-distance").description("Maximum distance ahead to draw a route through terrain already loaded in the client.")
        .defaultValue(TunnelPreview.DEFAULT_DISPLAY_DISTANCE).range(1, TunnelPreview.MAX_DISPLAY_DISTANCE)
        .sliderRange(1, TunnelPreview.MAX_DISPLAY_DISTANCE).visible(previewOnly::get).build());
    private final Setting<Boolean> allowMultiplayer = settings.getDefaultGroup().add(new BoolSetting.Builder()
        .name("allow-multiplayer").description("Use the tunneler on servers that allow mining automation. Waits for server confirmation before advancing.")
        .defaultValue(false).build());
    private final Setting<Integer> serverWaitSeconds = settings.getDefaultGroup().add(new IntSetting.Builder()
        .name("server-wait-seconds").description("Maximum time to wait for a server block update after a predicted break.")
        .defaultValue(10).range(3, 30).sliderRange(3, 30).visible(allowMultiplayer::get).build());
    private final Setting<Integer> chunkWaitSeconds = settings.getDefaultGroup().add(new IntSetting.Builder()
        .name("chunk-wait-seconds").description("Wait for an unavailable chunk before stopping. Zero waits until it loads or you stop the module.")
        .defaultValue(30).range(0, 120).sliderRange(0, 120).build());
    private final Setting<Boolean> preAim = settings.getDefaultGroup().add(new BoolSetting.Builder()
        .name("pre-aim-while-waiting").description("Turn toward the next visible tunnel block while waiting for server confirmation.")
        .defaultValue(true).visible(allowMultiplayer::get).build());
    private final Setting<Boolean> replaceWornTool = settings.getDefaultGroup().add(new BoolSetting.Builder()
        .name("replace-worn-tool").description("When the held tool is nearly broken, use a matching hotbar spare with the same components other than durability.")
        .defaultValue(true).build());

    private final Setting<Boolean> recordTrace = settings.getDefaultGroup().add(new BoolSetting.Builder()
        .name("record-session-trace").description("Record a bounded local diagnostic trace. Takes effect the next time the module is enabled.")
        .defaultValue(false).build());

    private final TunnelTrace trace = new TunnelTrace();
    private WeakReference<ClientLevel> traceWorld = new WeakReference<>(null);
    private final ArrayDeque<TunnelRoute.Step> detour = new ArrayDeque<>();
    private final TunnelBreakConfirmation confirmation = new TunnelBreakConfirmation(200);
    private final TunnelBreakRecovery recovery = new TunnelBreakRecovery();
    private final TunnelMiningStall stall = new TunnelMiningStall(STALL_TICKS);
    private final TunnelChunkWait chunkWait = new TunnelChunkWait();
    private final TunnelStopRecord lastStop = new TunnelStopRecord();
    private ClientLevel level;
    private LocalPlayer player;
    private BlockPos origin, walkTo, mineAt, ownedBreak, pausedAt, wallColumn;
    private Direction forward, side;
    private TunnelRoute.Step reached, next;
    private int limit, detourWidth, lookAhead, stepTicks, mineTicks;
    private float health;
    private String status;
    private boolean previewing;
    private BlockHitResult pendingRaidUse;
    private int pendingRaidUseTicks;
    private int raidUseSettleTicks;
    private int previewTicks;
    private TunnelPreview.Survey preview;

    public AutoTunneler() {
        super(Categories.World, "auto-tunneler", "Mines a level 1×2 tunnel with hazard detours and optional multiplayer support.");
    }

    private void lengthChanged(int value) {
        if (value == 0 && isActive() && !previewing && origin != null) limit = 0;
    }

    @Override
    public void onActivate() {
        // Changing the setting in a menu must never turn a live preview into a mining session.
        previewing = previewOnly.get();
        traceWorld = new WeakReference<>(mc.level);
        trace.begin(recordTrace.get() && !previewing && mc.level != null);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onLeave(GameLeftEvent event) {
        onDeactivate();
        disable();
        lastStop.clear();
        trace.clear();
        traceWorld.clear();
    }

    @Override
    public void onDeactivate() {
        trace.finish(TunnelTrace.Kind.DISABLED);
        cancelMining();
        level = null;
        player = null;
        origin = walkTo = mineAt = pausedAt = wallColumn = null;
        reached = next = null;
        detour.clear();
        confirmation.clear();
        recovery.clear();
        chunkWait.clear();
        pendingRaidUse = null;
        pendingRaidUseTicks = 0;
        raidUseSettleTicks = 0;
        status = null;
        previewing = false;
        preview = null;
        previewTicks = 0;
    }

    @Override
    public CompoundTag toTag() {
        CompoundTag tag = super.toTag();
        if (tag != null) tag.putBoolean("active", false);
        return tag;
    }

    @Override
    public String getInfoString() { return status; }

    @Override
    public WWidget getWidget(GuiTheme theme) {
        var controls = theme.verticalList();
        controls.add(theme.label("Preview: green clear, gold dig, blue detour"));
        controls.add(theme.label("Red hazard, purple diamond pause"));
        controls.add(theme.label("Preview time estimates walking, turning, and digging."));
        controls.add(theme.button("Show Terrain Limits")).widget().action = this::showTerrainLimits;
        var copyStop = controls.add(theme.button("Copy Last Stop")).widget();
        copyStop.action = () -> {
            String message = lastStop.message(mc.level);
            if (message == null) {
                info("No automatic tunnel stop recorded in this world.");
                return;
            }
            mc.keyboardHandler.setClipboard(message);
            info("Copied the last tunnel stop reason.");
        };
        var copyTrace = controls.add(theme.button("Copy Session Trace")).widget();
        copyTrace.action = () -> {
            StringBuilder out = new StringBuilder();
            appendTroubleshootingReport(out);
            mc.keyboardHandler.setClipboard(out.toString());
            info("Copied the local tunnel trace. Review it before sharing.");
        };
        controls.add(theme.button("Clear Session Trace")).widget().action = () -> {
            trace.clear();
            traceWorld.clear();
            info("Cleared the tunnel trace. Re-enable the module to record again.");
        };
        var unlimited = controls.add(theme.button("Set Unlimited Length")).widget();
        unlimited.action = () -> {
            length.set(0);
            info("Length set to unlimited. Safety stops still apply.");
        };
        var resume = controls.add(theme.button("Resume Tunnel")).widget();
        resume.action = () -> {
            if (pausedAt == null || mc.level != level || mc.player != player) {
                info("No paused tunnel to resume.");
                return;
            }
            if (pauseOnDiamond.get() && !mineVisibleDiamonds.get() && cell(pausedAt) == Cell.Diamond) {
                info("Diamond ore is still at %s. Mine it before resuming.", pausedAt.toShortString());
                return;
            }
            pausedAt = null;
            mc.gui.setScreen(null);
        };
        return controls;
    }

    private void showTerrainLimits() {
        var listener = mc.getConnection();
        if (listener == null || mc.level == null) {
            info("Join a world to see its terrain limits.");
            return;
        }
        int view = ((ClientPacketListenerAccessor) listener).meteor$getServerChunkRadius();
        int simulation = mc.level.getServerSimulationDistance();
        info("Server view: %s chunks. Server simulation: %s chunks. Client render: %s chunks.",
            view, simulation, mc.options.getEffectiveRenderDistance());
        info("Distances are settings. Auto Tunneler checks which chunks actually exist in the client cache.");
    }

    /** Includes only bounded local trace data; no packet contents or positions are retained. */
    public void appendTroubleshootingReport(StringBuilder out) {
        if (mc.level == null || traceWorld.get() != mc.level) {
            out.append("\nAuto Tunneler trace: No trace for this world.\n");
            return;
        }
        trace.appendTo(out);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        trace.tick();
        walkTo = mineAt = null;
        wallColumn = null;
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            stop("Stopped: player or world is unavailable.");
            return;
        }
        if (!available()) {
            stop("Multiplayer requires Allow Multiplayer in Auto Tunneler settings.");
            return;
        }
        if (previewing) {
            updatePreview();
            return;
        }
        if (pausedAt != null) {
            if (mc.level != level || mc.player != player || !mc.player.isAlive()) stop("Paused tunnel ended: world or player changed.");
            return;
        }
        status = "Ready";
        if (mc.gui.screen() != null || mc.isPaused()) {
            if (origin != null && !sessionSafe()) return;
            raidUseSettleTicks = 0;
            cancelMining();
            trace.transition(TunnelTrace.Kind.SCREEN_PAUSE);
            status = "Paused: screen open";
            return;
        }
        boolean raidCamera = raidCamera();
        if (!raidCamera) raidUseSettleTicks = 0;
        // Keep the body still while a short click is replayed and its screen can arrive.
        if (raidCamera && (mc.options.keyUse.isDown() || pendingRaidUse != null || raidUseSettleTicks > 0)) {
            if (origin != null && !sessionSafe()) return;
            if (raidUseSettleTicks > 0) raidUseSettleTicks--;
            cancelMining();
            trace.transition(TunnelTrace.Kind.USE_PAUSE);
            status = "Paused: using item";
            return;
        }
        String notReady = notReadyReason();
        if (notReady != null) {
            stop("Stopped: %s.", notReady);
            return;
        }
        if (manualKeys()) {
            stop("Stopped: release movement, attack, and use keys.");
            return;
        }
        String conflict = conflictingControl();
        if (conflict != null) {
            stop("Stopped: turn off %s before using Auto Tunneler.", conflict);
            return;
        }

        float currentHealth = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        if (origin == null) {
            level = mc.level;
            player = mc.player;
            origin = player.blockPosition();
            forward = Direction.fromYRot(player.getYRot());
            side = forward.getClockWise();
            reached = next = new TunnelRoute.Step(0, 0);
            limit = length.get();
            detourWidth = width.get();
            lookAhead = detourLookAhead.get();
            mineTicks = stepTicks = 0;
            health = currentHealth;
        }
        if (!sessionSafe()) return;

        BlockPos here = player.blockPosition();
        if (!here.equals(position(reached)) && (next == null || !here.equals(position(next)))) {
            stop("Stopped: current footing or headroom is unsafe.");
            return;
        }
        Check current = inspect(here);
        if (current == Check.Unloaded) {
            waitForCurrentTerrain(here);
            return;
        }
        if (current != Check.Clear) {
            stop("Stopped: current footing or headroom is unsafe.");
            return;
        }
        if (confirmation.target() != null && !checkConfirmation()) {
            chunkWait.clear();
            return;
        }
        if (recovery.active() && recoveryStep(here)) return;
        if (next != null && centered(position(next))) {
            reached = next;
            next = null;
        }
        if (mineVisibleDiamonds.get() && centered(here) && here.equals(position(reached)) && selectWallDiamond(here)) {
            chunkWait.clear();
            return;
        }
        if (next == null) {
            if (limit > 0 && reached.forward() == limit && reached.side() == 0) {
                stop("Tunnel complete: %s blocks.", limit);
                return;
            }
            if (reached.forward() == Integer.MAX_VALUE) {
                stop("Stopped: tunnel coordinate limit reached.");
                return;
            }
            if (detour.isEmpty()) {
                var straight = new TunnelRoute.Step(reached.forward() + 1, reached.side());
                Check ahead = inspect(position(straight));
                if (ahead.usable()) next = straight;
                else if (ahead == Check.Unloaded) {
                    waitForChunk(position(straight));
                    return;
                } else if (!planDetour(ahead)) return;
            }
            if (next == null) next = detour.removeFirst();
            stepTicks = 0;
        }
        BlockPos destination = position(next);
        Check check = inspect(destination);
        if (check == Check.Unloaded) {
            waitForChunk(destination);
            return;
        }
        if (!check.usable()) {
            if (canReplan(here)) planDetour(check);
            else stop("Stopped: %s.", reason(check));
            return;
        }
        if (obstructedByEntity(here, destination)) {
            stop("Stopped: an entity is in the tunnel.");
            return;
        }
        chunkWait.clear();
        status = (next.side() == 0 && detour.isEmpty() ? "Tunnel " : "Detour ") + reached.forward()
            + (limit == 0 ? " blocks" : "/" + limit);
        if (check == Check.Clear) {
            trace.transition(null);
            cancelMining();
            // Allow enough time for a full turn even at the slowest configured speed.
            if (++stepTicks > MOVE_TIMEOUT + (180 + turnSpeed.get() - 1) / turnSpeed.get()) stop("Stopped: could not reach the next block.");
            else walkTo = destination;
        } else {
            if (pauseForDiamond(destination)) return;
            mineAt = check == Check.MineHead ? destination.above() : destination;
        }
    }

    private boolean planDetour(Check obstacle) {
        var deferred = chunkWait.deferDetour(reached, this::hasLoadedChunk);
        if (deferred != null) {
            waitForChunk(deferred, reached);
            return false;
        }
        var model = routeCost();
        var survey = terrainSurvey(model.preference() == Preference.Fastest);
        var plan = TunnelRoute.detour(reached, limit, detourWidth, lookAhead, routeHeading(), model,
            step -> survey.column(position(step)));
        if (plan.steps().isEmpty()) {
            if (plan.unloaded() != null) {
                BlockPos column = position(plan.unloaded());
                waitForChunk(TunnelChunkWait.Dependency.forBlock(column, survey.missingBlock(column)), reached);
            } else stop("No safe detour: %s.", reason(obstacle));
            return false;
        }
        // The previous digging target may still be owned by vanilla. Start the new route from a clean state.
        cancelMining();
        confirmation.clear();
        chunkWait.clear();
        detour.clear();
        detour.addAll(plan.steps());
        next = null;
        status = "Detour planned: " + reason(obstacle);
        return true;
    }

    private TunnelCost.Model routeCost() {
        return new TunnelCost.Model(detourPreference.get(), turnSpeed.get());
    }

    private Heading routeHeading() {
        Direction facing = Direction.fromYRot(player.getYRot());
        if (facing == forward) return Heading.Forward;
        if (facing == side) return Heading.Right;
        return facing == side.getOpposite() ? Heading.Left : Heading.Back;
    }

    private TunnelTerrainSurvey terrainSurvey(boolean estimateDigging) {
        var chunks = new TunnelChunkSnapshot<LevelChunk>(this::loadedChunk);
        return new TunnelTerrainSurvey(pos -> cell(pos, chunks),
            estimateDigging ? pos -> estimatedBreakTicks(pos, chunks) : pos -> 0);
    }

    private int estimatedBreakTicks(BlockPos pos, TunnelChunkSnapshot<LevelChunk> chunks) {
        // Only the two mineable blocks of an already checked column are considered.
        if (player.isCreative()) return TunnelCost.breakTicks(0, true);
        var chunk = chunks.get(pos);
        float progress = chunk == null ? 0 : chunk.getBlockState(pos).getDestroyProgress(player, level, pos);
        return TunnelCost.breakTicks(progress, false);
    }

    private boolean canReplan(BlockPos here) {
        return detourWidth > 0 && next != null && !recovery.active() && here.equals(position(reached)) && centered(here);
    }

    public boolean watchesServerBlocks() {
        return isActive() && (confirmation.target() != null || recovery.active()) && level == mc.level;
    }

    /** Delay a block use until vanilla has sent the released sneak input. */
    public boolean yieldToRaidUse() {
        if (!controlsRaidBody() || player == null || mc.gui.screen() != null) return false;
        mineAt = walkTo = null;
        cancelMining();
        if (player.input == null || !player.input.keyPresses.shift()
            || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return false;
        pendingRaidUse = hit;
        pendingRaidUseTicks = 0;
        return true;
    }

    /** Replay only if the camera still points at the same block face. */
    public boolean consumeRaidUse() {
        if (pendingRaidUse == null) return false;
        if (!controlsRaidBody() || player == null || player.input == null || player != mc.player || level != mc.level || mc.gui.screen() != null
            || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
            || !hit.getBlockPos().equals(pendingRaidUse.getBlockPos()) || hit.getDirection() != pendingRaidUse.getDirection()) {
            pendingRaidUse = null;
            return false;
        }
        if (player.input.keyPresses.shift()) {
            if (++pendingRaidUseTicks >= 5) pendingRaidUse = null;
            return false;
        }
        pendingRaidUse = null;
        raidUseSettleTicks = RAID_USE_SETTLE_TICKS;
        return true;
    }

    public boolean releasingSneakForRaidUse() {
        return controlsRaidBody() && (pendingRaidUse != null || raidUseSettleTicks > 0 || mc.options.keyUse.isDown());
    }

    public boolean controlsRaidBody() {
        return isActive() && !previewing && pausedAt == null && raidCamera();
    }

    private boolean raidCamera() {
        var modules = Modules.get();
        return modules.isActive(RaidView.class) && modules.isActive(Freecam.class);
    }

    private boolean sessionSafe() {
        if (level != mc.level || player != mc.player || player == null || !player.isAlive()) {
            stop("Stopped: world or player changed.");
            return false;
        }
        float currentHealth = player.getHealth() + player.getAbsorptionAmount();
        if (currentHealth < health || Math.abs(player.getY() - origin.getY()) > 0.10) {
            stop("Stopped: world, height, or health changed.");
            return false;
        }
        health = currentHealth;
        return true;
    }

    @EventHandler
    private void onServerBlock(ServerBlockChangesEvent event) {
        if (!watchesServerBlocks()) return;
        switch (event.packet()) {
            case ClientboundBlockUpdatePacket update -> observeBlock(update.getPos(), update.getBlockState().isAir());
            case ClientboundSectionBlocksUpdatePacket batch -> batch.runUpdates((pos, state) -> observeBlock(pos, state.isAir()));
            default -> {}
        }
    }

    private void observeBlock(BlockPos pos, boolean air) {
        if (pos.equals(confirmation.target())) trace.event(air ? TunnelTrace.Kind.SERVER_AIR : TunnelTrace.Kind.SERVER_SOLID);
        confirmation.observe(pos, air);
        recovery.observe(pos, air);
    }

    @EventHandler
    private void onServerPosition(ServerPositionChangeEvent event) {
        if (previewing || player == null || level != mc.level || privateWorld()) return;
        double squared = event.dx() * event.dx() + event.dy() * event.dy() + event.dz() * event.dz();
        if (squared > 0.01) stop("Stopped: the server moved your player.");
    }

    private boolean checkConfirmation() {
        confirmation.setTimeout(serverWaitSeconds.get() * 20);
        return switch (confirmation.tick(cell(confirmation.target()) == Cell.Air)) {
            case Mining -> true;
            case Waiting -> {
                trace.transition(TunnelTrace.Kind.WAITING);
                status = "Waiting for server";
                aimWhileWaiting();
                yield false;
            }
            case Confirmed -> {
                trace.event(TunnelTrace.Kind.CONFIRMED);
                boolean retryAfterAlternate = recovery.active() && recovery.alternatePending()
                    && confirmation.target().equals(recovery.alternate());
                recovery.confirmed(confirmation.target());
                if (retryAfterAlternate) trace.event(TunnelTrace.Kind.RETRY);
                confirmation.clear();
                yield true;
            }
            case Rejected -> {
                trace.event(TunnelTrace.Kind.REJECTED);
                if (recoverStall(confirmation.target())) yield true;
                stop("Stopped: the server did not accept the break.");
                yield false;
            }
            case Restored -> {
                trace.event(TunnelTrace.Kind.RESTORED);
                if (recoverStall(confirmation.target())) yield true;
                stop("Stopped: the block returned without server confirmation.");
                yield false;
            }
            case TimedOut -> {
                trace.event(TunnelTrace.Kind.TIMED_OUT);
                stop("Stopped: no server block update after %s seconds. Increase Server Wait Seconds if the connection is slow.", serverWaitSeconds.get());
                yield false;
            }
        };
    }

    /** Pre-align only; mining and walking remain blocked until the server confirms. */
    private void aimWhileWaiting() {
        if (!preAim.get() || next == null || recovery.active() || cell(confirmation.target()) != Cell.Air) return;
        BlockPos destination = position(next);
        boolean diamondPause = pauseOnDiamond.get() && !mineVisibleDiamonds.get() && visibleDiamond(destination) != null;
        BlockPos target = TunnelSteering.waitingTarget(confirmation.target(), destination, inspect(destination), false, diamondPause);
        if (target == null || obstructedByEntity(player.blockPosition(), destination) || reachableFace(target) == null) return;
        aimAtMiningTarget(target, player.getEyePosition(), false);
    }

    /** Only break a visible, safe block at the face or beside the player, then retry once. */
    private boolean startRecovery(BlockPos failed) {
        if (privateWorld() || recovery.active() || failed == null || next == null) return false;
        BlockPos destination = position(next);
        if (!failed.equals(destination) && !failed.equals(destination.above())) return false;
        Cell failedCell = cell(failed);
        if (failedCell != Cell.Mineable && failedCell != Cell.Diamond) return false;
        BlockPos here = player.blockPosition();
        BlockPos[] columns = {destination, here.relative(side), here.relative(side.getOpposite())};
        for (BlockPos column : columns) {
            for (BlockPos candidate : new BlockPos[] {column.above(), column}) {
                if (candidate.equals(failed) || cell(candidate) != Cell.Mineable || !inspect(column).usable()
                    || obstructedByEntity(here, column) || reachableFace(candidate) == null) continue;
                if (pauseOnDiamond.get() && !mineVisibleDiamonds.get() && visibleDiamond(column) != null) continue;
                if (!recovery.begin(failed, candidate, column)) return false;
                confirmation.clear();
                cancelMining();
                mineAt = walkTo = null;
                trace.event(TunnelTrace.Kind.ALTERNATE);
                status = "Recovering stalled block";
                info("Mining a nearby block before retrying %s.", failed.toShortString());
                return true;
            }
        }
        return false;
    }

    /** Reset vanilla mining once when there is no safe alternate at the tunnel face. */
    private boolean recoverStall(BlockPos failed) {
        if (startRecovery(failed)) return true;
        if (recovery.active() || failed == null || next == null || wallColumn != null) return false;
        BlockPos destination = position(next);
        Cell failedCell = cell(failed);
        if (failedCell != Cell.Mineable && failedCell != Cell.Diamond) return false;
        if ((!failed.equals(destination) && !failed.equals(destination.above()))
            || !recovery.beginRetry(failed)) return false;
        confirmation.clear();
        cancelMining();
        mineAt = walkTo = null;
        trace.event(TunnelTrace.Kind.RETRY);
        status = "Restarting stalled block";
        info("Restarting mining at %s once.", failed.toShortString());
        return true;
    }

    /** Returns true while recovery owns the current tick. */
    private boolean recoveryStep(BlockPos here) {
        if ((privateWorld() || recovery.originalAir()) && cell(recovery.original()) == Cell.Air) {
            confirmation.clear();
            cancelMining();
            recovery.clear();
            return false;
        }
        boolean alternate = recovery.alternatePending();
        BlockPos target = alternate ? recovery.alternate() : recovery.original();
        BlockPos column = alternate ? recovery.alternateColumn() : position(next);
        Cell targetCell = cell(target);
        Check columnCheck = inspect(column);
        if (targetCell == Cell.Unloaded || columnCheck == Check.Unloaded) {
            waitForChunk(column);
            return true;
        }
        if ((alternate ? targetCell != Cell.Mineable : targetCell != Cell.Mineable && targetCell != Cell.Diamond)
            || !columnCheck.usable() || obstructedByEntity(here, column) || reachableFace(target) == null) {
            stop("Stopped: recovery block is no longer safe or reachable.");
            return true;
        }
        if (alternate && pauseOnDiamond.get() && !mineVisibleDiamonds.get() && visibleDiamond(column) != null) {
            stop("Stopped: a diamond appeared near the recovery block.");
            return true;
        }
        chunkWait.clear();
        wallColumn = alternate ? column : null;
        mineAt = target;
        status = alternate ? "Mining alternate block" : "Retrying stalled block";
        return true;
    }

    private void updatePreview() {
        BlockPos start = mc.player.blockPosition();
        Direction heading = Direction.fromYRot(mc.player.getYRot());
        if (level == mc.level && player == mc.player && start.equals(origin) && heading == forward && ++previewTicks < 5) return;
        previewTicks = 0;
        level = mc.level;
        player = mc.player;
        origin = start;
        forward = heading;
        side = heading.getClockWise();
        // A preview is about loaded terrain, not a promise that a player or tool can walk or mine it.
        Check footing = inspect(start);
        if (footing != Check.Clear) {
            preview = null;
            status = "Preview: " + reason(footing);
            return;
        }
        var survey = terrainSurvey(true);
        preview = TunnelPreview.survey(length.get(), width.get(), detourLookAhead.get(), previewDistance.get(), routeCost(),
            step -> survey.column(position(step)),
            step -> pauseOnDiamond.get() && !mineVisibleDiamonds.get() && visibleDiamond(position(step)) != null);
        String progress = preview.advance() + " ahead, " + preview.blocksToMine() + " to mine, ~"
            + ((preview.estimatedTicks() + 19) / 20) + " s";
        status = preview.diamond() ? "Diamond pause after " + progress
            : preview.obstruction() != null ? "Preview: " + reason(preview.obstruction()) + " after " + progress
            : "Preview: " + progress;
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!previewing || preview == null || level != mc.level || player != mc.player || !available()) return;
        for (var mark : preview.marks()) {
            BlockPos pos = position(mark.step());
            Color color = switch (mark.kind()) {
                case Clear -> PREVIEW_CLEAR;
                case Dig -> PREVIEW_DIG;
                case Detour -> PREVIEW_DETOUR;
                case Hazard -> PREVIEW_HAZARD;
                case Diamond -> PREVIEW_DIAMOND;
            };
            double x = pos.getX(), y = pos.getY(), z = pos.getZ();
            double height = mark.kind() == TunnelPreview.Kind.Clear ? 0.15 : 1.92;
            event.depthRenderer.box(x + 0.08, y + 0.03, z + 0.08, x + 0.92, y + height, z + 0.92,
                color, color, ShapeMode.Lines, 0);
        }
    }

    /** Runs in place of vanilla's idle attack tick only while a checked mining target is pending. */
    public boolean mine(boolean attackHeld) {
        if (!isActive() || previewing || mineAt == null || !available() || level != mc.level || player != mc.player
            || mc.gui.screen() != null || !ready() || attackHeld || manualKeys() || conflictingControls()) return false;
        BlockPos destination = wallColumn == null ? position(next) : wallColumn;
        if (wallColumn == null && pauseForDiamond(destination)) return false;
        Check actual = inspect(destination);
        Check current = inspect(player.blockPosition());
        if (current == Check.Unloaded) {
            waitForCurrentTerrain(player.blockPosition());
            return true;
        }
        if (actual == Check.Unloaded) {
            waitForChunk(destination);
            return true;
        }
        if (current == Check.Clear && !actual.usable() && wallColumn == null && canReplan(player.blockPosition())) {
            // Let the next Pre tick select a new route; do not mine the changed column this tick.
            cancelMining();
            mineAt = null;
            return true;
        }
        Check expected = mineAt.equals(destination) ? Check.MineFeet : Check.MineHead;
        boolean recoveryAlternate = recovery.active() && recovery.alternatePending() && mineAt.equals(recovery.alternate());
        boolean safeTarget = recoveryAlternate ? actual.usable() && cell(mineAt) == Cell.Mineable
            : wallColumn == null ? actual == expected
            : mineVisibleDiamonds.get() && actual.usable() && cell(mineAt) == Cell.Diamond;
        if (current != Check.Clear || !safeTarget
            || obstructedByEntity(player.blockPosition(), destination)) {
            stop("Stopped: mining conditions changed.");
            return false;
        }
        trace.transition(null);
        var tool = player.getMainHandItem();
        // Vanilla's held attack does not continue block mining with a piercing weapon.
        if (tool.has(DataComponents.PIERCING_WEAPON)) {
            stop("Stopped: switch from the piercing weapon to a mining tool.");
            return false;
        }
        if (!player.isCreative() && TunnelToolSupply.nearlyBroken(tool)) {
            int slot = replaceWornTool.get()
                ? TunnelToolSupply.findSpare(tool, player.getInventory().getSelectedSlot(), player.getInventory()::getItem) : -1;
            if (slot < 0) {
                stop("Stopped to save the held tool%s.", replaceWornTool.get() ? "; no matching hotbar spare" : "");
                return false;
            }
            cancelMining();
            player.getInventory().setSelectedSlot(slot);
            ((IMultiPlayerGameMode) mc.gameMode).meteor$syncSelected();
            status = "Using spare tool";
            return true;
        }
        Vec3 eye = player.getEyePosition();
        if (reachableFace(mineAt) == null) {
            stop("Stopped: the next block is out of reach.");
            return false;
        }
        if (!mineAt.equals(ownedBreak)) {
            cancelMining();
        }
        if (!aimAtMiningTarget(mineAt, eye, recovery.active())) {
            status = "Aiming";
            return true;
        }
        var hit = level.clip(new ClipContext(eye, eye.add(player.getViewVector(1.0f).scale(player.blockInteractionRange())),
            ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(mineAt)) {
            stop("Stopped: the next block is no longer in sight.");
            return false;
        }
        if (!mineAt.equals(ownedBreak)) trace.event(TunnelTrace.Kind.MINING);
        ownedBreak = mineAt;
        if (++mineTicks > MINE_TIMEOUT) {
            if (recoverStall(mineAt)) return true;
            stop("Stopped: mining took too long. Check your tool.");
            return false;
        }
        boolean waitingForServer = !privateWorld();
        if (waitingForServer) confirmation.begin(mineAt);
        if (mc.gameMode.continueDestroyBlock(mineAt, hit.getDirection())) {
            player.swing(InteractionHand.MAIN_HAND, tool.getAttackAnimation(), false);
            // Minecraft 26.4.1's normal continued-attack path sends this after the swing.
            player.connection.send(ServerboundPunchPacket.INSTANCE);
        }
        if (cell(mineAt) == Cell.Air) {
            if (waitingForServer) {
                trace.transition(TunnelTrace.Kind.PREDICTED_AIR);
                confirmation.predictedAir();
            }
        } else {
            var gameMode = (MultiPlayerGameModeAccessor) mc.gameMode;
            boolean trackingTarget = mc.gameMode.isDestroying() && mineAt.equals(gameMode.meteor$getCurrentBreakingBlockPos());
            if (stall.observe(trackingTarget ? gameMode.meteor$getBreakingProgress() : 0)) {
                if (!recoverStall(mineAt)) stop("Stopped: mining stalled and no safe recovery remains.");
            }
        }
        return true;
    }

    private boolean aimAtMiningTarget(BlockPos block, Vec3 eye, boolean forceCenter) {
        Vec3 target = TunnelSteering.aimPoint(block, eye);
        var preferredHit = level.clip(new ClipContext(eye, target, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        boolean centerAim = forceCenter || preferredHit.getType() != HitResult.Type.BLOCK || !preferredHit.getBlockPos().equals(block);
        if (centerAim) target = Vec3.atCenterOf(block);
        var delta = target.subtract(eye);
        float targetYaw = yaw(delta.x, delta.z);
        float targetPitch = (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()));
        player.setYRot(TunnelSteering.yawStep(player.getYRot(), targetYaw, turnSpeed.get()));
        player.setXRot(TunnelSteering.pitchStep(player.getXRot(), targetPitch, turnSpeed.get()));
        float tolerance = centerAim ? 0.05f : 0.5f;
        return TunnelSteering.yawAligned(player.getYRot(), targetYaw, tolerance) && Math.abs(player.getXRot() - targetPitch) <= tolerance;
    }

    private boolean selectWallDiamond(BlockPos here) {
        return selectDiamondColumn(here, side) || selectDiamondColumn(here, side.getOpposite());
    }

    private boolean selectDiamondColumn(BlockPos here, Direction direction) {
        BlockPos column = here.relative(direction);
        BlockPos diamond = visibleDiamond(column);
        if (diamond == null || !inspect(column).usable() || obstructedByEntity(here, column)) return false;
        wallColumn = column;
        mineAt = diamond;
        status = "Mining exposed diamond";
        return true;
    }

    private BlockPos visibleDiamond(BlockPos feet) {
        return TunnelSafety.visibleDiamond(feet, this::cell, pos -> reachableFace(pos) != null);
    }

    private BlockHitResult reachableFace(BlockPos block) {
        Vec3 eye = player.getEyePosition();
        var hit = level.clip(new ClipContext(eye, Vec3.atCenterOf(block), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        double range = player.blockInteractionRange();
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(block)
            && eye.distanceToSqr(hit.getLocation()) <= range * range ? hit : null;
    }

    /** Supplies input for this tick without holding a key after the module stops. */
    public Input drive(Input input) {
        if (!isActive() || previewing || pausedAt != null || player == null || player != mc.player || level != mc.level || !available()
            || mc.gui.screen() != null || mc.isPaused() || !ready()) return input;
        if (movementInterrupts(input, raidCamera())) {
            stop("Manual movement took over.");
            return input;
        }
        if (releasingSneakForRaidUse()) return IDLE;
        if (walkTo == null) return SNEAK;
        Check current = inspect(player.blockPosition());
        Check destination = inspect(walkTo);
        if (current == Check.Unloaded) {
            waitForCurrentTerrain(player.blockPosition());
            return SNEAK;
        }
        if (destination == Check.Unloaded) {
            waitForChunk(walkTo);
            return SNEAK;
        }
        if (current == Check.Clear && !destination.usable() && canReplan(player.blockPosition())) {
            walkTo = null;
            return SNEAK;
        }
        if (current != Check.Clear || destination != Check.Clear || obstructedByEntity(player.blockPosition(), walkTo)) {
            stop("Stopped: walking conditions changed.");
            return SNEAK;
        }
        float targetYaw = yaw(walkTo.getX() + 0.5 - player.getX(), walkTo.getZ() + 0.5 - player.getZ());
        player.setYRot(TunnelSteering.yawStep(player.getYRot(), targetYaw, turnSpeed.get()));
        player.setXRot(TunnelSteering.pitchStep(player.getXRot(), 0, turnSpeed.get()));
        return TunnelSteering.yawAligned(player.getYRot(), targetYaw, 5) ? CREEP : SNEAK;
    }

    private static float yaw(double dx, double dz) { return (float) Math.toDegrees(Math.atan2(-dx, dz)); }

    static boolean movementInterrupts(Input input, boolean raidCamera) {
        return input.forward() || input.backward() || input.left() || input.right() || input.shift() || input.jump()
            || input.sprint() && !raidCamera;
    }

    private boolean centered(BlockPos pos) {
        return Math.hypot(player.getX() - pos.getX() - 0.5, player.getZ() - pos.getZ() - 0.5) <= CENTER_TOLERANCE;
    }

    private BlockPos position(TunnelRoute.Step step) {
        return origin.relative(forward, step.forward()).relative(side, step.side());
    }

    private Check inspect(BlockPos pos) { return TunnelSafety.inspect(pos, this::cell); }

    private Cell cell(BlockPos pos) {
        return cell(pos, null);
    }

    private Cell cell(BlockPos pos, @Nullable TunnelChunkSnapshot<LevelChunk> chunks) {
        if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)) return Cell.Unknown;
        var chunk = chunks == null ? loadedChunk(pos.getX() >> 4, pos.getZ() >> 4) : chunks.get(pos);
        if (chunk == null) return Cell.Unloaded;
        var state = chunk.getBlockState(pos);
        if (!state.getFluidState().isEmpty()) return Cell.Fluid;
        if (state.getBlock() instanceof FallingBlock || state.is(Blocks.DRAGON_EGG)) return Cell.Falling;
        if (state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)
            || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.POINTED_DRIPSTONE) || state.is(Blocks.TNT)
            || state.is(Blocks.SCAFFOLDING) || state.is(Blocks.CACTUS)) return Cell.Hazard;
        if (state.isAir()) return Cell.Air;
        if (state.is(Blocks.DIAMOND_ORE) || state.is(Blocks.DEEPSLATE_DIAMOND_ORE)) return Cell.Diamond;
        if (!Block.isShapeFullBlock(state.getCollisionShape(level, pos))) return Cell.Blocked;
        if (state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0) return Cell.Solid;
        return Cell.Mineable;
    }

    private boolean pauseForDiamond(BlockPos face) {
        if (!pauseOnDiamond.get() || mineVisibleDiamonds.get()) return false;
        BlockPos diamond = visibleDiamond(face);
        if (diamond == null) return false;
        pausedAt = diamond;
        mineAt = walkTo = null;
        cancelMining();
        confirmation.clear();
        trace.transition(TunnelTrace.Kind.DIAMOND_PAUSE);
        status = "Diamond pause";
        info("Diamond ore at %s. Mine it manually, then choose Resume Tunnel.", diamond.toShortString());
        return true;
    }

    private boolean obstructedByEntity(BlockPos here, BlockPos destination) {
        var area = new AABB(here).minmax(new AABB(destination)).expandTowards(0, 2, 0);
        return !level.getEntities(player, area, entity -> entity instanceof FallingBlockEntity
            || entity instanceof LivingEntity living && living.isAlive() && !living.isSpectator()).isEmpty();
    }

    private static String reason(Check check) {
        return switch (check) {
            case Fluid -> "lava or water";
            case FallingBlocks -> "falling blocks";
            case NoFloor -> "no solid floor";
            case Unloaded -> "chunk not loaded";
            case Unknown -> "terrain unavailable";
            default -> "blocked passage";
        };
    }

    private boolean privateWorld() {
        var server = mc.getSingleplayerServer();
        return server != null && !server.isPublished();
    }

    private boolean available() { return privateWorld() || allowMultiplayer.get() && mc.getConnection() != null; }

    private boolean ready() {
        return notReadyReason() == null;
    }

    private String notReadyReason() {
        if (mc.player == null || mc.gameMode == null) return "player or game mode is unavailable";
        var mode = mc.gameMode.getPlayerMode();
        if (mode != GameType.SURVIVAL && mode != GameType.CREATIVE) return "Survival or Creative mode is required";
        if (!mc.player.isAlive()) return "the player is not alive";
        if (!mc.player.onGround() && !supportedAtFloor()) return "stand on solid ground";
        if (mc.player.isInWater() || mc.player.isInLava()) return "leave the water or lava";
        if (mc.player.isOnFire()) return "the player is on fire";
        if (mc.player.isUsingItem()) return "stop using the held item";
        if (mc.player.isPassenger()) return "dismount first";
        if (mc.player.getAbilities().flying || mc.player.isFallFlying()) return "stop flying first";
        return null;
    }

    private boolean supportedAtFloor() {
        if (mc.level == null || mc.player == null) return false;
        BlockPos floor = mc.player.blockPosition().below();
        if (mc.level.isOutsideBuildHeight(floor) || !mc.level.getWorldBorder().isWithinBounds(floor)) return false;
        var chunk = mc.level.getChunkSource().getChunk(floor.getX() >> 4, floor.getZ() >> 4, ChunkStatus.FULL, false);
        if (chunk == null) return false;
        var state = chunk.getBlockState(floor);
        boolean fullFloor = state.getFluidState().isEmpty() && Block.isShapeFullBlock(state.getCollisionShape(mc.level, floor));
        return TunnelSafety.supportedAtFloor(mc.player.getY(), mc.player.getDeltaMovement().y, fullFloor);
    }

    private boolean manualKeys() {
        var keys = mc.options;
        return keys.keyUp.isDown() || keys.keyDown.isDown() || keys.keyLeft.isDown() || keys.keyRight.isDown()
            || keys.keyJump.isDown() || keys.keyShift.isDown() || keys.keySprint.isDown() && !raidCamera()
            || keys.keyUse.isDown() || keys.keyAttack.isDown();
    }

    private boolean conflictingControls() {
        return conflictingControl() != null;
    }

    private String conflictingControl() {
        var modules = Modules.get();
        if (modules.isActive(AutoWalk.class)) return "Auto Walk";
        if (modules.isActive(AutoClicker.class)) return "Auto Clicker";
        if (modules.isActive(AutoRtp.class)) return "Auto RTP";
        if (modules.isActive(WaypointWalker.class)) return "Waypoint Walker";
        if (modules.isActive(Freecam.class) && !raidCamera()) return "Freecam";
        if (modules.isActive(Flight.class)) return "Flight";
        if (modules.isActive(HighwayBuilder.class)) return "Highway Builder";
        if (modules.isActive(Nuker.class)) return "Nuker";
        if (modules.isActive(PacketMine.class)) return "Packet Mine";
        if (!privateWorld() && modules.isActive(SpeedMine.class)) return "Speed Mine";
        if (!privateWorld() && modules.isActive(VeinMiner.class)) return "Vein Miner";
        return PathManagers.get().isPathing() ? "pathing" : null;
    }

    private void cancelMining() {
        if (ownedBreak != null && player == mc.player && level == mc.level && mc.getConnection() != null
            && mc.gameMode != null && mc.gameMode.isDestroying()
            && ownedBreak.equals(((MultiPlayerGameModeAccessor) mc.gameMode).meteor$getCurrentBreakingBlockPos())) {
            mc.gameMode.stopDestroyBlock();
        }
        ownedBreak = null;
        mineTicks = 0;
        stall.clear();
    }

    private @Nullable LevelChunk loadedChunk(int x, int z) {
        return level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
    }

    private boolean hasLoadedChunk(ChunkPos pos) {
        return loadedChunk(pos.x(), pos.z()) != null;
    }

    private void waitForChunk(BlockPos column) {
        var inspected = TunnelSafety.inspectDetails(column, this::cell);
        waitForChunk(TunnelChunkWait.Dependency.forBlock(column, inspected.missingBlock()), null);
    }

    private void waitForChunk(TunnelChunkWait.Dependency dependency, TunnelRoute.@Nullable Step detourOrigin) {
        cancelMining();
        mineAt = walkTo = null;
        chunkWait.detourFrom(detourOrigin);
        int limitSeconds = chunkWaitSeconds.get();
        if (chunkWait.timedOut(dependency, limitSeconds)) {
            stop("Stopped: a required chunk did not load after %s seconds.", limitSeconds);
        } else {
            trace.transition(TunnelTrace.Kind.CHUNK_WAIT);
            ChunkPos chunk = dependency.chunk();
            String progress = chunkWait.elapsedSeconds() + (limitSeconds == 0 ? "s" : "/" + limitSeconds + "s");
            status = "Waiting for chunk (" + chunk.x() + ", " + chunk.z() + ") " + progress;
        }
    }

    private void waitForCurrentTerrain(BlockPos here) {
        if (cell(here.below()) == Cell.Unloaded) stop("Stopped: current floor is unavailable.");
        else waitForChunk(here);
    }

    private void stop(String reason, Object... args) {
        trace.finish(TunnelTrace.Kind.STOPPED);
        lastStop.record(mc.level, reason, args);
        disable();
        info(reason, args);
    }
}
