/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.widgets;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.entity.player.ClipAtLedgeEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.mixin.KeyMappingAccessor;
import meteordevelopment.meteorclient.mixininterface.IPlayPing;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.GuiKeyEvents;
import meteordevelopment.meteorclient.gui.WidgetScreen;
import meteordevelopment.meteorclient.events.meteor.KeyInputEvent;
import meteordevelopment.meteorclient.gui.menu.ModuleShortcutIndex;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.screens.ModuleCollectionsScreen;
import meteordevelopment.meteorclient.gui.screens.ModuleScreen;
import meteordevelopment.meteorclient.gui.screens.ModulesScreen;
import meteordevelopment.meteorclient.gui.screens.ModuleWorkspaceScreen;
import meteordevelopment.meteorclient.gui.themes.meteor.MeteorGuiTheme;
import meteordevelopment.meteorclient.gui.themes.meteor.widgets.V3HeaderSymbol;
import meteordevelopment.meteorclient.gui.themes.meteor.widgets.WV3InlineModule;
import meteordevelopment.meteorclient.gui.themes.meteor.widgets.WV3MenuBadge;
import meteordevelopment.meteorclient.gui.themes.meteor.widgets.WMeteorModule;
import meteordevelopment.meteorclient.gui.utils.Cell;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;
import meteordevelopment.meteorclient.gui.widgets.containers.WView;
import meteordevelopment.meteorclient.gui.widgets.containers.WWindow;
import meteordevelopment.meteorclient.gui.widgets.input.WSlider;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.gui.widgets.pressable.WCheckbox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WPressable;
import meteordevelopment.meteorclient.pathing.BaritoneUtils;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Settings;
import meteordevelopment.meteorclient.renderer.text.TextRenderer;
import meteordevelopment.meteorclient.renderer.text.VanillaTextRenderer;
import meteordevelopment.meteorclient.systems.config.Config;
import meteordevelopment.meteorclient.systems.hud.Hud;
import meteordevelopment.meteorclient.systems.hud.elements.MeteorTextHud;
import meteordevelopment.meteorclient.systems.hud.elements.StatusPanelHud;
import meteordevelopment.meteorclient.systems.hud.elements.TextHud;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.misc.Troubleshooting;
import meteordevelopment.meteorclient.systems.modules.misc.PlayerFinder;
import meteordevelopment.meteorclient.systems.modules.misc.AutoReconnect;
import meteordevelopment.meteorclient.systems.modules.combat.KillAura;
import meteordevelopment.meteorclient.systems.modules.movement.Scaffold;
import meteordevelopment.meteorclient.systems.modules.render.Freecam;
import meteordevelopment.meteorclient.systems.modules.render.RaidView;
import meteordevelopment.meteorclient.systems.modules.world.ChunkInsights;
import meteordevelopment.meteorclient.systems.modules.world.AutoTunneler;
import meteordevelopment.meteorclient.systems.modules.world.PlayerActivityScanner;
import meteordevelopment.meteorclient.systems.modules.world.SpawnerFinder;
import meteordevelopment.meteorclient.systems.modules.player.AutoRtp;
import meteordevelopment.meteorclient.systems.modules.player.AutoClicker;
import meteordevelopment.meteorclient.systems.modules.render.Zoom;
import meteordevelopment.meteorclient.systems.modules.render.ESP;
import meteordevelopment.meteorclient.systems.modules.render.StorageESP;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.meteorclient.utils.misc.MeteorStarscript;
import meteordevelopment.meteorclient.utils.misc.input.Input;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;

import java.util.List;

import static com.mojang.blaze3d.platform.InputConstants.KEY_F;
import static com.mojang.blaze3d.platform.InputConstants.KEY_G;
import static com.mojang.blaze3d.platform.InputConstants.MOD_CONTROL;
import static com.mojang.blaze3d.platform.InputConstants.MOD_SHIFT;
import static com.mojang.blaze3d.platform.InputConstants.MOD_SUPER;
import static com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT;
import static meteordevelopment.meteorclient.utils.Utils.getWindowHeight;
import static meteordevelopment.meteorclient.utils.Utils.getWindowWidth;

/** Runs inside an initialized client; the caller supplies the active theme. */
public final class GuiInteractionRegressionTest {
    public static void run(GuiTheme theme) throws Exception {
        check(meteordevelopment.meteorclient.utils.Utils.renderFrameId > 0, "the client has a render frame tick for ESP cache freshness");
        statusPanelSettingsAvailable();
        var markers = Modules.get().get(meteordevelopment.meteorclient.systems.modules.render.ServerMarker.class);
        check(markers != null && !markers.isActive(), "Server Marker is registered and off by default");
        check(net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.getGlobalReceivers()
            .contains(meteordevelopment.markers.ServerMarkerPayload.TYPE.id()), "the marker payload is registered in the loaded client");
        var esp = Modules.get().get(ESP.class);
        check(esp.settings.get("player-packet-reports") instanceof BoolSetting playerPackets && !playerPackets.get(),
            "unverified player packet reports are opt-in");
        var serverMarkers = esp.settings.get("server-markers", Boolean.class);
        check(serverMarkers != null && !serverMarkers.get(),
            "server marker visuals in ESP are opt-in");
        savedPingPresetUsesLatencyDisplay();
        playerActivityScannerGates(theme);
        freecamTunnelSettings();
        baseLeadDisplaySettings();
        playerFinderControls(theme);
        spawnerFinderControls(theme);
        autoRtpContinuesPastThirtyTrips();
        droppedItemFinderControls(theme);
        offscreenChildDoesNotHideFollowingChild();
        pointerCoordinatesAfterLayoutAndScroll(theme);
        releaseDuringTextInputClearsKeyState();
        scaffoldProtectsLedgesWithoutPlacementInput();
        tunnelerUnlimitedButton(theme);
        autoClickerReleasesOwnedInput();
        pausedAuraClearsTargets();
        auraResetsTimersAndDisconnectedSwap();
        auraSmoothPreset(theme);
        playerRadarPreset(theme);
        playerGlowPreset(theme);
        removedAccountAndProxyControls();
        troubleshootingReportWorksOutsideWorld(theme);
        scrollConsumesOnlyMovement(theme);
        expandedViewDoesNotCrash(theme);
        panelsRemainReachable(theme);
        settingResultsOpenWithoutToggling(theme);
        classicPanelStylesKeepModuleActions(theme);
        tooltipsFitDrawingMetrics(theme);
        v3GroupsCategoryPanels(theme);
        v3SearchAndFontFollowSettings(theme);
        v3HeaderSymbolsRespectSettings(theme);
        v3StacksPanelsByColumn(theme);
        v3InlineSettingsKeepToggleSeparate(theme);
        v3InlineRangesAndColors(theme);
        v3InlineReleaseOnlyRange(theme);
        v3UtilityPanelsRespectSetting(theme);
        v3BadgeRespectsStyleAndSetting(theme);
        settingFilterSurvivesRefresh(theme);
        conditionalModuleControlsRefresh(theme);
        moduleActivationRefreshesCustomControls(theme);
        colorResetKeepsOtherPreferences();
        workspaceDoesNotOverlapNavigation(theme);
        collectionPanelShowsSavedModulesWithoutToggling(theme);
        shortcutsRespectTheExistingResolver();
        compactSearchShowsTruncation(theme);
        workspaceSettingSearchOpensMatch(theme);
        workspaceExplainsMissingPathingModules(theme);
        rejectedSettingsReportFailure();
        zoomRestoresCameraOnGameLeft();
    }

    private static void statusPanelSettingsAvailable() {
        var info = Hud.get().infos.get("status-panel");
        check(info != null, "status panel must be available in the HUD editor");
        var panel = info.create();
        check(panel instanceof StatusPanelHud, "status panel must create the correct HUD element");
        var columns = panel.settings.get("columns", Integer.class);
        check(columns != null && columns.set(3) && columns.get() == 3, "status panel column setting must be adjustable");
        var camera = panel.settings.get("camera-coordinates", Boolean.class);
        check(camera != null && !camera.get() && camera.set(true) && camera.get(), "optional coordinates must be configurable");
        check(panel.settings.get("card-background") != null, "status panel card color must be configurable");
    }

    private static void savedPingPresetUsesLatencyDisplay() {
        check(IPlayPing.class.isAssignableFrom(ClientPacketListener.class), "the client play listener supports RTT probes");
        var original = (TextHud) MeteorTextHud.INFO.create();
        original.text.set("Ping: #1{ping}");
        var loaded = ((TextHud) MeteorTextHud.INFO.create()).fromTag(original.toTag());
        check("Ping: --".equals(MeteorStarscript.run(MeteorStarscript.compile(loaded.text.get()))),
            "the saved Ping preset upgrades and shows no measurement outside a world");
        original.text.set("Custom ping: {ping + 1}");
        loaded.fromTag(original.toTag());
        check(original.text.get().equals(loaded.text.get())
            && "Custom ping: 1".equals(MeteorStarscript.run(MeteorStarscript.compile(loaded.text.get()))),
            "custom ping scripts remain unchanged and numeric");
    }

    private static void freecamTunnelSettings() {
        var camera = Modules.get().get(Freecam.class);
        check(camera != null, "Freecam must be registered");
        var highlight = (BoolSetting) camera.settings.get("highlight-tunnels");
        var radius = (IntSetting) camera.settings.get("tunnel-scan-radius");
        check(highlight != null && !highlight.get() && radius != null && radius.get() == 4,
            "Freecam tunnel overlay is available with opt-in defaults");
        try {
            highlight.set(true);
            check(radius.set(0) && radius.set(32) && !radius.set(33), "tunnel scan supports all loaded chunks and a wider bounded radius");
            check(!camera.wantsTunnelOverlay(), "inactive Freecam does not scan tunnels");
        } finally {
            highlight.set(false);
            radius.set(4);
        }
    }

    private static void baseLeadDisplaySettings() {
        var insights = new ChunkInsights();
        var limit = (IntSetting) insights.settings.get("base-lead-display-limit");
        check(limit != null && limit.get() == 128 && limit.set(256) && !limit.set(257),
            "the base lead display supports more results and still has a fixed maximum");
    }

    private static void playerActivityScannerGates(GuiTheme theme) {
        check(Modules.get().get(PlayerActivityScanner.class) != null, "activity scanner must be registered");
        var scanner = new PlayerActivityScanner();
        check(scanner.getWidget(theme) != null, "activity scanner evidence widget must be available");
        var blocks = (BoolSetting) scanner.settings.get("block-updates");
        var breaks = (BoolSetting) scanner.settings.get("break-reports");
        var sounds = (BoolSetting) scanner.settings.get("storage-sounds");
        var actions = (BoolSetting) scanner.settings.get("storage-actions");
        var terrain = (BoolSetting) scanner.settings.get("chunk-insights-leads");
        var context = (BoolSetting) scanner.settings.get("packet-context");
        check(blocks != null && breaks != null && sounds != null && actions != null && terrain != null && context != null,
            "activity signal settings must exist");
        check(!scanner.wantsBlockUpdates() && !scanner.wantsBreakReports(), "inactive scanner requests no packet reports");
        check(!terrain.get(), "terrain survey integration is opt-in");
        try {
            scanner.enable();
            check(scanner.wantsBlockUpdates() && scanner.wantsBreakReports()
                && scanner.wantsStorageSounds() && scanner.wantsStorageActions(), "active scanner requests enabled sources");
            check(!scanner.wantsPacketContext(), "packet context is opt-in");
            context.set(true);
            check(scanner.wantsPacketContext(), "active scanner requests packet context when enabled");
            blocks.set(false);
            breaks.set(false);
            sounds.set(false);
            actions.set(false);
            check(!scanner.wantsBlockUpdates() && !scanner.wantsBreakReports()
                && !scanner.wantsStorageSounds() && !scanner.wantsStorageActions(), "disabled sources stop requesting packets");
        } finally {
            scanner.disable();
        }
        check(!scanner.wantsPacketContext(), "inactive scanner stops requesting context");
    }

