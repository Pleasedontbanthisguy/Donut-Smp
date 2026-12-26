/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.mixin.MinecraftAccessor;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;

/** Opt-in, loopback-only Survival test of long routes and tool supply. */
public final class TunnelContinuousLiveProbe {
    private int phase;
    private int ticks;
    private int phaseTicks;
    private double finiteStart;
    private AutoTunneler tunneler;
    private boolean injectedRejection, sawDirectRetry, repeatedRejection;
    private BlockPos rejectedTarget;
    private boolean captureVanilla, captureAutomatic, checkedAutomaticPackets;
    private int vanillaStarts, vanillaPunches, automaticStarts, automaticPunches;

    public static void install() {
        var probe = new TunnelContinuousLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
        if (Boolean.getBoolean("projectu.tunnelPacketRegression"))
            MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(PacketEvent.Sent.class, probe::observePacket));
    }

    private void tick() {
        if (phase == 7) return;
        if (++ticks > 4000) throw new AssertionError("Continuous tunnel fixture timed out in phase " + phase);
        var mc = MeteorClient.mc;
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;
        var address = mc.getConnection().getConnection().getRemoteAddress();
        check(address instanceof InetSocketAddress inet && inet.getAddress().isLoopbackAddress(), "requires loopback");
        var inventory = mc.player.getInventory();
        if (phase == 0) {
            if (!mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER) || !mc.player.onGround()
                || mc.gui.screen() != null || !inventory.getItem(0).is(Items.IRON_PICKAXE)
                || !inventory.getItem(1).is(Items.IRON_PICKAXE)
                || inventory.getItem(0).getMaxDamage() - inventory.getItem(0).getDamageValue() != 1) return;
            tunneler = Modules.get().get(AutoTunneler.class);
            tunneler.disable();
            check(tunneler.settings.get("length").getDefaultValue().equals(0), "unlimited length should be the default");
            setting("allow-multiplayer", "true");
            setting("detour-width", "0");
            setting("length", "1");
            if (Boolean.getBoolean("projectu.tunnelRejectRegression")) setting("server-wait-seconds", "3");
            setting("replace-worn-tool", "false");
            inventory.setSelectedSlot(0);
            mc.player.setYRot(0);
            tunneler.enable();
            phase = 1;
            phaseTicks = 0;
        } else if (phase == 1) {
            if (++phaseTicks < 5 || tunneler.isActive()) return;
            check(inventory.getSelectedSlot() == 0 && inventory.getItem(0).getMaxDamage() - inventory.getItem(0).getDamageValue() == 1,
                "disabling replacement must protect the worn tool");
            check(mc.level.getBlockState(new BlockPos(0, 81, 1)).is(Blocks.STONE), "the face remains intact when stopping");
            if (Boolean.getBoolean("projectu.tunnelPacketRegression")) checkVanillaMiningPacket();
            setting("replace-worn-tool", "true");
            tunneler.enable();
            phase = 2;
            MeteorClient.LOG.info("TUNNEL_SUPPLY_PROTECTION_PASS");
        } else if (phase == 2) {
            check(tunneler.isActive(), "tunneler stopped before choosing its spare");
            if (inventory.getSelectedSlot() != 1) return;
            check(runLimit() == 1, "the initial finite length must remain selected");
            setting("length", "0");
            check(runLimit() == 0, "setting unlimited must extend the active run");
            captureAutomatic = Boolean.getBoolean("projectu.tunnelPacketRegression");
            phase = 3;
            MeteorClient.LOG.info("TUNNEL_SPARE_AND_UNLIMITED_PASS");
        } else if (phase == 3) {
            check(tunneler.isActive(), "unlimited tunnel stopped before 36 blocks");
            if (captureAutomatic && automaticStarts > 0) {
                check(automaticPunches > 0, "automatic mining omitted the vanilla punch notification");
                captureAutomatic = false;
                checkedAutomaticPackets = true;
                MeteorClient.LOG.info("TUNNEL_PACKET_PARITY_PASS");
            }
            if (Boolean.getBoolean("projectu.tunnelRejectRegression") && !injectedRejection) {
                TunnelBreakConfirmation confirmation = field("confirmation", TunnelBreakConfirmation.class);
                BlockPos target = confirmation.target();
                if (target == null || !mc.level.getBlockState(target).is(Blocks.STONE)) return;
                rejectedTarget = target.immutable();
                confirmation.predictedAir();
                if (!Boolean.getBoolean("projectu.tunnelRestoredRegression")) confirmation.observe(target, false);
                setWaitTicks(confirmation, 3 * 20 - 1);
                injectedRejection = true;
                phaseTicks = 0;
                return;
            }
            if (Boolean.getBoolean("projectu.tunnelRejectRegression") && !sawDirectRetry) {
                TunnelBreakRecovery recovery = field("recovery", TunnelBreakRecovery.class);
                if (!recovery.active()) {
                    if (++phaseTicks > 20) throw new AssertionError("a rejected face without an alternate was not retried");
                    return;
                }
                check(!recovery.alternatePending() && rejectedTarget.equals(recovery.original()),
                    "the fixture must retry the rejected original without an alternate");
                sawDirectRetry = true;
                MeteorClient.LOG.info("TUNNEL_REJECTED_FACE_RETRY_PASS");
                if (Boolean.getBoolean("projectu.tunnelRetryOnly")) {
                    phase = 8;
                    phaseTicks = 0;
                    return;
                }
            }
            if (mc.player.getZ() < 36.5) return;
            if (Boolean.getBoolean("projectu.tunnelPacketRegression"))
                check(checkedAutomaticPackets, "automatic mining packet comparison did not run");
            tunneler.disable();
            check(inventory.getItem(0).is(Items.IRON_PICKAXE)
                && inventory.getItem(0).getMaxDamage() - inventory.getItem(0).getDamageValue() == 1,
                "worn tool is preserved");
            check(inventory.getItem(1).getDamageValue() > 0, "spare was used for mining");
            check(mc.level.getBlockState(new BlockPos(0, 80, 1)).isAir()
                && mc.level.getBlockState(new BlockPos(0, 81, 1)).isAir(), "both face blocks were mined");
            phase = 4;
            MeteorClient.LOG.info("TUNNEL_36_BLOCKS_PASS");
        } else if (phase == 4) {
            if (!Files.exists(Path.of("/tmp/tunnel-continuous-live/continue"))) return;
            finiteStart = mc.player.getZ();
            setting("length", "2");
            tunneler.enable();
            phase = 5;
            phaseTicks = 0;
        } else if (phase == 5) {
            if (++phaseTicks < 5 || tunneler.isActive()) return;
            double travelled = mc.player.getZ() - finiteStart;
            check(travelled >= 1.5 && travelled <= 2.5, "explicit finite length must still stop after two blocks");
            setting("length", "0");
            tunneler.enable();
            phase = 6;
            phaseTicks = 0;
            MeteorClient.LOG.info("TUNNEL_FINITE_PASS");
        } else if (phase == 6) {
            if (++phaseTicks < 5 || tunneler.isActive()) return;
            check(mc.player.getZ() >= 38.5 && mc.player.getZ() < 40, "the tunneler must stop before the lava");
            check(mc.level.getBlockState(new BlockPos(0, 81, 41)).is(Blocks.LAVA), "lava must remain sealed");
            check(mc.player.getHealth() >= 20 && mc.player.getY() >= 79.9, "the player remains safe");
            phase = 7;
            MeteorClient.LOG.info("TUNNEL_HAZARD_PASS");
            MeteorClient.LOG.info("TUNNEL_CONTINUOUS_LIVE_PASS");
            mc.stop();
        } else if (phase == 8) {
            if (!repeatedRejection) {
                check(tunneler.isActive(), "the first retry stopped before a second rejection");
                TunnelBreakConfirmation confirmation = field("confirmation", TunnelBreakConfirmation.class);
                if (!rejectedTarget.equals(confirmation.target()) || !mc.level.getBlockState(rejectedTarget).is(Blocks.STONE)) {
                    if (++phaseTicks > 20) throw new AssertionError("the retry did not resume mining the original face");
                    return;
                }
                confirmation.predictedAir();
                confirmation.observe(rejectedTarget, false);
                setWaitTicks(confirmation, 3 * 20 - 1);
                repeatedRejection = true;
                phaseTicks = 0;
                return;
            }
            if (!tunneler.isActive()) {
                String reason = field("lastStop", TunnelStopRecord.class).message(mc.level);
                check(reason != null && reason.contains("server did not accept"), "a repeated rejection must stop safely");
                phase = 7;
                MeteorClient.LOG.info("TUNNEL_BOUNDED_RETRY_PASS");
                mc.stop();
            } else if (++phaseTicks > 20) throw new AssertionError("a repeated rejection must not retry forever");
        }
    }

    private int runLimit() {
        try {
            var field = AutoTunneler.class.getDeclaredField("limit");
            field.setAccessible(true);
            return field.getInt(tunneler);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private void observePacket(PacketEvent.Sent event) {
        var mc = MeteorClient.mc;
        if (mc.getConnection() == null || event.connection != mc.getConnection().getConnection()) return;
        if (event.packet instanceof ServerboundPlayerActionPacket action
            && action.getAction() == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK) {
            if (captureVanilla) vanillaStarts++;
            if (captureAutomatic) automaticStarts++;
        } else if (event.packet instanceof ServerboundPunchPacket) {
            if (captureVanilla && vanillaStarts > 0) vanillaPunches++;
            if (captureAutomatic && automaticStarts > 0) automaticPunches++;
        }
    }

    private void checkVanillaMiningPacket() {
        var mc = MeteorClient.mc;
        var inventory = mc.player.getInventory();
        var previousHit = mc.hitResult;
        float previousYaw = mc.player.getYRot(), previousPitch = mc.player.getXRot();
        int previousSlot = inventory.getSelectedSlot();
        try {
            inventory.setSelectedSlot(1);
            Vec3 aim = Vec3.atCenterOf(new BlockPos(0, 81, 1));
            mc.player.setYRot((float) Rotations.getYaw(aim));
            mc.player.setXRot((float) Rotations.getPitch(aim));
            Vec3 eye = mc.player.getEyePosition();
            var hit = mc.level.clip(new ClipContext(eye, eye.add(mc.player.getViewVector(1).scale(mc.player.blockInteractionRange())),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
            check(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(new BlockPos(0, 81, 1)),
                "vanilla fixture must target the same stone face");
            mc.hitResult = hit;
            ((MinecraftAccessor) mc).meteor$setMissTime(0);
            captureVanilla = true;
            ((MinecraftAccessor) mc).meteor$leftClick();
            check(vanillaStarts == 1 && vanillaPunches == 1,
                "vanilla mining must send a start action followed by a punch notification");
            continueVanillaAttack();
            captureVanilla = false;
            check(vanillaStarts == 1 && vanillaPunches == 2,
                "vanilla continued mining must send a second punch notification");
            MeteorClient.LOG.info("TUNNEL_VANILLA_PACKET_BASELINE_PASS");
        } finally {
            captureVanilla = false;
            mc.gameMode.stopDestroyBlock();
            inventory.setSelectedSlot(previousSlot);
            mc.player.setYRot(previousYaw);
            mc.player.setXRot(previousPitch);
            mc.hitResult = previousHit;
        }
    }

    private static void continueVanillaAttack() {
        try {
            var method = net.minecraft.client.Minecraft.class.getDeclaredMethod("continueAttack", boolean.class);
            method.setAccessible(true);
            method.invoke(MeteorClient.mc, true);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private <T> T field(String name, Class<T> type) {
        try {
            var field = AutoTunneler.class.getDeclaredField(name);
            field.setAccessible(true);
            return type.cast(field.get(tunneler));
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static void setWaitTicks(TunnelBreakConfirmation confirmation, int ticks) {
        try {
            var field = TunnelBreakConfirmation.class.getDeclaredField("waitTicks");
            field.setAccessible(true);
            field.setInt(confirmation, ticks);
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
