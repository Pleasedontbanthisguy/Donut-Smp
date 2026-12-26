/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.movement;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.mixin.MinecraftAccessor;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.core.BlockPos;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;

/** Opt-in Survival bridge regression against a disposable local server. */
public final class ScaffoldClickLiveProbe {
    private int phase;
    private int ticks;
    private int phaseTicks;
    private int placedCount;
    private Scaffold scaffold;

    public static void install() {
        var probe = new ScaffoldClickLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
    }

    private void tick() {
        if (phase == 6) return;
        if (++ticks > 1000) throw new AssertionError("Scaffold click fixture timed out in phase " + phase);
        var mc = MeteorClient.mc;
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;
        var address = mc.getConnection().getConnection().getRemoteAddress();
        check(address instanceof InetSocketAddress inet && inet.getAddress().isLoopbackAddress(), "requires loopback");
        var inventory = mc.player.getInventory();
        BlockPos target = new BlockPos(0, 79, 1);
        if (phase == 0) {
            if (!mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER) || !mc.player.onGround()
                || mc.gui.screen() != null || !inventory.getItem(0).is(Items.STICK) || !inventory.getItem(1).is(Items.STONE)) return;
            scaffold = Modules.get().get(Scaffold.class);
            scaffold.disable();
            setting("natural-placement", "true");
            setting("only-on-click", "true");
            setting("auto-switch", "false");
            setting("safe-walk", "true");
            setting("rotate", "true");
            inventory.setSelectedSlot(0);
            mc.player.setYRot(180);
            mc.player.setXRot(0);
            scaffold.enable();
            mc.options.keyUse.setDown(true);
            mc.options.keyDown.setDown(true);
            phase = 1;
            MeteorClient.LOG.info("SCAFFOLD_CLICK_READY");
        } else if (phase == 1 && ++phaseTicks >= 60) {
            check(inventory.getSelectedSlot() == 0 && mc.level.getBlockState(target).isAir(),
                "disabling Auto Switch must preserve the selected item and leave the bridge empty");
            check(mc.player.getY() >= 79.9, "Safe Walk must hold the player above the edge");
            check(supplyWarningActive(), "the missing usable block must trigger a warning while bridging");
            setting("auto-switch", "true");
            phase = 2;
            phaseTicks = 0;
            MeteorClient.LOG.info("SCAFFOLD_CLICK_AUTOSWITCH_ENABLED");
        } else if (phase == 2) {
            if (mc.level.getBlockState(target).is(Blocks.STONE) && inventory.getSelectedSlot() == 1) {
                check(!supplyWarningActive(), "a usable block must rearm the shortage warning");
                mc.options.keyUse.setDown(false);
                phase = 3;
                phaseTicks = 0;
                placedCount = inventory.getItem(1).getCount();
                MeteorClient.LOG.info("SCAFFOLD_CLICK_PLACED");
            } else if (++phaseTicks >= 200) {
                throw new AssertionError("Auto Switch did not place the bridge block while right-click was held");
            }
        } else if (phase == 3) {
            if (++phaseTicks < 40 || !Files.exists(Path.of("/tmp/scaffold-click-live/continue"))) return;
            check(inventory.getItem(1).getCount() == placedCount, "releasing right-click must stop placement");
            check(mc.level.getBlockState(target.south()).isAir() && mc.player.getY() >= 79.9,
                "Safe Walk must hold the player at the next empty edge after release");
            setting("only-on-click", "false");
            checkActiveUse();
            phase = 4;
            phaseTicks = 0;
            MeteorClient.LOG.info("SCAFFOLD_CLICK_RELEASE_PASS");
        } else if (phase == 4) {
            if (mc.level.getBlockState(target.south()).is(Blocks.STONE)) {
                mc.options.keyDown.setDown(false);
                scaffold.disable();
                phase = 5;
                MeteorClient.LOG.info("SCAFFOLD_AUTOMATIC_PLACED");
            } else if (++phaseTicks >= 200) {
                throw new AssertionError("Automatic mode did not place the next bridge block");
            }
        } else if (phase == 5) {
            if (!Files.exists(Path.of("/tmp/scaffold-click-live/continue-auto"))) return;
            phase = 6;
            MeteorClient.LOG.info("SCAFFOLD_CLICK_LIVE_PASS");
            mc.stop();
        }
    }

    private void setting(String name, String value) {
        check(scaffold.settings.get(name) != null && scaffold.settings.get(name).parse(value), "could not set " + name);
    }

    private void checkActiveUse() {
        var mc = MeteorClient.mc;
        ItemStack previousOffhand = mc.player.getOffhandItem().copy();
        int selected = mc.player.getInventory().getSelectedSlot();
        Vec3 previousPosition = mc.player.position();
        float previousYaw = mc.player.getYRot(), previousPitch = mc.player.getXRot();
        var previousHit = mc.hitResult;
        try {
            var prepare = Scaffold.class.getDeclaredMethod("prepareNaturalPlacement");
            var target = Scaffold.class.getDeclaredField("naturalTarget");
            var cooldown = Scaffold.class.getDeclaredField("naturalCooldown");
            var place = Scaffold.class.getDeclaredMethod("onNaturalPlacement", TickEvent.Post.class);
            prepare.setAccessible(true);
            target.setAccessible(true);
            cooldown.setAccessible(true);
            place.setAccessible(true);
            // Put the eye just over the empty bridge cell so the support face is actually reachable.
            mc.player.setPos(0.5, 80, 2.1);
            prepare.invoke(scaffold);
            Object readyTarget = target.get(scaffold);
            check(readyTarget != null, "fixture needs a valid bridge target before active item use");
            var aimMethod = readyTarget.getClass().getDeclaredMethod("aim");
            aimMethod.setAccessible(true);
            Vec3 aim = (Vec3) aimMethod.invoke(readyTarget);
            mc.player.setYRot((float) Rotations.getYaw(aim));
            mc.player.setXRot((float) Rotations.getPitch(aim));
            Vec3 eye = mc.player.getEyePosition();
            mc.hitResult = mc.level.clip(new ClipContext(eye, eye.add(mc.player.getViewVector(1).scale(mc.player.blockInteractionRange())),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
            var matches = Scaffold.class.getDeclaredMethod("matchesNaturalHit", readyTarget.getClass());
            matches.setAccessible(true);
            check((boolean) matches.invoke(scaffold, readyTarget), "fixture must aim at the exact placement face");
            check(cooldown.getInt(scaffold) == 0 && ((MinecraftAccessor) mc).meteor$getRightClickDelay() == 0,
                "fixture must be ready to attempt placement");

            mc.player.getInventory().setSelectedSlot(0);
            mc.player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
            mc.player.startUsingItem(InteractionHand.OFF_HAND);
            check(mc.player.isUsingItem() && !mc.player.isHandsBusy(), "fixture must distinguish active use from busy hands");
            float yaw = mc.player.getYRot(), pitch = mc.player.getXRot();
            prepare.invoke(scaffold);
            check(target.get(scaffold) == null && mc.player.getYRot() == yaw && mc.player.getXRot() == pitch,
                "automatic Scaffold must not prepare or turn during active item use");
            target.set(scaffold, readyTarget);
            place.invoke(scaffold, TickEvent.Post.get());
            check(target.get(scaffold) == null && mc.player.getInventory().getSelectedSlot() == 0
                    && cooldown.getInt(scaffold) == 0 && mc.level.getBlockState(new BlockPos(0, 79, 2)).isAir(),
                "automatic Scaffold must discard an earlier target without switching or attempting placement during active use");
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Cannot exercise Scaffold item-use handling", e);
        } finally {
            mc.player.stopUsingItem();
            mc.player.setItemInHand(InteractionHand.OFF_HAND, previousOffhand);
            mc.player.getInventory().setSelectedSlot(selected);
            mc.player.setPos(previousPosition.x, previousPosition.y, previousPosition.z);
            mc.player.setYRot(previousYaw);
            mc.player.setXRot(previousPitch);
            mc.hitResult = previousHit;
        }
    }

    private boolean supplyWarningActive() {
        try {
            var alertField = Scaffold.class.getDeclaredField("supplyAlert");
            alertField.setAccessible(true);
            var warnedField = ScaffoldSupplyAlert.class.getDeclaredField("warned");
            warnedField.setAccessible(true);
            return warnedField.getBoolean(alertField.get(scaffold));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Cannot inspect Scaffold supply warning", e);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