    private static void playerFinderControls(GuiTheme theme) {
        check(Modules.get().get(PlayerFinder.class) != null, "player finder must be registered");
        var finder = new PlayerFinder();
        check(finder.getWidget(theme) != null, "player finder report widget must be available");
        check(finder.settings.get("search") != null && finder.settings.get("server-locator-reports") != null,
            "player finder exposes search and server locator options");
        check(finder.settings.get("remember-last-seen") != null && finder.settings.get("last-seen-markers") != null,
            "historical observations and their markers can be configured separately");
        var reports = (BoolSetting) finder.settings.get("unknown-break-reports");
        var positions = (BoolSetting) finder.settings.get("untracked-position-reports");
        check(reports != null && finder.settings.get("unknown-break-markers") != null, "unknown reports and markers are configurable");
        check(finder.settings.get("unknown-break-trails") != null, "unknown break trails are configurable");
        check(positions != null && finder.settings.get("untracked-position-markers") != null, "untracked positions are configurable");
        check(!finder.wantsUnknownBreakReports() && !finder.wantsUntrackedPositions(), "inactive finder requests no reports");
        finder.enable();
        try {
            check(finder.wantsUnknownBreakReports(), "active finder requests unknown break reports");
            check(finder.wantsUntrackedPositions(), "active finder requests untracked position reports");
            reports.set(false);
            positions.set(false);
            check(!finder.wantsUnknownBreakReports(), "disabled reports stop requesting packets");
            check(!finder.wantsUntrackedPositions(), "disabled positions stop requesting packets");
        } finally {
            finder.disable();
        }
    }

    private static void spawnerFinderControls(GuiTheme theme) {
        check(Modules.get().get(SpawnerFinder.class) != null, "spawner finder must be registered");
        var finder = new SpawnerFinder();
        check(finder.getWidget(theme) != null, "spawner finder report widget must be available");
        check(finder.settings.get("scan-loaded-block-states") instanceof BoolSetting terrain && terrain.get(),
            "full-height spawner detection is enabled by default");
        check(finder.settings.get("spawner-order").get().toString().equals("Nearest"),
            "the default spawner order retains nearest-first markers");
        check(finder.settings.get("spawner-data-reports") instanceof BoolSetting data && !data.get(),
            "standalone spawner data reports are opt-in");
        var events = (BoolSetting) finder.settings.get("server-events");
        var levelEvent = new ClientboundLevelEventPacket(LevelEvent.PARTICLES_TRIAL_SPAWNER_DETECT_PLAYER, BlockPos.ZERO, 2, false);
        var blockEvent = new ClientboundBlockEventPacket(BlockPos.ZERO, Blocks.SPAWNER, 1, 0);
        check(events != null && !finder.wantsWorldEvent(levelEvent) && !finder.wantsBlockEvent(blockEvent),
            "inactive finder requests no spawner packets");
        finder.enable();
        try {
            check(finder.wantsWorldEvent(levelEvent) && finder.wantsBlockEvent(blockEvent), "active finder requests relevant packets");
            check(!finder.wantsWorldEvent(new ClientboundLevelEventPacket(LevelEvent.PARTICLES_MOBBLOCK_SPAWN, BlockPos.ZERO, 0, true)),
                "global event positions are not requested");
            events.set(false);
            check(!finder.wantsWorldEvent(levelEvent) && !finder.wantsBlockEvent(blockEvent), "disabled events stop packet requests");
        } finally {
            finder.disable();
        }
    }

    private static void autoRtpContinuesPastThirtyTrips() throws Exception {
        var module = new AutoRtp();
        check(module.settings.get("trip-limit") == null, "trip limit setting must be removed");
        var legacySetting = new CompoundTag();
        legacySetting.putString("name", "trip-limit");
        legacySetting.putInt("value", 30);
        var settings = new ListTag();
        settings.add(legacySetting);
        var group = new CompoundTag();
        group.put("settings", settings);
        module.settings.getDefaultGroup().fromTag(group);

        module.enable();
        module.onActivate();
        try {
            var sessionField = AutoRtp.class.getDeclaredField("session");
            sessionField.setAccessible(true);
            Object session = sessionField.get(module);
            var finish = AutoRtp.class.getDeclaredMethod("finish", Object.class, String.class, boolean.class);
            finish.setAccessible(true);
            for (int i = 0; i < 35; i++) finish.invoke(module, session, null, true);
            var trips = AutoRtp.class.getDeclaredField("trips");
            trips.setAccessible(true);
            check(module.isActive() && trips.getLong(module) == 35, "Auto RTP must continue beyond 30 trips");
            trips.setLong(module, Integer.MAX_VALUE);
            finish.invoke(module, session, null, true);
            check(module.isActive() && trips.getLong(module) == (long) Integer.MAX_VALUE + 1,
                "the trip counter must not overflow at the integer limit");
        } finally {
            module.onDeactivate();
            module.disable();
        }
    }

    private static void droppedItemFinderControls(GuiTheme theme) {
        var esp = new ESP();
        var enabled = (BoolSetting) esp.settings.get("dropped-item-finder");
        var sampling = esp.settings.get("drop-sampling", ESP.DropSampling.class);
        var limit = esp.settings.get("drop-sample-limit", Integer.class);
        var displayLimit = esp.settings.get("drop-display-limit", Integer.class);
        var interval = esp.settings.get("drop-scan-interval", Integer.class);
        var beams = (BoolSetting) esp.settings.get("drop-beams");
        var countPanel = (BoolSetting) esp.settings.get("drop-count-panel");
        var packetReports = (BoolSetting) esp.settings.get("drop-packet-reports");
        var pickupReports = (BoolSetting) esp.settings.get("drop-pickup-reports");
        var order = esp.settings.get("drop-order", ESP.DropOrder.class);
        var labelScale = esp.settings.get("drop-label-scale", Double.class);
        var beamHeight = esp.settings.get("drop-beam-height", Integer.class);
        check(enabled != null && sampling != null && sampling.get() == ESP.DropSampling.Balanced,
            "drop finder offers balanced near and far sampling");
        check(limit != null && limit.get() == 512 && limit.set(4096) && limit.set(1024), "drop sample capacity supports existing and expanded bounds");
        check(displayLimit != null && displayLimit.get() == 64 && displayLimit.set(256) && displayLimit.set(128), "drop display limit supports denser scenes");
        check(order != null && order.get() == ESP.DropOrder.Balanced && order.set(ESP.DropOrder.Nearest), "balanced and nearest ordering are available");
        check(labelScale != null && labelScale.get() == 1.25 && labelScale.set(2.0), "item label size is configurable");
        check(beamHeight != null && beamHeight.get() == 8 && beamHeight.set(32), "item beam height is configurable");
        check(interval != null && interval.get() == 3, "the default drop scan interval is three ticks");
        check(beams != null && beams.get() && countPanel != null && countPanel.get(), "drop beams and count panel default to enabled");
        check(packetReports != null && packetReports.get(), "packet reports default to enabled");
        check(pickupReports != null && pickupReports.get() && !esp.wantsDropPickupReports(), "inactive ESP does not request pickup reports");
        check(!esp.wantsDroppedItemUpdates(), "inactive ESP does not request item metadata");
        check(!esp.wantsDropSpawnReports(), "inactive ESP does not receive spawn reports");
        esp.enable();
        try {
            enabled.set(true);
            check(esp.wantsDroppedItemUpdates(), "enabled drop finder requests item metadata");
            check(esp.wantsDropSpawnReports(), "enabled drop finder requests spawn reports");
            check(esp.wantsDropPickupReports(), "enabled drop finder requests pickup reports");
            pickupReports.set(false);
            check(!esp.wantsDropPickupReports() && esp.wantsDroppedItemUpdates(), "pickup reports can be disabled independently");
            packetReports.set(false);
            check(!esp.wantsDropSpawnReports() && esp.wantsDroppedItemUpdates(), "packet reports can be disabled independently");
            check(sampling.set(ESP.DropSampling.Nearest), "nearest-only sampling remains selectable");
            var range = esp.settings.get("drop-range", Integer.class);
            var minimum = esp.settings.get("drop-minimum-distance", Integer.class);
            var height = esp.settings.get("drop-height", Integer.class);
            check(range.set(100) && minimum.set(20) && height.set(30), "range filters are configurable");
            var allDistances = findButton(esp.getWidget(theme), "All distances / heights");
            check(allDistances != null && allDistances.action != null, "maximum range action is available");
            allDistances.action.run();
            check(range.get() == 0 && minimum.get() == 0 && height.get() == 0, "range action includes every distance and height");
            enabled.set(false);
            check(!esp.wantsDroppedItemUpdates(), "disabled drop finder stops requesting item metadata");
        } finally {
            esp.disable();
        }

        var rtp = new AutoRtp();
        var range = rtp.settings.get("item-range", Integer.class);
        var stopOnItem = (BoolSetting) rtp.settings.get("stop-on-item");
        check(range != null && range.get() == 0, "new Auto RTP configurations search all received item distances");
        rtp.enable();
        try {
            stopOnItem.set(true);
            check(rtp.wantsItemUpdates(), "enabled item survey requests item metadata");
            stopOnItem.set(false);
            check(!rtp.wantsItemUpdates(), "disabled item survey stops requesting item metadata");
        } finally {
            rtp.disable();
        }
    }

