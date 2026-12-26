package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.Items;

import java.net.InetSocketAddress;

/** Opt-in loopback test for mining with a piercing weapon and an ordinary tool. */
public final class TunnelPiercingLiveProbe {
    private AutoTunneler tunneler;
    private int phase, ticks, phaseTicks, starts, punches;
    private boolean capture;

    public static void install() {
        var probe = new TunnelPiercingLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(PacketEvent.Sent.class, probe::observe));
    }

    private void tick() {
        var mc = MeteorClient.mc;
        if (phase == 3 || mc.player == null || mc.level == null || mc.getConnection() == null) return;
        check(++ticks < 1500, "fixture timed out in phase " + phase);
        var address = mc.getConnection().getConnection().getRemoteAddress();
        check(address instanceof InetSocketAddress inet && inet.getAddress().isLoopbackAddress(), "requires loopback");
        var inventory = mc.player.getInventory();
        if (phase == 0) {
            if (!mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER) || !mc.player.onGround()
                || mc.gui.screen() != null || !inventory.getItem(0).is(Items.IRON_SPEAR)
                || !inventory.getItem(1).is(Items.IRON_PICKAXE)) return;
            check(inventory.getItem(0).has(DataComponents.PIERCING_WEAPON), "spear must have piercing component");
            check(!inventory.getItem(1).has(DataComponents.PIERCING_WEAPON), "pickaxe must not have piercing component");
            tunneler = Modules.get().get(AutoTunneler.class);
            tunneler.disable();
            setting("record-session-trace", "true");
            setting("allow-multiplayer", "true");
            setting("preview-only", "false");
            setting("length", "1");
            setting("detour-width", "0");
            setting("turn-speed", "45");
            inventory.setSelectedSlot(0);
            mc.player.setYRot(0);
            mc.player.setXRot(0);
            starts = punches = 0;
            capture = true;
            tunneler.enable();
            phase = 1;
        } else if (phase == 1) {
            check(starts == 0, "piercing weapon sent a normal block-break start");
            if (tunneler.isActive()) return;
            capture = false;
            check(stopReason().contains("piercing weapon"), "stop should explain which tool to change");
            check(!mc.level.getBlockState(new BlockPos(0, 81, 1)).isAir(), "face must remain intact");
            StringBuilder spearReport = new StringBuilder();
            tunneler.appendTroubleshootingReport(spearReport);
            check(spearReport.toString().contains("Automatically stopped"), "automatic stop must remain in the trace");
            check(!spearReport.toString().contains("Mining target selected"), "the spear must stop before target selection");
            check(!spearReport.toString().contains("PrivacyProbe"), "trace must not disclose a player name");
            MeteorClient.LOG.info("TUNNEL_PIERCING_GUARD_PASS");
            inventory.setSelectedSlot(1);
            mc.player.setYRot(0);
            mc.player.setXRot(0);
            starts = punches = 0;
            capture = true;
            tunneler.enable();
            phase = 2;
        } else if (phase == 2) {
            if (tunneler.isActive()) return;
            capture = false;
            check(starts > 0 && punches > 0, "pickaxe must send mining start and punch");
            check(mc.level.getBlockState(new BlockPos(0, 80, 1)).isAir()
                && mc.level.getBlockState(new BlockPos(0, 81, 1)).isAir(), "server-confirmed face must be mined");
            check(mc.player.getZ() >= 1.3, "player should advance through the tunnel");
            StringBuilder pickaxeReport = new StringBuilder();
            tunneler.appendTroubleshootingReport(pickaxeReport);
            String report = pickaxeReport.toString();
            check(report.contains("Mining target selected"), "pickaxe targets should appear in the trace");
            check(report.contains("Matching server air update observed"), "server observations should appear in the trace");
            check(report.contains("Break confirmed"), "server-confirmed breaks should appear in the trace");
            check(!report.contains("PrivacyProbe") && !report.contains("0, 80, 1"), "trace must not expose names or block coordinates");
            phase = 3;
            MeteorClient.LOG.info("TUNNEL_PIERCING_LIVE_PASS");
            mc.stop();
        }
    }

    private void observe(PacketEvent.Sent event) {
        var mc = MeteorClient.mc;
        if (!capture || mc.getConnection() == null || event.connection != mc.getConnection().getConnection()) return;
        if (event.packet instanceof ServerboundPlayerActionPacket action
            && action.getAction() == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK) starts++;
        if (event.packet instanceof ServerboundPunchPacket) punches++;
    }

    private String stopReason() {
        try {
            var field = AutoTunneler.class.getDeclaredField("lastStop");
            field.setAccessible(true);
            return ((TunnelStopRecord) field.get(tunneler)).message(MeteorClient.mc.level);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private void setting(String name, String value) {
        check(tunneler.settings.get(name) != null && tunneler.settings.get(name).parse(value), "could not set " + name);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
