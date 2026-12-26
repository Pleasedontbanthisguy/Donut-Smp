/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.player;

import com.mojang.blaze3d.platform.InputConstants;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.mixin.KeyMappingAccessor;
import meteordevelopment.meteorclient.mixin.MultiPlayerGameModeAccessor;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.render.Freecam;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.misc.input.Input;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class AutoClicker extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> inScreens = sgGeneral.add(new BoolSetting.Builder()
        .name("while-in-screens")
        .description("Whether to click while a screen is open.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Mode> leftClickMode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("mode-left")
        .description("The method of clicking for left clicks.")
        .defaultValue(Mode.Press)
        .onChanged(mode -> {
            leftClickTimer = 0;
            if (mode != Mode.Hold) releaseAttackHold();
            if (mode == Mode.Disabled) releaseBodyBreak();
        })
        .build()
    );

    private final Setting<Integer> leftClickDelay = sgGeneral.add(new IntSetting.Builder()
        .name("delay-left")
        .description("The amount of delay between left clicks in ticks.")
        .defaultValue(2)
        .min(0)
        .sliderMax(60)
        .visible(() -> leftClickMode.get() == Mode.Press)
        .build()
    );

    private final Setting<Boolean> mineFromPlayer = sgGeneral.add(new BoolSetting.Builder()
        .name("mine-from-player-in-freecam")
        .description("Aim automatic left clicks from your player's view while Freecam is active. Manual use still follows the camera.")
        .defaultValue(true)
        .build());

    private final Setting<Mode> rightClickMode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("mode-right")
        .description("The method of clicking for right clicks.")
        .defaultValue(Mode.Press)
        .onChanged(mode -> {
            rightClickTimer = 0;
            if (mode != Mode.Hold) releaseUseHold();
        })
        .build()
    );

    private final Setting<Integer> rightClickDelay = sgGeneral.add(new IntSetting.Builder()
        .name("delay-right")
        .description("The amount of delay between right clicks in ticks.")
        .defaultValue(2)
        .min(0)
        .sliderMax(60)
        .visible(() -> rightClickMode.get() == Mode.Press)
        .build()
    );

    private int rightClickTimer, leftClickTimer;
    private BlockPos bodyBreaking;
    private boolean attackHeld, useHeld;

    public AutoClicker() {
        super(Categories.Player, "auto-clicker", "Automatically clicks.");
    }

    @Override
    public void onActivate() {
        rightClickTimer = 0;
        leftClickTimer = 0;
    }

    @Override
    public void onDeactivate() {
        releaseBodyBreak();
        releaseAttackHold();
        releaseUseHold();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        releaseBodyBreak();
        releaseAttackHold();
        releaseUseHold();
        leftClickTimer = rightClickTimer = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        boolean fromBody = miningFromBody();
        if (!fromBody) releaseBodyBreak();
        if ((fromBody || !inScreens.get()) && mc.gui.screen() != null) {
            releaseBodyBreak();
            releaseAttackHold();
            releaseUseHold();
            return;
        }

        switch (leftClickMode.get()) {
            case Disabled -> {
            }
            case Hold -> {
                attackHeld = true;
                mc.options.keyAttack.setDown(true);
            }
            case Press -> {
                leftClickTimer++;
                if (leftClickTimer > leftClickDelay.get()) {
                    try {
                        if (fromBody) withPlayerTarget(false, Utils::leftClick);
                        else Utils.leftClick();
                    } finally {
                        mc.options.keyAttack.setDown(physicalDown(mc.options.keyAttack));
                    }
                    leftClickTimer = 0;
                }
            }
        }

        switch (rightClickMode.get()) {
            case Disabled -> {
            }
            case Hold -> {
                useHeld = true;
                mc.options.keyUse.setDown(true);
            }
            case Press -> {
                rightClickTimer++;
                if (rightClickTimer > rightClickDelay.get()) {
                    Utils.rightClick();
                    rightClickTimer = 0;
                }
            }
        }
    }

    private void releaseAttackHold() {
        if (!attackHeld) return;
        attackHeld = false;
        mc.options.keyAttack.setDown(physicalDown(mc.options.keyAttack));
    }

    private void releaseUseHold() {
        if (!useHeld) return;
        useHeld = false;
        mc.options.keyUse.setDown(physicalDown(mc.options.keyUse));
    }

    private static boolean physicalDown(KeyMapping mapping) {
        var key = ((KeyMappingAccessor) mapping).meteor$getKey();
        if (key.equals(InputConstants.UNKNOWN) || key.getValue() < 0) return false;
        return key.getType() == InputConstants.Type.MOUSE
            ? Input.isButtonPressed(key.getValue()) : Input.isKeyPressed(key.getValue());
    }

    public boolean miningFromBody() {
        return isActive() && mineFromPlayer.get() && leftClickMode.get() != Mode.Disabled
            && mc.player != null && mc.player.isAlive() && !mc.player.isSpectator() && mc.gameMode != null
            && Modules.get().isActive(Freecam.class);
    }

    public boolean holdsAttackFromBody() {
        return miningFromBody() && leftClickMode.get() == Mode.Hold && mc.gui.screen() == null;
    }

    /** A local snapshot for troubleshooting; it does not establish that the server accepted an action. */
    public String troubleshootingStatus() {
        if (!isActive()) return "disabled";
        if (mc.player == null || mc.level == null || mc.gameMode == null) return "world unavailable";
        return "left " + leftClickMode.get() + ", right " + rightClickMode.get()
            + ", player target " + miningFromBody() + ", attack held " + mc.options.keyAttack.isDown()
            + ", tracked body break " + (bodyBreaking != null) + ", client breaking " + mc.gameMode.isDestroying()
            + ", using item " + mc.player.isUsingItem() + ", screen open " + (mc.gui.screen() != null);
    }

    public void appendTroubleshootingReport(StringBuilder out) {
        out.append("\nAuto Clicker: ").append(isActive() ? "enabled" : "disabled")
            .append(" | left mode/delay: ").append(leftClickMode.get()).append('/').append(leftClickDelay.get())
            .append(" | right mode/delay: ").append(rightClickMode.get()).append('/').append(rightClickDelay.get())
            .append(" | mine from player in Freecam: ").append(mineFromPlayer.get())
            .append(" | while in screens: ").append(inScreens.get()).append('\n');
        out.append("Freecam active: ").append(Modules.get().isActive(Freecam.class))
            .append(" | state at copy time: ").append(troubleshootingStatus()).append('\n');
        out.append("Client breaking state and input do not confirm that the server accepted a break.\n");
    }

    public void withPlayerTarget(boolean continueOnMiss, Runnable attack) {
        var player = mc.player;
        if (player == null) return;
        HitResult bodyHit = player.pick(player.blockInteractionRange(), 1, false);
        if (bodyHit.getType() != HitResult.Type.BLOCK && !continueOnMiss) return;

        HitResult cameraHit = mc.hitResult;
        try {
            mc.hitResult = bodyHit;
            attack.run();
        } finally {
            mc.hitResult = cameraHit;
        }
        bodyBreaking = bodyHit instanceof BlockHitResult block && bodyHit.getType() == HitResult.Type.BLOCK
            && mc.gameMode != null && mc.gameMode.isDestroying()
            && block.getBlockPos().equals(((MultiPlayerGameModeAccessor) mc.gameMode).meteor$getCurrentBreakingBlockPos())
            ? block.getBlockPos() : null;
    }

    /** Give a reachable camera-selected container its normal use tick. The next mining tick can start again. */
    public void yieldToContainerUse() {
        if (!miningFromBody() || bodyBreaking == null || mc.gui.screen() != null || mc.level == null
            || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockPos target = hit.getBlockPos();
        if (!mc.level.getChunkSource().hasChunk(target.getX() >> 4, target.getZ() >> 4)) return;
        var state = mc.level.getBlockState(target);
        if (!(state.getBlock() instanceof AbstractChestBlock<?>) && !state.is(Blocks.BARREL)
            && !(state.getBlock() instanceof ShulkerBoxBlock)) return;

        Vec3 eye = mc.player.getEyePosition();
        double range = mc.player.blockInteractionRange();
        if (eye.distanceToSqr(hit.getLocation()) > range * range) return;
        Vec3 inside = hit.getLocation().lerp(Vec3.atCenterOf(target), 0.001);
        var reachable = mc.level.clip(new ClipContext(eye, inside, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        if (reachable.getType() == HitResult.Type.BLOCK && reachable.getBlockPos().equals(target)) releaseBodyBreak();
    }

    private void releaseBodyBreak() {
        if (bodyBreaking != null && mc.gameMode != null && mc.gameMode.isDestroying()
            && bodyBreaking.equals(((MultiPlayerGameModeAccessor) mc.gameMode).meteor$getCurrentBreakingBlockPos())) {
            mc.gameMode.stopDestroyBlock();
        }
        bodyBreaking = null;
    }

    public enum Mode {
        Disabled,
        Hold,
        Press
    }
}
