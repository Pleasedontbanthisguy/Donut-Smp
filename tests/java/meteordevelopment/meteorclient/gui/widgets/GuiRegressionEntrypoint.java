package meteordevelopment.meteorclient.gui.widgets;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiThemes;
import meteordevelopment.meteorclient.systems.modules.player.AutoRtpLiveProbe;
import meteordevelopment.meteorclient.systems.modules.player.AutoAuctionLiveProbe;
import meteordevelopment.meteorclient.systems.modules.ModuleBindLiveProbe;
import meteordevelopment.meteorclient.systems.modules.combat.KillAuraLiveProbe;
import meteordevelopment.meteorclient.systems.modules.render.GlobalEventLiveProbe;
import meteordevelopment.meteorclient.systems.modules.render.PlayerRadarLiveProbe;
import meteordevelopment.meteorclient.systems.modules.render.PlayerGlowLiveProbe;
import meteordevelopment.meteorclient.systems.modules.render.StorageFadeLiveProbe;
import meteordevelopment.meteorclient.systems.modules.movement.ScaffoldClickLiveProbe;
import meteordevelopment.meteorclient.systems.modules.world.TunnelContinuousLiveProbe;
import meteordevelopment.meteorclient.systems.modules.world.TunnelPiercingLiveProbe;
import meteordevelopment.meteorclient.systems.modules.world.TunnelChunkWaitLiveProbe;
import meteordevelopment.meteorclient.systems.modules.world.ClearedAreaRangeLiveProbe;
import meteordevelopment.meteorclient.systems.modules.world.SharedScanLiveProbe;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.fabricmc.api.ClientModInitializer;

public final class GuiRegressionEntrypoint implements ClientModInitializer {
    private boolean ran;
    @Override
    public void onInitializeClient() {
        if (Boolean.getBoolean("projectu.auctionLiveRegression")) {
            AutoAuctionLiveProbe.install();
            return;
        }
        if (Boolean.getBoolean("projectu.bindHoldLiveRegression")) {
            ModuleBindLiveProbe.install();
            return;
        }
        if (Boolean.getBoolean("projectu.sharedScanLiveRegression")) {
            SharedScanLiveProbe.install();
            return;
        }
        if (Boolean.getBoolean("projectu.storageFadeLiveRegression")) {
            StorageFadeLiveProbe.install();
            return;
        }
        if (Boolean.getBoolean("projectu.playerGlowLiveRegression")) {
            PlayerGlowLiveProbe.install();
            return;
        }
        if (Boolean.getBoolean("projectu.playerRadarLiveRegression")) {
            PlayerRadarLiveProbe.install();
            return;
        }
        if (Boolean.getBoolean("projectu.clearedAreaRangeLiveRegression")) {
            ClearedAreaRangeLiveProbe.install();
            return;
        }
        if (Boolean.getBoolean("projectu.tunnelChunkWaitLiveRegression")) {
            TunnelChunkWaitLiveProbe.install();
            return;
        }
        if (Boolean.getBoolean("projectu.tunnelPiercingLiveRegression")) {
            TunnelPiercingLiveProbe.install();
            return;
        }
        if (Boolean.getBoolean("projectu.tunnelContinuousLiveRegression")) {
            TunnelContinuousLiveProbe.install();
            return;
        }
        if (Boolean.getBoolean("projectu.scaffoldClickLiveRegression")) {
            ScaffoldClickLiveProbe.install();
            return;
        }
        if (Boolean.getBoolean("projectu.globalEventLiveRegression")) {
            GlobalEventLiveProbe.install();
            return;
        }
        if (Boolean.getBoolean("projectu.killAuraLiveRegression")) {
            KillAuraLiveProbe.install();
            return;
        }
        if (Boolean.getBoolean("projectu.rtpLiveRegression") || Boolean.getBoolean("projectu.rtpLocalRegression")) {
            AutoRtpLiveProbe.install(Boolean.getBoolean("projectu.rtpLocalRegression"));
            return;
        }
        if (!Boolean.getBoolean("projectu.guiRegression")) return;

        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> {
            var client = MeteorClient.mc;
            if (ran || client == null || client.gui.overlay() != null || client.gui.screen() == null || GuiThemes.get() == null) return;

            ran = true;
            try {
                GuiInteractionRegressionTest.run(GuiThemes.get());
            } catch (Exception e) {
                throw new AssertionError("GUI regression failed", e);
            }
            MeteorClient.LOG.info("GUI regression passed.");
            client.stop();
        }));
    }
}