    private static void removedAccountAndProxyControls() {
        for (String name : List.of("accounts-button", "account-status", "proxies-button", "proxy-status")) {
            check(Config.get().settings.get(name) == null, "removed account and proxy controls must not appear in settings");
        }
        for (String name : List.of("meteordevelopment.meteorclient.systems.accounts.Accounts",
            "meteordevelopment.meteorclient.systems.proxies.Proxies",
            "meteordevelopment.meteorclient.mixin.JoinMultiplayerScreenMixin")) {
            try {
                Class.forName(name);
                throw new AssertionError("removed account or proxy feature is still packaged: " + name);
            } catch (ClassNotFoundException expected) {
                // The launcher account is managed by Minecraft, not the removed account manager.
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void pausedAuraClearsTargets() throws Exception {
        KillAura aura = new KillAura();
        var targetsField = KillAura.class.getDeclaredField("targets");
        var stop = KillAura.class.getDeclaredMethod("stopAttacking");
        targetsField.setAccessible(true);
        stop.setAccessible(true);
        var targets = (List<net.minecraft.world.entity.Entity>) targetsField.get(aura);
        // A sentinel is sufficient to test the stop transition without creating a world entity.
        targets.add(null);
        aura.attacking = true;
        stop.invoke(aura);
        check(!aura.attacking && targets.isEmpty() && aura.getTarget() == null && aura.getInfoString() == null,
            "pausing an attacking aura must clear the target exposed to Criticals and HUD consumers");
        targets.add(null);
        stop.invoke(aura);
        check(targets.isEmpty(), "stale candidates must also clear if the aura had already stopped");
    }

    private static void auraResetsTimersAndDisconnectedSwap() throws Exception {
        var aura = new KillAura();
        var hit = KillAura.class.getDeclaredField("hitTimer");
        var switching = KillAura.class.getDeclaredField("switchTimer");
        hit.setAccessible(true);
        switching.setAccessible(true);
        hit.setInt(aura, 9);
        switching.setInt(aura, 7);
        aura.onActivate();
        check(hit.getInt(aura) == 0 && switching.getInt(aura) == 0,
            "a new activation must not inherit timers from an earlier world");
        check(MeteorClient.mc.player == null && MeteorClient.mc.gameMode == null,
            "disconnected swap fixture must run outside a world");
        int oldSlot = KillAura.previousSlot;
        var autoSwitch = (BoolSetting) aura.settings.get("auto-switch");
        var swapBack = (BoolSetting) aura.settings.get("swap-back");
        try {
            autoSwitch.set(true);
            swapBack.set(true);
            aura.swapped = true;
            KillAura.previousSlot = 2;
            var stop = KillAura.class.getDeclaredMethod("stopAttacking");
            stop.setAccessible(true);
            stop.invoke(aura);
            check(!aura.swapped && KillAura.previousSlot == -1,
                "disconnect cleanup must discard a pending swap without a player or game mode");
        } finally {
            KillAura.previousSlot = oldSlot;
        }
    }

    private static void auraSmoothPreset(GuiTheme theme) throws Exception {
        var aura = new KillAura();
        var generation = KillAura.class.getDeclaredField("attackGeneration");
        generation.setAccessible(true);
        long before = generation.getLong(aura);
        WButton preset = findButton(aura.getWidget(theme), "Apply Smooth Preset");
        check(preset != null && preset.action != null, "the smooth preset must be available in Kill Aura settings");
        preset.action.run();
        check(aura.settings.get("rotate").get() == KillAura.RotationMode.Smooth
                && aura.settings.get("smooth-turn-speed").get().equals(18)
                && aura.settings.get("smooth-ease-percent").get().equals(60)
                && aura.settings.get("smooth-hitbox-aim").get().equals(true)
                && aura.settings.get("retain-primary-target").get().equals(true)
                && aura.settings.get("natural-pacing").get().equals(true)
                && aura.settings.get("pacing-max-extra-ticks").get().equals(2)
                && aura.settings.get("custom-delay").get().equals(false),
            "the preset applies the displayed aim, retention, and cooldown settings");
        check(generation.getLong(aura) == before + 1 && !aura.attacking,
            "applying a preset invalidates pending attacks");
    }

    private static void playerRadarPreset(GuiTheme theme) {
        var esp = new ESP();
        var selected = (meteordevelopment.meteorclient.settings.EntityTypeListSetting) esp.settings.get("entities");
        selected.set(java.util.Set.of(net.minecraft.world.entity.EntityTypes.ZOMBIE));
        check(esp.settings.get("radar-style").get() == ESP.RadarStyle.Modern, "new radar defaults to the circular style");
        check(esp.settings.get("radar-style").parse("Classic"), "the original radar style must remain selectable");
        WButton preset = findButton(esp.getWidget(theme), "Set Up Player Radar");
        check(preset != null && preset.action != null, "player radar setup must be available in ESP settings");
        preset.action.run();
        check(esp.settings.get("entity-radar").get().equals(true)
                && esp.settings.get("radar-range").get().equals(256)
                && esp.settings.get("radar-height").get().equals(0)
                && esp.settings.get("radar-players-only").get().equals(true)
                && esp.settings.get("radar-lowest-player").get().equals(true)
                && esp.settings.get("radar-style").get() == ESP.RadarStyle.Classic,
            "the radar setup includes players at any height and shows the lowest drawn player");
        check(selected.get().contains(net.minecraft.world.entity.EntityTypes.PLAYER)
                && selected.get().contains(net.minecraft.world.entity.EntityTypes.ZOMBIE),
            "radar setup adds players without removing existing ESP selections");
        check(esp.settings.get("radar-range").parse("1024"), "radar supports the extended horizontal range");
    }

    private static void playerGlowPreset(GuiTheme theme) {
        var esp = new ESP();
        check(esp.mode.get() == ESP.Mode.Glow, "a new ESP configuration defaults to Glow");
        esp.mode.set(ESP.Mode.Box);
        var restored = new ESP();
        restored.fromTag(esp.toTag());
        check(restored.mode.get() == ESP.Mode.Box, "an explicitly saved nondefault mode is preserved");
        var selected = (meteordevelopment.meteorclient.settings.EntityTypeListSetting) esp.settings.get("entities");
        selected.set(java.util.Set.of(net.minecraft.world.entity.EntityTypes.ZOMBIE));
        esp.settings.get("entity-radar").parse("true");
        esp.settings.get("live-render-range").parse("32");
        esp.softGlow.set(false);
        WButton preset = findButton(esp.getWidget(theme), "Set Up Player Glow");
        check(preset != null && preset.action != null, "player glow setup must be available in ESP settings");
        preset.action.run();
        check(esp.mode.get() == ESP.Mode.Glow && esp.softGlow.get()
                && esp.settings.get("live-render-range").get().equals(0)
                && esp.settings.get("entity-radar").get().equals(false),
            "glow setup selects the halo and removes the radar and extra range limit");
        check(selected.get().contains(net.minecraft.world.entity.EntityTypes.PLAYER)
                && selected.get().contains(net.minecraft.world.entity.EntityTypes.ZOMBIE) && !esp.isActive(),
            "glow setup adds players without removing other selections or enabling the module");
    }

    private static void troubleshootingReportWorksOutsideWorld(GuiTheme theme) throws Exception {
        check(MeteorClient.mc.level == null && MeteorClient.mc.player == null, "report fixture must run outside a world");
        var module = new Troubleshooting();
        check(module.runInMainMenu && !module.serialize, "capture is available in the menu and does not persist across restarts");
        WWidget widget = module.getWidget(theme);
        WButton copy = findButton(widget, "Copy report");
        check(copy != null && copy.action != null && findButton(widget, "Copy latest crash report") != null,
            "the title-screen report and crash controls must be available");
        String oldClipboard = MeteorClient.mc.keyboardHandler.getClipboard();
        java.nio.file.Path crashDirectory = MeteorClient.mc.gameDirectory.toPath().resolve("crash-reports");
        java.nio.file.Files.createDirectories(crashDirectory);
        java.nio.file.Path synthetic = java.nio.file.Files.createTempFile(crashDirectory, "troubleshooting-probe-", ".txt");
        try {
            copy.action.run();
            String report = MeteorClient.mc.keyboardHandler.getClipboard();
            check(report.contains("Capture: Capture is off.") && report.contains("Current world: none")
                    && report.contains("Storage ESP:") && report.contains("Chunk Insights:"),
                "a report can be copied safely without a world or connection");
            check(report.contains("Java: " + Runtime.version().feature() + ".") && !report.contains("Java: [ip]"),
                "a numeric Java version must not be redacted as an IP address");
            long latest = System.currentTimeMillis();
            try (var paths = java.nio.file.Files.newDirectoryStream(crashDirectory, "*.txt")) {
                for (var path : paths) latest = Math.max(latest,
                    java.nio.file.Files.getLastModifiedTime(path, java.nio.file.LinkOption.NOFOLLOW_LINKS).toMillis());
            }
            java.nio.file.Files.writeString(synthetic, "TROUBLESHOOTING_CRASH_PROBE 192.0.2.42");
            java.nio.file.Files.setLastModifiedTime(synthetic, java.nio.file.attribute.FileTime.fromMillis(latest + 1000));
            WButton crash = findButton(widget, "Copy latest crash report");
            crash.action.run();
            String crashText = MeteorClient.mc.keyboardHandler.getClipboard();
            check(crashText.contains("TROUBLESHOOTING_CRASH_PROBE") && !crashText.contains("192.0.2.42"),
                "the title-screen crash action must copy the newest report and redact known addresses");
        } finally {
            java.nio.file.Files.deleteIfExists(synthetic);
            MeteorClient.mc.keyboardHandler.setClipboard(oldClipboard);
        }
    }

    @SuppressWarnings("unchecked")
    private static void autoClickerReleasesOwnedInput() throws Exception {
        var clicker = new AutoClicker();
        var leftMode = (meteordevelopment.meteorclient.settings.EnumSetting<AutoClicker.Mode>) clicker.settings.get("mode-left");
        var rightMode = (meteordevelopment.meteorclient.settings.EnumSetting<AutoClicker.Mode>) clicker.settings.get("mode-right");
        var inScreens = (BoolSetting) clicker.settings.get("while-in-screens");
        var attack = MeteorClient.mc.options.keyAttack;
        var use = MeteorClient.mc.options.keyUse;
        var attackKey = ((KeyMappingAccessor) attack).meteor$getKey();
        var useKey = ((KeyMappingAccessor) use).meteor$getKey();
        boolean oldAttack = attack.isDown(), oldUse = use.isDown();
        var tick = AutoClicker.class.getDeclaredMethod("onTick", TickEvent.Post.class);
        var leave = AutoClicker.class.getDeclaredMethod("onGameLeft", GameLeftEvent.class);
        tick.setAccessible(true);
        leave.setAccessible(true);
        try {
            check(MeteorClient.mc.gui.screen() != null, "the fixture must have a screen open");
            check(attackKey.getType() == com.mojang.blaze3d.platform.InputConstants.Type.MOUSE
                && useKey.getType() == com.mojang.blaze3d.platform.InputConstants.Type.MOUSE,
                "fixture requires mouse bindings for attack and use");
            Input.setButtonState(attackKey.getValue(), false);
            Input.setButtonState(useKey.getValue(), false);
            leftMode.set(AutoClicker.Mode.Hold);
            rightMode.set(AutoClicker.Mode.Hold);
            var report = new StringBuilder();
            clicker.appendTroubleshootingReport(report);
            check(report.toString().contains("left mode/delay: Hold/2")
                && report.toString().contains("right mode/delay: Hold/2")
                && report.toString().contains("mine from player in Freecam: true"),
                "the report must identify clicker modes and Freecam targeting");
            clicker.onActivate();
            tick.invoke(clicker, TickEvent.Post.get());
            check(attack.isDown() && use.isDown(), "hold mode must press both inputs");

            inScreens.set(false);
            tick.invoke(clicker, TickEvent.Post.get());
            check(!attack.isDown() && !use.isDown(), "pausing for a screen must release owned inputs");
            inScreens.set(true);
            tick.invoke(clicker, TickEvent.Post.get());
            check(attack.isDown() && use.isDown(), "hold mode must resume after the pause");

            Input.setButtonState(attackKey.getValue(), true);
            leftMode.set(AutoClicker.Mode.Disabled);
            rightMode.set(AutoClicker.Mode.Press);
            check(attack.isDown(), "changing modes must preserve a physically held attack");
            check(!use.isDown(), "changing modes must release synthetic use");
            Input.setButtonState(attackKey.getValue(), false);
            attack.setDown(false);
            leftMode.set(AutoClicker.Mode.Hold);
            rightMode.set(AutoClicker.Mode.Hold);
            tick.invoke(clicker, TickEvent.Post.get());
            leave.invoke(clicker, GameLeftEvent.get());
            check(!attack.isDown() && !use.isDown(), "leaving the world must release both holds");

            attack.setDown(true);
            clicker.onDeactivate();
            check(attack.isDown(), "deactivation must not clear an input the module no longer owns");
        } finally {
            clicker.onDeactivate();
            Input.setButtonState(attackKey.getValue(), false);
            Input.setButtonState(useKey.getValue(), false);
            attack.setDown(oldAttack);
            use.setDown(oldUse);
        }
    }

    private static void rejectedSettingsReportFailure() {
        int[] changes = {0};
        var setting = new IntSetting.Builder().name("test-range").defaultValue(5)
            .range(1, 10).onChanged(value -> changes[0]++).build();
        check(!setting.parse("0") && !setting.parse("invalid"), "invalid values must report failure");
        check(setting.get() == 5 && changes[0] == 0, "invalid values must not change settings");
        check(setting.parse("8") && setting.get() == 8 && changes[0] == 1,
            "valid values must still apply and notify listeners");
    }

    private static void zoomRestoresCameraOnGameLeft() throws Exception {
        var options = MeteorClient.mc.options;
        boolean previousSmooth = options.smoothCamera;
        double previousSensitivity = options.sensitivity().get();
        var zoom = new Zoom();
        var tick = Zoom.class.getDeclaredMethod("onTick", TickEvent.Post.class);
        tick.setAccessible(true);
        try {
            options.smoothCamera = true;
            options.sensitivity().set(0.45);
            zoom.onActivate();
            tick.invoke(zoom, TickEvent.Post.get());
            check(!options.smoothCamera, "Zoom should temporarily control the camera");
            options.sensitivity().set(0.15);
            MeteorClient.EVENT_BUS.post(GameLeftEvent.get());
            check(options.smoothCamera && options.sensitivity().get() == 0.45,
                "leaving a world must restore the previous camera settings");

            options.sensitivity().set(0.65);
            zoom.onActivate();
            options.sensitivity().set(0.2);
            MeteorClient.EVENT_BUS.post(GameLeftEvent.get());
            check(options.sensitivity().get() == 0.65, "Zoom must capture fresh settings after reconnect");
        } finally {
            MeteorClient.EVENT_BUS.unsubscribe(zoom);
            options.smoothCamera = previousSmooth;
            options.sensitivity().set(previousSensitivity);
        }
    }

    private static void tooltipsFitDrawingMetrics(GuiTheme theme) {
        if (!(theme instanceof MeteorGuiTheme meteor)) return;
        var previousStyle = meteor.classicPanelStyle.get();
        boolean previousPanels = meteor.classicPanels.get(), previousPixel = meteor.v3PixelFont.get();
        boolean previousCustom = Config.get().customFont.get();
        try {
            meteor.classicPanels.set(true);
            meteor.classicPanelStyle.set(MeteorGuiTheme.ClassicPanelStyle.V3);
            Config.get().customFont.set(true);
            for (boolean pixel : new boolean[] {true, false}) {
                meteor.v3PixelFont.set(pixel);
                var tooltip = theme.tooltip("Collectible Watch\nHighlights tracked item frames containing selected items.\nLeft click: toggle · +: quick settings\nRight click: all settings");
                tooltip.init();
                tooltip.calculateSize();
                check(tooltip.cells.getFirst().widget() instanceof WMultiLabel, "tooltip needs a wrapped label");
                WMultiLabel label = (WMultiLabel) tooltip.cells.getFirst().widget();
                TextRenderer text = theme.textRenderer();
                check(!text.isBuilding(), "measurement must release the text renderer");
                text.begin(null, theme.scale(1), true, false);
                try {
                    for (String line : label.lines) check(label.width + 1 >= text.getWidth(line), "tooltip text must fit its width");
                    check(label.height + 1 >= label.lines.size() * text.getHeight(), "tooltip text must fit its height");
                } finally {
                    text.end();
                }
            }
        } finally {
            Config.get().customFont.set(previousCustom);
            meteor.v3PixelFont.set(previousPixel);
            meteor.classicPanelStyle.set(previousStyle);
            meteor.classicPanels.set(previousPanels);
        }
    }

    private static void v3BadgeRespectsStyleAndSetting(GuiTheme theme) throws Exception {
        if (!(theme instanceof MeteorGuiTheme meteor)) return;
        var previousStyle = meteor.classicPanelStyle.get();
        boolean previousPanels = meteor.classicPanels.get(), previousBadge = meteor.v3MenuBadge.get();
        try {
            meteor.classicPanels.set(true);
            meteor.classicPanelStyle.set(MeteorGuiTheme.ClassicPanelStyle.V3);
            meteor.v3MenuBadge.set(true);
            check(hasMenuBadge(theme), "V3 menu must include the client badge");
            meteor.v3MenuBadge.set(false);
            check(!hasMenuBadge(theme), "menu badge must respect its setting");
            meteor.v3MenuBadge.set(true);
            meteor.classicPanelStyle.set(MeteorGuiTheme.ClassicPanelStyle.Original);
            check(!hasMenuBadge(theme), "original style must not gain a V3 badge");
        } finally {
            meteor.v3MenuBadge.set(previousBadge);
            meteor.classicPanelStyle.set(previousStyle);
            meteor.classicPanels.set(previousPanels);
        }
    }

    private static boolean hasMenuBadge(GuiTheme theme) throws Exception {
        var screen = new ModulesScreen(theme);
        screen.initWidgets();
        var rootField = WidgetScreen.class.getDeclaredField("root");
        rootField.setAccessible(true);
        var root = (WContainer) rootField.get(screen);
        for (Cell<?> cell : root.cells) if (cell.widget() instanceof WV3MenuBadge) return true;
        return false;
    }

    private static void v3InlineSettingsKeepToggleSeparate(GuiTheme theme) {
        if (!(theme instanceof MeteorGuiTheme meteor)) return;
        var previousStyle = meteor.classicPanelStyle.get();
        boolean previousPanels = meteor.classicPanels.get();
        Module probe = new Module(Categories.Misc, "inline-probe", "Temporary GUI test") {};
        var first = probe.settings.getDefaultGroup().add(new BoolSetting.Builder().name("first").defaultValue(false).build());
        probe.settings.getDefaultGroup().add(new BoolSetting.Builder().name("dependent").defaultValue(false).visible(first::get).build());
        var decimal = probe.settings.getDefaultGroup().add(new DoubleSetting.Builder().name("amount").defaultValue(2).sliderRange(0, 10).onSliderRelease().build());
        try {
            meteor.classicPanels.set(true);
            meteor.classicPanelStyle.set(MeteorGuiTheme.ClassicPanelStyle.V3);
            var inline = new WV3InlineModule(probe);
            inline.theme = theme;
            inline.init();
            inline.calculateSize();
            inline.calculateWidgetPositions();
            WWidget row = inline.cells.getFirst().widget();
            double right = row.x + row.width - theme.scale(4);
            double middle = row.y + row.height / 2;
            row.mouseMoved(right, middle, right, middle);
            var click = new MouseButtonEvent(right, middle, new MouseButtonInfo(MOUSE_BUTTON_LEFT, 0));
            check(row.mouseClicked(click, false), "plus must receive a click");
            row.mouseReleased(click);
            inline.refreshIfNeeded();
            check(!probe.isActive() && inline.cells.size() == 2, "plus must expand settings without toggling the module");
            inline.calculateSize();
            inline.calculateWidgetPositions();
            WCheckbox box = firstCheckbox(inline);
            check(box != null, "inline boolean must be present");
            double bx = box.x + box.width / 2, by = box.y + box.height / 2;
            box.mouseMoved(bx, by, bx, by);
            var toggle = new MouseButtonEvent(bx, by, new MouseButtonInfo(MOUSE_BUTTON_LEFT, 0));
            box.mouseClicked(toggle, false);
            box.mouseReleased(toggle);
            inline.refreshIfNeeded();
            check(first.get(), "quick control must update its setting");
            check(countCheckboxes(inline) == 2, "dependent quick control must become visible");
            inline.calculateSize();
            inline.calculateWidgetPositions();
            WSlider slider = firstSlider(inline);
            check(slider != null, "numeric quick control must be present");
            double sx = slider.x + slider.width * 0.8, sy = slider.y + slider.height / 2;
            slider.mouseMoved(sx, sy, sx, sy);
            var drag = new MouseButtonEvent(sx, sy, new MouseButtonInfo(MOUSE_BUTTON_LEFT, 0));
            slider.mouseClicked(drag, false);
            check(decimal.get() == 2, "release-only setting must not update on press");
            slider.mouseReleased(drag);
            check(decimal.get() > 2, "slider release must update the setting");
            inline.refreshIfNeeded();
            inline.calculateSize();
            inline.calculateWidgetPositions();
            row = inline.cells.getFirst().widget();
            double left = row.x + theme.scale(4);
            middle = row.y + row.height / 2;
            row.mouseMoved(left, middle, left, middle);
            click = new MouseButtonEvent(left, middle, new MouseButtonInfo(MOUSE_BUTTON_LEFT, 0));
            row.mouseClicked(click, false);
            row.mouseReleased(click);
            check(probe.isActive(), "module row must still toggle independently of plus");
        } finally {
            if (probe.isActive()) probe.toggle();
            meteor.classicPanelStyle.set(previousStyle);
            meteor.classicPanels.set(previousPanels);
        }
    }

    private static WCheckbox firstCheckbox(WWidget widget) {
        if (widget instanceof WCheckbox box) return box;
        if (widget instanceof WContainer container) {
            for (Cell<?> cell : container.cells) {
                WCheckbox found = firstCheckbox(cell.widget());
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void v3InlineRangesAndColors(GuiTheme theme) {
        if (!(theme instanceof MeteorGuiTheme meteor)) return;
        var oldStyle = meteor.classicPanelStyle.get();
        boolean oldPanels = meteor.classicPanels.get();
        Module probe = new Module(Categories.Combat, "triggerbot", "Temporary GUI test") {};
        var group = probe.settings.getDefaultGroup();
        for (int i = 0; i < 9; i++) group.add(new BoolSetting.Builder().name("toggle-" + i).defaultValue(false).build());
        int[] notifications = {0};
        var low = group.add(new IntSetting.Builder().name("mouse-over-delay-min").defaultValue(2).range(0, 10).sliderRange(0, 10).onChanged(_ -> notifications[0]++).build());
        var high = group.add(new IntSetting.Builder().name("mouse-over-delay-max").defaultValue(8).range(0, 10).sliderRange(0, 10).onChanged(_ -> notifications[0]++).build());
        var color = group.add(new ColorSetting.Builder().name("color").defaultValue(new SettingColor(204, 102, 51, 77)).onChanged(_ -> notifications[0]++).build());
        try {
            meteor.classicPanels.set(true);
            meteor.classicPanelStyle.set(MeteorGuiTheme.ClassicPanelStyle.V3);
            var inline = new WV3InlineModule(probe);
            inline.theme = theme;
            inline.init();
            inline.calculateSize();
            inline.calculateWidgetPositions();
            WWidget row = inline.cells.getFirst().widget();
            clickWidget(row, 0.97);
            inline.refreshIfNeeded();
            WButton next = findButton(inline, ">");
            check(next != null, "long quick settings need a next page");
            next.action.run();
            inline.refreshIfNeeded();
            inline.calculateSize();
            inline.calculateWidgetPositions();
            WWidget range = findWidget(inline, "QuickRange");
            check(range != null, "documented min/max pair must share a range control");
            clickWidget(range, 0.1);
            check(low.get() == 1 && high.get() == 8, "left range handle must update only the minimum");
            inline.refreshIfNeeded();
            inline.calculateSize();
            inline.calculateWidgetPositions();
            range = findWidget(inline, "QuickRange");
            clickWidget(range, 0.9);
            check(low.get() == 1 && high.get() == 9, "right range handle must update only the maximum");
            inline.refreshIfNeeded();
            inline.calculateSize();
            inline.calculateWidgetPositions();
            WWidget hue = findWidget(inline, "QuickHueSlider");
            check(hue != null, "color setting must expose a hue bar");
            clickWidget(hue, 0.55);
            check(color.get().a == 77 && color.get().g > color.get().r && notifications[0] >= 3,
                "hue adjustment must preserve alpha and notify the setting");
            color.get().rainbow = true;
            inline.refreshIfNeeded();
            check(findWidget(inline, "QuickHueSlider") == null && findButton(inline, "Edit") != null,
                "rainbow colors must use the full editor instead of an ineffective hue bar");
            low.set(10);
            high.set(5);
            inline.refreshIfNeeded();
            check(findWidget(inline, "QuickRange") == null && low.get() == 10 && high.get() == 5,
                "inverted existing values must remain unchanged and use individual controls");
        } finally {
            meteor.classicPanelStyle.set(oldStyle);
            meteor.classicPanels.set(oldPanels);
        }
    }

    private static WWidget findWidget(WWidget widget, String simpleName) {
        if (widget.getClass().getSimpleName().equals(simpleName)) return widget;
        if (widget instanceof WContainer container) {
            for (Cell<?> cell : container.cells) {
                WWidget found = findWidget(cell.widget(), simpleName);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void clickWidget(WWidget widget, double fraction) {
        double x = widget.x + widget.width * fraction, y = widget.y + widget.height / 2;
        widget.mouseMoved(x, y, x, y);
        var click = new MouseButtonEvent(x, y, new MouseButtonInfo(MOUSE_BUTTON_LEFT, 0));
        check(widget.mouseClicked(click, false), "widget must accept its click");
        widget.mouseReleased(click);
    }

    private static void v3InlineReleaseOnlyRange(GuiTheme theme) {
        if (!(theme instanceof MeteorGuiTheme meteor)) return;
        var oldStyle = meteor.classicPanelStyle.get();
        boolean oldPanels = meteor.classicPanels.get();
        Module probe = new Module(Categories.Combat, "triggerbot", "Temporary GUI test") {};
        var group = probe.settings.getDefaultGroup();
        var low = group.add(new DoubleSetting.Builder().name("extra-delay-min").defaultValue(2).range(0, 10).sliderRange(0, 10).onSliderRelease().build());
        var high = group.add(new DoubleSetting.Builder().name("extra-delay-max").defaultValue(8).range(0, 10).sliderRange(0, 10).onSliderRelease().build());
        try {
            meteor.classicPanels.set(true);
            meteor.classicPanelStyle.set(MeteorGuiTheme.ClassicPanelStyle.V3);
            var inline = new WV3InlineModule(probe);
            inline.theme = theme;
            inline.init();
            inline.calculateSize();
            inline.calculateWidgetPositions();
            clickWidget(inline.cells.getFirst().widget(), 0.97);
            inline.refreshIfNeeded();
            inline.calculateSize();
            inline.calculateWidgetPositions();
            WWidget range = findWidget(inline, "QuickRange");
            check(range != null, "matching decimals must use a range control");
            double x = range.x + range.width * 0.2, y = range.y + range.height / 2;
            range.mouseMoved(x, y, x, y);
            var press = new MouseButtonEvent(x, y, new MouseButtonInfo(MOUSE_BUTTON_LEFT, 0));
            check(range.mouseClicked(press, false), "range must capture the selected handle");
            range.mouseMoved(range.x + range.width * 0.95, y, x, y);
            check(low.get() == 2 && high.get() == 8, "release-only ranges must not update during a drag");
            range.mouseReleased(press);
            check(low.get() == 8 && high.get() == 8, "range handles must not cross, and release must commit");
        } finally {
            meteor.classicPanelStyle.set(oldStyle);
            meteor.classicPanels.set(oldPanels);
        }
    }

    private static void v3UtilityPanelsRespectSetting(GuiTheme theme) throws Exception {
        if (!(theme instanceof MeteorGuiTheme meteor)) return;
        var oldStyle = meteor.classicPanelStyle.get();
        boolean oldPanels = meteor.classicPanels.get(), oldUtilities = meteor.v3UtilityPanels.get();
        try {
            meteor.classicPanels.set(true);
            meteor.classicPanelStyle.set(MeteorGuiTheme.ClassicPanelStyle.V3);
            meteor.v3UtilityPanels.set(true);
            var screen = new ModulesScreen(theme);
            screen.initWidgets();
            var field = ModulesScreen.class.getDeclaredField("controller");
            field.setAccessible(true);
            var controller = (WContainer) field.get(screen);
            for (String name : List.of("friends", "profiles", "macros")) {
                boolean found = false;
                for (Cell<?> cell : controller.cells) {
                    if (cell.widget() instanceof WWindow window && ("v3-utility-" + name).equals(window.id)) {
                        found = true;
                        check(findButton(window, "Manage") != null, name + " panel needs a manager button");
                    }
                }
                check(found, name + " panel must be present when enabled");
            }
            meteor.v3UtilityPanels.set(false);
            screen = new ModulesScreen(theme);
            screen.initWidgets();
            controller = (WContainer) field.get(screen);
            for (Cell<?> cell : controller.cells) {
                if (cell.widget() instanceof WWindow window) check(window.id == null || !window.id.startsWith("v3-utility-"), "disabled utility panels must stay hidden");
            }
        } finally {
            meteor.v3UtilityPanels.set(oldUtilities);
            meteor.classicPanelStyle.set(oldStyle);
            meteor.classicPanels.set(oldPanels);
        }
    }

    private static int countCheckboxes(WWidget widget) {
        int count = widget instanceof WCheckbox ? 1 : 0;
        if (widget instanceof WContainer container) {
            for (Cell<?> cell : container.cells) count += countCheckboxes(cell.widget());
        }
        return count;
    }

    private static WSlider firstSlider(WWidget widget) {
        if (widget instanceof WSlider slider) return slider;
        if (widget instanceof WContainer container) {
            for (Cell<?> cell : container.cells) {
                WSlider found = firstSlider(cell.widget());
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void v3StacksPanelsByColumn(GuiTheme theme) throws Exception {
        if (!(theme instanceof MeteorGuiTheme meteor)) return;
        var previousStyle = meteor.classicPanelStyle.get();
        boolean previousPanels = meteor.classicPanels.get();
        boolean previousStacking = meteor.v3StackedPanels.get();
        boolean previousTopSearch = meteor.v3TopSearch.get();
        try {
            meteor.classicPanels.set(true);
            meteor.classicPanelStyle.set(MeteorGuiTheme.ClassicPanelStyle.V3);
            meteor.v3StackedPanels.set(true);
            meteor.v3TopSearch.set(true);
            var screen = new ModulesScreen(theme);
            screen.initWidgets();
            var controllerField = ModulesScreen.class.getDeclaredField("controller");
            controllerField.setAccessible(true);
            var controller = (WContainer) controllerField.get(screen);
            controller.calculateSize();
            controller.calculateWidgetPositions();
            for (Cell<?> cell : controller.cells) {
                check(cell.y >= theme.textHeight() + theme.scale(16), "panels must leave room for top search");
            }
            var stackedField = controller.getClass().getDeclaredField("stackedLayout");
            stackedField.setAccessible(true);
            var columnsField = controller.getClass().getDeclaredField("columns");
            columnsField.setAccessible(true);
            check(stackedField.getBoolean(controller), "V3 stacking should fit the test viewport");
            int columns = columnsField.getInt(controller);
            for (int i = columns; i < controller.cells.size(); i++) {
                Cell<?> above = controller.cells.get(i - columns);
                Cell<?> below = controller.cells.get(i);
                check(above.x == below.x && below.y >= above.y + above.height, "stacked panels must share a column without overlap");
            }
            meteor.v3StackedPanels.set(false);
            controller.calculateSize();
            check(!stackedField.getBoolean(controller), "grid layout must remain available");
        } finally {
            meteor.v3TopSearch.set(previousTopSearch);
            meteor.v3StackedPanels.set(previousStacking);
            meteor.classicPanelStyle.set(previousStyle);
            meteor.classicPanels.set(previousPanels);
        }
    }

    private static void v3HeaderSymbolsRespectSettings(GuiTheme theme) throws Exception {
        if (!(theme instanceof MeteorGuiTheme meteor)) return;
        var previousStyle = meteor.classicPanelStyle.get();
        boolean previousPanels = meteor.classicPanels.get();
        boolean previousItems = meteor.categoryIcons.get();
        boolean previousSymbols = meteor.v3HeaderSymbols.get();
        try {
            meteor.classicPanels.set(true);
            meteor.classicPanelStyle.set(MeteorGuiTheme.ClassicPanelStyle.V3);
            meteor.categoryIcons.set(false);
            meteor.v3HeaderSymbols.set(true);
            check(hasHeaderSymbol(theme, "classic-panel-Movement"), "V3 category must show a symbol");
            check(hasHeaderSymbol(theme, "navigation-hub"), "V3 hub must show a symbol");
            check(hasHeaderSymbol(theme, "classic-panel-search"), "V3 search must show a symbol");
            meteor.v3HeaderSymbols.set(false);
            check(!hasHeaderSymbol(theme, "classic-panel-Movement"), "symbols must respect the setting");
            meteor.v3HeaderSymbols.set(true);
            meteor.categoryIcons.set(true);
            check(!hasHeaderSymbol(theme, "classic-panel-Movement"), "item icons take precedence");
            meteor.categoryIcons.set(false);
            meteor.classicPanelStyle.set(MeteorGuiTheme.ClassicPanelStyle.Original);
            check(!hasHeaderSymbol(theme, "classic-panel-Movement"), "original panels must remain unchanged");
        } finally {
            meteor.v3HeaderSymbols.set(previousSymbols);
            meteor.categoryIcons.set(previousItems);
            meteor.classicPanelStyle.set(previousStyle);
            meteor.classicPanels.set(previousPanels);
        }
    }

    private static boolean hasHeaderSymbol(GuiTheme theme, String id) throws Exception {
        var screen = new ModulesScreen(theme);
        screen.initWidgets();
        var field = ModulesScreen.class.getDeclaredField("controller");
        field.setAccessible(true);
        var controller = (WContainer) field.get(screen);
        for (Cell<?> cell : controller.cells) {
            if (cell.widget() instanceof WWindow panel && id.equals(panel.id)) return containsHeaderSymbol(panel);
        }
        throw new AssertionError("Panel not found: " + id);
    }

    private static boolean containsHeaderSymbol(WWidget widget) {
        if (widget instanceof V3HeaderSymbol) return true;
        if (widget instanceof WContainer container) {
            for (Cell<?> cell : container.cells) {
                if (containsHeaderSymbol(cell.widget())) return true;
            }
        }
        return false;
    }

    private static void v3GroupsCategoryPanels(GuiTheme theme) throws Exception {
        if (!(theme instanceof MeteorGuiTheme meteor)) return;
        var previousStyle = meteor.classicPanelStyle.get();
        boolean previousPanels = meteor.classicPanels.get();
        try {
            meteor.classicPanels.set(true);
            meteor.classicPanelStyle.set(MeteorGuiTheme.ClassicPanelStyle.V3);
            var screen = new ModulesScreen(theme);
            screen.initWidgets();
            var field = ModulesScreen.class.getDeclaredField("controller");
            field.setAccessible(true);
            var controller = (WContainer) field.get(screen);
            int hub = -1, combat = -1, misc = -1;
            for (int i = 0; i < controller.cells.size(); i++) {
                WWindow panel = (WWindow) controller.cells.get(i).widget();
                if ("navigation-hub".equals(panel.id)) hub = i;
                if ("classic-panel-Combat".equals(panel.id)) combat = i;
                if ("classic-panel-Misc".equals(panel.id)) misc = i;
            }
            check(hub >= 0 && combat > hub && misc > hub,
                "V3 places navigation before category panels");
        } finally {
            meteor.classicPanelStyle.set(previousStyle);
            meteor.classicPanels.set(previousPanels);
        }
    }

    private static void v3SearchAndFontFollowSettings(GuiTheme theme) throws Exception {
        if (!(theme instanceof MeteorGuiTheme meteor)) return;
        var previousStyle = meteor.classicPanelStyle.get();
        boolean previousPanels = meteor.classicPanels.get();
        boolean previousPixel = meteor.v3PixelFont.get();
        boolean previousSearch = meteor.v3TopSearch.get();
        try {
            meteor.classicPanels.set(true);
            meteor.classicPanelStyle.set(MeteorGuiTheme.ClassicPanelStyle.V3);
            meteor.v3PixelFont.set(true);
            meteor.v3TopSearch.set(true);
            check(theme.textRenderer() == VanillaTextRenderer.COMPACT_GUI, "V3 must use the compact pixel font");
            check(theme.textHeight() < VanillaTextRenderer.INSTANCE.getHeight() * theme.scale(1), "V3 pixel font must fit more text");

            var screen = new ModulesScreen(theme);
            screen.initWidgets();
            var topField = ModulesScreen.class.getDeclaredField("topSearchTextBox");
            var searchField = ModulesScreen.class.getDeclaredField("searchTextBox");
            var windowField = ModulesScreen.class.getDeclaredField("searchWindow");
            topField.setAccessible(true);
            searchField.setAccessible(true);
            windowField.setAccessible(true);
            var top = (WTextBox) topField.get(screen);
            var search = (WTextBox) searchField.get(screen);
            var window = (WWindow) windowField.get(screen);
            check(top != null, "V3 top search must be present");
            top.set("Auto Reconnect");
            top.action.run();
            check(search.get().equals("Auto Reconnect"), "top search must update the search panel");
            var results = (WContainer) window.view.cells.get(1).widget();
            check(!results.cells.isEmpty(), "top search must populate results");
            search.set("ESP");
            search.action.run();
            check(top.get().equals("ESP"), "panel search must update top search");

            meteor.v3TopSearch.set(false);
            var noSearch = new ModulesScreen(theme);
            noSearch.initWidgets();
            check(topField.get(noSearch) == null, "top search must respect its setting");
            meteor.v3PixelFont.set(false);
            check(theme.textRenderer() == TextRenderer.get(), "font opt-out must restore configured renderer");
            meteor.v3PixelFont.set(true);
            meteor.classicPanelStyle.set(MeteorGuiTheme.ClassicPanelStyle.Original);
            check(theme.textRenderer() == TextRenderer.get(), "original style must retain configured renderer");
        } finally {
            meteor.v3TopSearch.set(previousSearch);
            meteor.v3PixelFont.set(previousPixel);
            meteor.classicPanelStyle.set(previousStyle);
            meteor.classicPanels.set(previousPanels);
        }
    }

    private static void classicPanelStylesKeepModuleActions(GuiTheme theme) {
        if (!(theme instanceof MeteorGuiTheme meteor)) return;
        var previousStyle = meteor.classicPanelStyle.get();
        boolean previousPanels = meteor.classicPanels.get();
        Module probe = new Module(Categories.Misc, "panel-style-probe", "Temporary GUI test") {};
        try {
            meteor.classicPanels.set(true);
            for (var style : MeteorGuiTheme.ClassicPanelStyle.values()) {
                meteor.classicPanelStyle.set(style);
                WWidget row = theme.module(probe);
                row.calculateSize();
                check(row.width > 0 && row.height > 0, style + ": module row must remain measurable");
                row.mouseMoved(2, 2, 2, 2);
                var click = new MouseButtonEvent(2, 2, new MouseButtonInfo(MOUSE_BUTTON_LEFT, 0));
                check(row.mouseClicked(click, false), style + ": module row must receive a click");
                row.mouseReleased(click);
                check(probe.isActive(), style + ": left click must enable the module");
                probe.toggle();
            }
            String longTitle = "A very long module title that exceeds a compact category panel";
            meteor.classicPanelStyle.set(MeteorGuiTheme.ClassicPanelStyle.V3);
            WWidget compact = theme.module(probe, longTitle);
            compact.calculateSize();
            check(compact.width <= Math.round(theme.scale(145)), "V3 rows must cap their preferred width");
            check(compact.tooltip.startsWith(longTitle + "\n"), "the full module name must lead the tooltip");
            check(compact.tooltip.contains("\nLeft click: toggle"), "the tooltip must separate the controls from the description");
            check(compact.tooltip.contains("Right click: settings"), "V3 rows must explain how to open settings");
            WMeteorModule workspace = WMeteorModule.workspace(probe);
            check(workspace.tooltip.startsWith(probe.title + "\n") && workspace.tooltip.contains("Misc · "),
                "workspace tooltips must identify the module and its category");
            ((WMeteorModule) compact).setInlineAction(() -> {}, () -> false);
            check(compact.tooltip.contains("+: quick settings") && compact.tooltip.contains("Right click: all settings"),
                "inline controls must retain their tooltip instructions");
            meteor.classicPanelStyle.set(MeteorGuiTheme.ClassicPanelStyle.Original);
            WWidget original = theme.module(probe, longTitle);
            original.calculateSize();
            check(original.width > compact.width, "Original rows must keep their existing preferred width");
        } finally {
            if (probe.isActive()) probe.toggle();
            meteor.classicPanelStyle.set(previousStyle);
            meteor.classicPanels.set(previousPanels);
        }
    }

    private static void settingResultsOpenWithoutToggling(GuiTheme theme) {
        var module = Modules.get().get(AutoReconnect.class);
        boolean wasActive = module.isActive();
        int[] opened = {0};
        WWidget result = theme.settingResult(module, "Auto Reconnect · Retry Limit", () -> opened[0]++);
        result.calculateSize();
        result.mouseMoved(2, 2, 2, 2);
        var click = new MouseButtonEvent(2, 2, new MouseButtonInfo(MOUSE_BUTTON_LEFT, 0));
        check(result.mouseClicked(click, false), "setting result did not receive click");
        result.mouseReleased(click);
        check(opened[0] == 1 && module.isActive() == wasActive, "setting result toggled its module instead of opening");
    }

    private static void compactSearchShowsTruncation(GuiTheme theme) {
        int previous = Config.get().moduleSearchCount.get();
        try {
            Config.get().moduleSearchCount.set(1);
            int total = (int) Modules.get().searchTitles("a").stream()
                .filter(match -> !Config.get().hiddenModules.get().contains(match.getFirst())).count();
            check(total > 1, "fixture needs several visible matches");
            WContainer results = theme.verticalList();
            new SearchProbe(theme).populate(results, "a");
            check(hasLabel(results, "1/" + total + " shown"), "compact search must report hidden results");
        } finally {
            Config.get().moduleSearchCount.set(previous);
        }
    }

    private static void workspaceSettingSearchOpensMatch(GuiTheme theme) throws Exception {
        if (!(theme instanceof MeteorGuiTheme meteor)) return;
        var module = Modules.get().get(AutoReconnect.class);
        boolean wasActive = module.isActive();
        var previousScreen = MeteorClient.mc.gui.screen();
        try {
            var workspace = new ModuleWorkspaceScreen(meteor);
            workspace.initWidgets();
            var searchField = ModuleWorkspaceScreen.class.getDeclaredField("search");
            searchField.setAccessible(true);
            var search = (WTextBox) searchField.get(workspace);
            search.set("retry limiz");
            search.action.run();
            var update = ModuleWorkspaceScreen.class.getDeclaredMethod("updateResults");
            update.setAccessible(true);
            update.invoke(workspace);
            var resultsField = ModuleWorkspaceScreen.class.getDeclaredField("results");
            resultsField.setAccessible(true);
            var result = findWorkspaceSetting((WWidget) resultsField.get(workspace), module, "Setting: Retry Limit");
            check(result != null, "workspace must show the matched setting for a typo");
            var longResult = WMeteorModule.workspaceSetting(module, "Setting: " + "Very Long ".repeat(50), () -> {});
            longResult.theme = theme;
            longResult.init();
            longResult.calculateSize();
            check(longResult.width <= theme.scale(60), "a long setting name must not widen the workspace");
            var action = WMeteorModule.class.getDeclaredField("openSetting");
            action.setAccessible(true);
            ((Runnable) action.get(result)).run();
            check(MeteorClient.mc.gui.screen() instanceof ModuleScreen, "setting result must open a module screen");
            var filter = ModuleScreen.class.getDeclaredField("settingsFilter");
            filter.setAccessible(true);
            check("Retry Limit".equals(filter.get(MeteorClient.mc.gui.screen())), "setting result must focus its exact control");
            check(module.isActive() == wasActive, "opening a setting must not toggle the module");
        } finally {
            MeteorClient.mc.gui.setScreen(previousScreen);
        }
    }

    private static WMeteorModule findWorkspaceSetting(WWidget widget, Module module, String title) throws Exception {
        if (widget instanceof WMeteorModule row) {
            var moduleField = WMeteorModule.class.getDeclaredField("module");
            var titleField = WMeteorModule.class.getDeclaredField("title");
            moduleField.setAccessible(true);
            titleField.setAccessible(true);
            if (moduleField.get(row) == module && title.equals(titleField.get(row))) return row;
        }
        if (widget instanceof WContainer container) {
            for (var cell : container.cells) {
                var found = findWorkspaceSetting(cell.widget(), module, title);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void workspaceExplainsMissingPathingModules(GuiTheme theme) throws Exception {
        if (!(theme instanceof MeteorGuiTheme meteor) || BaritoneUtils.IS_AVAILABLE) return;
        var workspace = new ModuleWorkspaceScreen(meteor);
        workspace.initWidgets();
        var searchField = ModuleWorkspaceScreen.class.getDeclaredField("search");
        var resultsField = ModuleWorkspaceScreen.class.getDeclaredField("results");
        var update = ModuleWorkspaceScreen.class.getDeclaredMethod("updateResults");
        searchField.setAccessible(true);
        resultsField.setAccessible(true);
        update.setAccessible(true);
        var search = (WTextBox) searchField.get(workspace);
        for (String query : List.of("Excavator", "infinity-miner")) {
            search.set(query);
            search.action.run();
            update.invoke(workspace);
            check(hasLabel((WWidget) resultsField.get(workspace), "This module needs Baritone and is not loaded."),
                "workspace must explain why " + query + " is missing");
        }
        search.set("a module that does not exist");
        search.action.run();
        update.invoke(workspace);
        check(hasLabel((WWidget) resultsField.get(workspace), "Try different filters or clear the search."),
            "ordinary empty results should retain the generic hint");
    }

    private static void settingFilterSurvivesRefresh(GuiTheme theme) throws Exception {
        var module = Modules.get().get(AutoReconnect.class);
        var screen = new ModuleProbe(theme, module);
        screen.setSettingsFilter("Retry Limit");
        screen.initWidgets();
        check(hasLabel(screen.windowTree(), "Retry Limit") && !hasLabel(screen.windowTree(), "Hide Buttons"),
            "module screen did not filter its controls");
        module.settings.invalidate();
        screen.tick();
        check(hasLabel(screen.windowTree(), "Retry Limit") && !hasLabel(screen.windowTree(), "Hide Buttons"),
            "refresh lost the active filter");
        screen.setSettingsFilter("no such setting");
        check(hasLabel(screen.windowTree(), "No visible settings match."), "empty filter results were not explained");
        screen.setSettingsFilter("");
        check(hasLabel(screen.windowTree(), "Hide Buttons"), "clearing the filter did not restore settings");
        var field = ModuleScreen.class.getDeclaredField("settingsSearch");
        field.setAccessible(true);
        var search = (meteordevelopment.meteorclient.gui.widgets.input.WTextBox) field.get(screen);
        var editor = screen.add(theme.textBox("value")).widget();
        editor.setFocused(true);
        int modifier = org.apache.commons.lang3.SystemUtils.IS_OS_MAC ? MOD_SUPER : MOD_CONTROL;
        check(screen.keyPressed(new KeyEvent(KEY_F, 0, modifier, false)), "settings search shortcut must be consumed");
        check(search.isFocused() && !editor.isFocused(), "search must take focus from the previous editor");
        check(editor.get().equals("value"), "moving focus must preserve typed text");
    }

    private static void conditionalModuleControlsRefresh(GuiTheme theme) throws Exception {
        var esp = new ESP();
        var monitor = (BoolSetting) esp.settings.get("projectile-monitor");
        var forecast = (BoolSetting) esp.settings.get("projectile-forecast");
        var screen = new ModuleProbe(theme, esp);
        screen.setSettingsFilter("projectile");
        screen.initWidgets();
        screen.tick();
        check(!hasLabel(screen.windowTree(), "Projectile Monitor (observed motion)"), "disabled monitor controls should be absent");
        monitor.set(true);
        screen.tick();
        check(hasLabel(screen.windowTree(), "Projectile Monitor (observed motion)"), "monitor controls must appear without reopening");
        check(!hasLabel(screen.windowTree(), "Projectile forecast (estimated)"), "forecast controls must follow their own switch");
        forecast.set(true);
        screen.tick();
        check(hasLabel(screen.windowTree(), "Projectile forecast (estimated)"), "forecast controls must appear without reopening");
        var field = ModuleScreen.class.getDeclaredField("customWidgetContainer");
        field.setAccessible(true);
        WContainer container = (WContainer) field.get(screen);
        WWidget current = container.cells.getLast().widget();
        var range = (IntSetting) esp.settings.get("projectile-range");
        range.set(48);
        screen.tick();
        check(container.cells.getLast().widget() == current, "ordinary setting edits must preserve the browser state");
        forecast.set(false);
        screen.tick();
        check(!hasLabel(screen.windowTree(), "Projectile forecast (estimated)"), "disabled forecast controls must be removed");
        check(hasLabel(screen.windowTree(), "Projectile Monitor (observed motion)"), "disabling forecast must keep monitor controls");
        check(hasLabel(screen.windowTree(), "Projectile Monitor"), "rebuilding custom controls must preserve the settings filter");

        var storage = new StorageESP();
        var storageBackground = storage.settings.get("label-background", Boolean.class);
        check(storageBackground != null && !storageBackground.get(), "storage label panels are off by default");
        var espBackground = new ESP().settings.get("label-background", Boolean.class);
        check(espBackground != null && !espBackground.get(), "ESP label panels are off by default");
        var reports = (BoolSetting) storage.settings.get("packet-report-markers");
        var unloaded = (BoolSetting) storage.settings.get("unloaded-storage-updates");
        check(reports != null && unloaded != null && !unloaded.get(), "unloaded storage reports must be opt-in");
        check(storage.settings.get("group-browser-order") != null, "storage group ordering must be configurable");
        var preset = findButton(storage.getWidget(theme), "Readable Storage Markers");
        var liveLabels = storage.settings.get("live-storage-labels", Boolean.class);
        var contrast = storage.settings.get("high-contrast-labels", Boolean.class);
        var verticalOffset = storage.settings.get("label-vertical-offset", Boolean.class);
        var liveRange = storage.settings.get("live-label-range", Integer.class);
        var selectedBlocks = storage.settings.get("storage-blocks").get();
        check(preset != null && preset.action != null && liveLabels != null && contrast != null && verticalOffset != null
            && liveRange != null && liveRange.set(72), "readable storage controls and ordinary label range are available");
        preset.action.run();
        check(!storageBackground.get(), "readable storage preset keeps panel-free labels");
        check(storage.settings.get("mode").get() == StorageESP.Mode.Box && liveLabels.get() && contrast.get() && verticalOffset.get(),
            "the preset switches to the readable geometry and labels");
        check(liveRange.get() == 72 && storage.settings.get("storage-blocks").get().equals(selectedBlocks)
            && !reports.get() && !unloaded.get(), "the readability preset leaves the detection scope alone");
        check(meteordevelopment.meteorclient.renderer.Fonts.RENDERER != null, "the client font is ready for high contrast labels");
        var depth = storage.settings.get("deep-storage-only", Boolean.class);
        var ceiling = storage.settings.get("max-storage-y", Integer.class);
        check(!depth.get() && ceiling.set(-24), "existing storage layouts retain all heights");
        var deepPreset = findButton(storage.getWidget(theme), "Focus on Deep Storage");
        check(deepPreset != null && deepPreset.action != null, "deep storage preset is available");
        deepPreset.action.run();
        check(depth.get() && ceiling.get() == -24 && liveRange.get() == 0
            && storage.settings.get("storage-groups", Boolean.class).get(),
            "deep storage preserves the chosen Y and sets up group and distance visibility");
        try {
            reports.set(true);
            unloaded.set(true);
            check(!storage.wantsUnloadedBlockReports(), "inactive storage ESP must not subscribe to block reports");
            storage.enable();
            check(storage.wantsUnloadedBlockReports(), "enabled packet and unloaded options must request block reports");
            reports.set(false);
            check(!storage.wantsUnloadedBlockReports(), "disabling packet markers stops block reports");
        } finally {
            storage.disable();
            unloaded.set(false);
            reports.set(false);
        }
        var finder = (BoolSetting) storage.settings.get("received-item-finder");
        var journal = (BoolSetting) storage.settings.get("received-item-journal");
        var storageScreen = new ModuleProbe(theme, storage);
        storageScreen.initWidgets();
        storageScreen.tick();
        check(!hasLabel(storageScreen.windowTree(), "Received item finder: observations may change."), "disabled finder controls should be absent");
        finder.set(true);
        storageScreen.tick();
        check(hasLabel(storageScreen.windowTree(), "Received item finder: observations may change."), "finder controls must appear without reopening");
        journal.set(true);
        storageScreen.tick();
        check(hasLabel(storageScreen.windowTree(), "Item journal: historical samples; current contents may differ."), "journal controls must appear without reopening");
        finder.set(false);
        storageScreen.tick();
        check(!hasLabel(storageScreen.windowTree(), "Received item finder: observations may change.")
            && !hasLabel(storageScreen.windowTree(), "Item journal: historical samples; current contents may differ."),
            "disabling the finder must also remove its journal controls");
    }

    private static void moduleActivationRefreshesCustomControls(GuiTheme theme) {
        var module = new Module(Categories.Misc, "conditional-widget-probe", "Checks the custom control lifecycle.") {
            { runInMainMenu = true; }

            @Override
            public WWidget getWidget(GuiTheme currentTheme) {
                return isActive() ? currentTheme.label("Active custom controls") : null;
            }
        };
        var screen = new ModuleProbe(theme, module);
        screen.initWidgets();
        screen.tick();
        check(!hasLabel(screen.windowTree(), "Active custom controls"), "inactive module should have no custom control");
        try {
            module.enable();
            screen.tick();
            check(hasLabel(screen.windowTree(), "Active custom controls"), "activating a module must reveal its controls");
            module.disable();
            screen.tick();
            check(!hasLabel(screen.windowTree(), "Active custom controls"), "deactivating a module must remove its controls");
        } finally {
            module.disable();
        }
    }

    private static boolean hasLabel(WWidget widget, String text) {
        if (widget instanceof WLabel label && label.get().equals(text)) return true;
        if (widget instanceof WContainer container) {
            for (Cell<?> cell : container.cells) {
                if (hasLabel(cell.widget(), text)) return true;
            }
        }
        return false;
    }

    private static void colorResetKeepsOtherPreferences() {
        var settings = new Settings();
        var group = settings.getDefaultGroup();
        var scale = group.add(new IntSetting.Builder().name("scale").defaultValue(1).build());
        var color = group.add(new ColorSetting.Builder().name("accent").defaultValue(new SettingColor(20, 30, 40)).build());
        scale.set(3);
        color.set(new SettingColor(100, 110, 120));
        settings.resetColors();
        check(scale.get() == 3 && color.get().r == 20, "color reset changed a non-color preference or failed to reset the color");
    }

    private static void workspaceDoesNotOverlapNavigation(GuiTheme theme) throws Exception {
        if (!(theme instanceof MeteorGuiTheme meteor)) return;
        var rootField = WidgetScreen.class.getDeclaredField("root");
        rootField.setAccessible(true);
        var previous = meteor.menuOrnament.get();
        try {
            for (var ornament : MeteorGuiTheme.MenuOrnament.values()) {
                meteor.menuOrnament.set(ornament);
                var screen = new ModuleWorkspaceScreen(meteor);
                var navigation = screen.addDirect(theme.topBar()).top().centerX().widget();
                screen.initWidgets();
                var root = (WContainer) rootField.get(screen);
                root.calculateSize();
                root.calculateWidgetPositions();
                WWidget workspace = root.cells.getLast().widget();
                check(workspace.y > navigation.y + navigation.height, ornament + ": workspace overlaps navigation");
                check(hasButton(workspace, "Collections") && hasButton(workspace, "Shortcuts") && hasButton(workspace, "Classic"),
                    ornament + ": Workspace must retain its navigation controls");
            }
        } finally {
            meteor.menuOrnament.set(previous);
        }
    }

    private static void collectionPanelShowsSavedModulesWithoutToggling(GuiTheme theme) throws Exception {
        var library = Config.get().moduleCollections;
        var saved = library.toTag();
        Module module = Modules.get().get(AutoReconnect.class);
        boolean wasActive = module.isActive();
        try {
            library.fromTag(new net.minecraft.nbt.ListTag());
            library.create("Exploration");
            library.toggleMember("Exploration", module.name);
            Modules.get().getAll().stream().filter(entry -> entry != module).limit(40)
                .forEach(entry -> library.toggleMember("Exploration", entry.name));
            var screen = new ModuleCollectionsScreen(theme);
            screen.initWidgets();
            var rootField = WidgetScreen.class.getDeclaredField("root");
            rootField.setAccessible(true);
            var tree = (WContainer) rootField.get(screen);
            tree.calculateSize();
            tree.calculateWidgetPositions();
            var panel = (WWindow) tree.cells.getFirst().widget();
            var back = findButton(tree, "Back");
            check(hasButton(tree, "Remove") && hasButton(tree, "Next") && back != null,
                "A populated collection must offer removal, pagination, and a way back");
            check(back.y + back.height <= panel.view.y + panel.view.height + 1,
                "A full page must not push the Back button below the outer viewport");
            check(module.isActive() == wasActive, "Opening the collection must leave module state alone");
        } finally {
            library.fromTag(saved);
        }
    }

    private static void shortcutsRespectTheExistingResolver() {
        Keybind plain = Keybind.fromKey(KEY_G);
        Keybind control = Keybind.fromKeys(KEY_G, MOD_CONTROL);
        Keybind shift = Keybind.fromKeys(KEY_G, MOD_SHIFT);
        var rows = ModuleShortcutIndex.build(List.of(
            new ModuleShortcutIndex.Input("plain", "A plain", "Render", plain, false, false),
            new ModuleShortcutIndex.Input("same", "B identical", "Render", plain.copy(), true, false),
            new ModuleShortcutIndex.Input("control", "C control", "Render", control, false, false),
            new ModuleShortcutIndex.Input("shift", "D shift", "Render", shift, false, false),
            new ModuleShortcutIndex.Input("hidden", "E hidden", "Render", plain.copy(), false, true),
            new ModuleShortcutIndex.Input("no-bind", "F idle", "Render", Keybind.none(), false, false)));
        check(rows.size() == 5 && rows.stream().noneMatch(row -> row.id().equals("hidden")),
            "Honor the hidden module setting without concealing its bind conflict");
        check(rows.get(0).sharesWith() == 2 && rows.get(0).overrides() == 2,
            "Exact duplicate counting includes hidden modules, while modified chords are separate");
        check(rows.get(1).release(), "Keep the module's release behavior available in the row");
        check(rows.get(2).sharesWith() == 0 && rows.get(2).overrides() == 3 && rows.get(2).modified(),
            "Control and shift are distinct chords that take precedence over the plain key");
        check(!rows.getLast().assigned() && ModuleShortcutIndex.Scope.Unassigned.includes(rows.getLast()),
            "An empty binding stays discoverable but isn't a conflict");
    }

    private static boolean hasButton(WWidget widget, String text) {
        return findButton(widget, text) != null;
    }

    private static WButton findButton(WWidget widget, String text) {
        if (widget instanceof WButton button && text.equals(button.getText())) return button;
        if (!(widget instanceof WContainer group)) return null;
        for (var cell : group.cells) {
            WButton button = findButton(cell.widget(), text);
            if (button != null) return button;
        }
        return null;
    }

    private static void offscreenChildDoesNotHideFollowingChild() {
        WContainer container = new WContainer() {};
        Probe hidden = new Probe();
        hidden.y = getWindowHeight() + 10;
        Probe visible = new Probe();
        visible.y = 10;
        container.cells.add(new Cell<>(hidden));
        container.cells.add(new Cell<>(visible));
        container.render(null, -10, -10, 0);
        check(hidden.renders == 0 && visible.renders == 1, "offscreen child hid a later visible child");
    }

    private static void pointerCoordinatesAfterLayoutAndScroll(GuiTheme theme) throws Exception {
        var mc = MeteorClient.mc;
        var window = mc.getWindow();
        var mouse = mc.mouseHandler;
        var xpos = mouse.getClass().getDeclaredField("xpos");
        var ypos = mouse.getClass().getDeclaredField("ypos");
        xpos.setAccessible(true);
        ypos.setAccessible(true);
        double oldX = xpos.getDouble(mouse), oldY = ypos.getDouble(mouse);
        int oldScale = window.getGuiScale();
        try {
            xpos.setDouble(mouse, window.getScreenWidth() * 0.75);
            ypos.setDouble(mouse, window.getScreenHeight() * 0.65);
            for (int scale : new int[] {1, 2}) {
                window.setGuiScale(scale);
                double x = mouse.getScaledXPos(window) * scale;
                double y = mouse.getScaledYPos(window) * scale;
                check(x > 20 && y > 20, "pointer fixture needs nonzero coordinates");

                PointerProbe scrolled = new PointerProbe();
                scrolled.x = x - 10;
                scrolled.y = y - 10;
                WContainer container = new WContainer() {};
                scrolled.parent = container;
                container.cells.add(new Cell<>(scrolled));
                container.moveCells(0, 0);
                check(scrolled.mouseOver, "scroll refresh lost the pointer at GUI scale " + scale);
                var click = new MouseButtonEvent(x, y, new MouseButtonInfo(MOUSE_BUTTON_LEFT, 0));
                check(scrolled.mouseClicked(click, false), "click after scroll must be captured");
                scrolled.mouseReleased(click);
                check(scrolled.activations == 1, "click after scroll must activate once");

                WidgetScreen screen = new WidgetScreen(theme, "Pointer regression") {
                    @Override public void initWidgets() { }
                };
                PointerProbe laidOut = new PointerProbe();
                screen.add(laidOut);
                var rootField = WidgetScreen.class.getDeclaredField("root");
                rootField.setAccessible(true);
                WContainer root = (WContainer) rootField.get(screen);
                root.render(null, 0, 0, 0);
                check(Math.abs(laidOut.lastX - x) < 0.001 && Math.abs(laidOut.lastY - y) < 0.001,
                    "layout refresh used the wrong pointer coordinates at GUI scale " + scale);
            }
        } finally {
            window.setGuiScale(oldScale);
            xpos.setDouble(mouse, oldX);
            ypos.setDouble(mouse, oldY);
        }
    }

    private static void releaseDuringTextInputClearsKeyState() {
        boolean previous = GuiKeyEvents.canUseKeys;
        int[] events = {0};
        var observer = new ConsumerListener<>(KeyInputEvent.class, event -> {
            if (event.key() == KEY_G) events[0]++;
        });
        MeteorClient.EVENT_BUS.subscribe(observer);
        var keyboard = MeteorClient.mc.keyboardHandler;
        var key = new KeyEvent(KEY_G, 0, 0, false);
        try {
            Input.setKeyState(KEY_G, false);
            GuiKeyEvents.canUseKeys = true;
            keyboard.keyPress(0, com.mojang.blaze3d.platform.InputConstants.PRESS, key);
            check(Input.isKeyPressed(KEY_G) && events[0] == 1, "normal key press must remain available");

            GuiKeyEvents.canUseKeys = false;
            keyboard.keyPress(0, com.mojang.blaze3d.platform.InputConstants.RELEASE, key);
            check(events[0] == 1, "release while typing must not trigger keybind events");
            GuiKeyEvents.canUseKeys = true;
            check(!Input.isKeyPressed(KEY_G), "releasing while typing must clear the held key");

            GuiKeyEvents.canUseKeys = false;
            keyboard.keyPress(0, com.mojang.blaze3d.platform.InputConstants.PRESS, key);
            check(events[0] == 1, "press while typing must not trigger keybind events");
            GuiKeyEvents.canUseKeys = true;
            check(!Input.isKeyPressed(KEY_G), "a key pressed during typing must not become a held shortcut");
        } finally {
            GuiKeyEvents.canUseKeys = previous;
            Input.setKeyState(KEY_G, false);
            MeteorClient.EVENT_BUS.unsubscribe(observer);
        }
    }

    private static void tunnelerUnlimitedButton(GuiTheme theme) {
        var follow = (BoolSetting) new RaidView().settings.get("follow-player");
        check(follow != null && follow.get() && follow.set(false), "Raid View should allow player following to be disabled");
        var tunneler = new AutoTunneler();
        var length = (IntSetting) tunneler.settings.get("length");
        check(length.get() == 0, "new tunneler configurations should default to unlimited length");
        var width = (IntSetting) tunneler.settings.get("detour-width");
        var lookAhead = (IntSetting) tunneler.settings.get("detour-look-ahead");
        check(width != null && width.get() == 3 && width.set(12) && !width.set(13),
            "the saved detour width retains its default and can be increased");
        check(lookAhead != null && lookAhead.get() == 24 && lookAhead.set(48) && !lookAhead.set(49),
            "the detour look-ahead is wider by default and remains bounded");
        check(lookAhead.isVisible() && width.set(0) && !lookAhead.isVisible(),
            "setting the width to zero disables detours and hides the look-ahead control");
        var preference = tunneler.settings.get("detour-preference");
        check(preference != null && preference.get().toString().equals("Fastest") && preference.parse("Shortest")
            && !preference.isVisible() && width.set(3) && preference.isVisible(),
            "detour preference defaults to estimated time and preserves the shortest option");
        var previewOnly = (BoolSetting) tunneler.settings.get("preview-only");
        var previewDistance = (IntSetting) tunneler.settings.get("preview-distance");
        check(previewDistance != null && previewDistance.get() == 8 && !previewDistance.isVisible()
            && previewOnly.set(true) && previewDistance.isVisible() && previewDistance.set(48) && !previewDistance.set(49),
            "the preview can be extended but stays bounded");
        check(length.set(32), "a finite length remains available");
        var button = findButton(tunneler.getWidget(theme), "Set Unlimited Length");
        check(button != null && button.action != null, "unlimited button should be available");
        var terrainLimits = findButton(tunneler.getWidget(theme), "Show Terrain Limits");
        check(terrainLimits != null && terrainLimits.action != null, "terrain limits are visible in the module panel");
        terrainLimits.action.run(); // No world is open in this fixture.
        var copyStop = findButton(tunneler.getWidget(theme), "Copy Last Stop");
        check(copyStop != null && copyStop.action != null, "last-stop diagnostic should be accessible");
        button.action.run();
        check(length.get() == 0, "unlimited button should clear a saved finite length");
        var chunkWait = (IntSetting) tunneler.settings.get("chunk-wait-seconds");
        check(chunkWait != null && chunkWait.get() == 30 && chunkWait.set(0),
            "chunk wait should have a bounded default and allow an unlimited wait");
    }

    private static void scaffoldProtectsLedgesWithoutPlacementInput() {
        var scaffold = new Scaffold();
        var placeDelay = (IntSetting) scaffold.settings.get("natural-place-delay");
        var turnSpeed = (IntSetting) scaffold.settings.get("natural-turn-speed");
        check(placeDelay.get() == 1 && placeDelay.set(4), "automatic Scaffold supports both fast and slower placement");
        check(turnSpeed.get() == 30 && turnSpeed.set(12), "Scaffold allows the earlier turn speed");
        var options = MeteorClient.mc.options;
        var use = options.keyUse;
        var jump = options.keyJump;
        var sneak = options.keyShift;
        var safeWalk = (BoolSetting) scaffold.settings.get("safe-walk");
        var supplyWarning = (BoolSetting) scaffold.settings.get("warn-no-usable-blocks");
        check(supplyWarning != null && supplyWarning.get(), "Scaffold supply warnings should default to enabled");
        var onlyOnClick = (BoolSetting) scaffold.settings.get("only-on-click");
        boolean wasUsing = use.isDown(), wasJumping = jump.isDown(), wasSneaking = sneak.isDown();
        // The GUI fixture runs at the title screen, so register the handler explicitly.
        scaffold.enable();
        MeteorClient.EVENT_BUS.subscribe(scaffold);
        try {
            use.setDown(false);
            jump.setDown(false);
            sneak.setDown(true);
            onlyOnClick.set(true);
            check(!scaffold.scaffolding(), "Scaffold should be waiting for right-click");
            var event = MeteorClient.EVENT_BUS.post(ClipAtLedgeEvent.get());
            check(event.isSet() && event.isClip(), "Scaffold must protect the ledge while waiting to place");

            jump.setDown(true);
            event = MeteorClient.EVENT_BUS.post(ClipAtLedgeEvent.get());
            check(!event.isSet(), "jump must override Scaffold ledge protection");

            jump.setDown(false);
            safeWalk.set(false);
            event = MeteorClient.EVENT_BUS.post(ClipAtLedgeEvent.get());
            check(!event.isSet(), "disabling Scaffold Safe Walk must restore normal ledge behavior");
        } finally {
            MeteorClient.EVENT_BUS.unsubscribe(scaffold);
            scaffold.disable();
            use.setDown(wasUsing);
            jump.setDown(wasJumping);
            sneak.setDown(wasSneaking);
        }
    }

    private static void expandedViewDoesNotCrash(GuiTheme theme) throws Exception {
        WView view = new WView() {};
        view.theme = theme;
        view.height = 100.4;
        view.mouseOver = true;
        var actualHeight = WView.class.getDeclaredField("actualHeight");
        actualHeight.setAccessible(true);
        actualHeight.setDouble(view, 100);
        var update = WView.class.getDeclaredMethod("updateScroll", double.class);
        update.setAccessible(true);
        update.invoke(view, 0.016);
        check(!view.onMouseScrolled(-1), "view larger than its content must not consume scrolling");
        var handleY = WView.class.getDeclaredMethod("handleY");
        handleY.setAccessible(true);
        check(Double.isFinite((double) handleY.invoke(view)), "scrollbar position must stay finite");
    }

    private static void scrollConsumesOnlyMovement(GuiTheme theme) throws Exception {
        WView view = new WView() {};
        view.theme = theme;
        view.height = 50;
        view.mouseOver = true;
        var actualHeight = WView.class.getDeclaredField("actualHeight");
        actualHeight.setAccessible(true);
        actualHeight.setDouble(view, 150);
        check(view.onMouseScrolled(-100), "scrolling to the bottom must consume the event");
        check(!view.onMouseScrolled(-100), "scrolling past the bottom must propagate");
        check(view.onMouseScrolled(100), "scrolling to the top must consume the event");
        check(!view.onMouseScrolled(100), "scrolling past the top must propagate");
        view.mouseOver = false;
        check(!view.onMouseScrolled(-1), "scrolling outside the view must propagate");
    }

    private static void panelsRemainReachable(GuiTheme theme) throws Exception {
        WWindow window = theme.window("Regression panel");
        window.theme = theme;
        window.id = "gui-regression-panel";
        var config = theme.getWindowConfig(window.id);
        config.x = -200;
        config.y = -200;
        window.init();
        window.calculateSize();
        window.calculateWidgetPositions();
        check(window.x == 0 && window.y == 0, "saved offscreen position was not clamped");

        WWidget header = window.cells.getFirst().widget();
        double startX = header.x + 1, startY = header.y + 1;
        window.mouseMoved(startX, startY, startX, startY);
        window.mouseClicked(new MouseButtonEvent(startX, startY, new MouseButtonInfo(MOUSE_BUTTON_LEFT, 0)), false);
        window.mouseMoved(getWindowWidth() * 3, getWindowHeight() * 3, startX, startY);
        window.mouseReleased(new MouseButtonEvent(getWindowWidth() * 3, getWindowHeight() * 3, new MouseButtonInfo(MOUSE_BUTTON_LEFT, 0)));
        check(window.x >= 0 && window.x + window.width <= getWindowWidth(), "dragged panel escaped horizontally");
        check(window.y >= 0 && window.y + header.height <= getWindowHeight(), "dragged header escaped vertically");

        var movedX = WWindow.class.getDeclaredField("movedX");
        var movedY = WWindow.class.getDeclaredField("movedY");
        movedX.setAccessible(true);
        movedY.setAccessible(true);
        movedX.setDouble(window, getWindowWidth() * 3);
        movedY.setDouble(window, getWindowHeight() * 3);
        window.calculateWidgetPositions();
        check(window.x + window.width <= getWindowWidth(), "relayout restored an unreachable horizontal position");
        check(window.y + header.height <= getWindowHeight(), "relayout restored an unreachable header");

        var moved = WWindow.class.getDeclaredField("moved");
        moved.setAccessible(true);
        moved.setBoolean(window, false);
        config.y = 0;
        window.minY = theme.scale(20);
        window.calculateWidgetPositions();
        check(window.y >= window.minY, "saved position must respect the reserved search area");
        check(config.y == 0, "temporary search reservation must not overwrite the saved position");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class Probe extends WWidget {
        int renders;

        Probe() { height = 5; }

        @Override
        public boolean render(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            renders++;
            return false;
        }
    }

    private static final class PointerProbe extends WPressable {
        double lastX, lastY;
        int activations;

        PointerProbe() { width = 20; height = 20; }

        @Override public void onMouseMoved(double x, double y, double lastX, double lastY) {
            this.lastX = x;
            this.lastY = y;
        }

        @Override protected void onPressed(int button) { activations++; }
        @Override public boolean render(GuiRenderer renderer, double x, double y, double delta) { return false; }
    }

    private static final class ModuleProbe extends ModuleScreen {
        private ModuleProbe(GuiTheme theme, Module module) {
            super(theme, module);
        }

        private WWindow windowTree() {
            return window;
        }
    }

    private static final class SearchProbe extends ModulesScreen {
        private SearchProbe(GuiTheme theme) { super(theme); }
        private void populate(WContainer results, String query) { createSearchW(results, query); }
    }
}
