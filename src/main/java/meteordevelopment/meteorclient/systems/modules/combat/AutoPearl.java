/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.combat;

import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.meteor.KeyInputEvent;
import meteordevelopment.meteorclient.events.meteor.MouseClickEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.KeybindSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.meteorclient.utils.misc.input.KeyAction;
import meteordevelopment.meteorclient.mixininterface.IMultiPlayerGameMode;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** One explicitly triggered throw sequence for practice in a private world. */
public final class AutoPearl extends Module {
    private final Setting<Keybind> throwPair = settings.getDefaultGroup().add(new KeybindSetting.Builder()
        .name("throw-pair").description("Throw a pearl and follow it with a wind charge along your current aim.")
        .defaultValue(Keybind.none()).build());

    private final Setting<Integer> delay = settings.getDefaultGroup().add(new IntSetting.Builder()
        .name("follow-up-delay").description("Ticks between the pearl and the wind charge.")
        .defaultValue(2).range(1, 10).sliderRange(1, 10).build());

    private record Attempt(ClientLevel level, LocalPlayer player, Vec3 origin, Vec3 aim, int selectedSlot,
                           int pearlSlot, int chargeSlot, int ticks, boolean pearlUsed) {}

    private Attempt attempt;

    public AutoPearl() {
        super(Categories.Combat, "auto-pearl", "Throws a pearl and wind charge on request in a private singleplayer world.");
    }

    @EventHandler
    private void onKey(KeyInputEvent event) {
        if (event.action == KeyAction.Press && throwPair.get().matches(event.input)) start();
    }

    @EventHandler
    private void onMouse(MouseClickEvent event) {
        if (event.action == KeyAction.Press && throwPair.get().matches(event.input)) start();
    }

    private void start() {
        if (attempt != null || mc.gui.screen() != null || mc.player == null || mc.level == null) return;
        if (!inPrivateWorld()) {
            warning("Auto Pearl is available in private singleplayer worlds.");
            return;
        }
        var player = mc.player;
        if (!canThrow(player)) return;
        int pearl = readySlot(player, Items.ENDER_PEARL);
        int charge = readySlot(player, Items.WIND_CHARGE);
        if (pearl < 0 || charge < 0) {
            warning("Place a pearl and a wind charge that are ready to use in your hotbar.");
            return;
        }
        attempt = new Attempt(mc.level, player, player.position(), player.getLookAngle(),
            player.getInventory().getSelectedSlot(), pearl, charge, 0, false);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Attempt current = attempt;
        if (current == null) return;
        LocalPlayer player = current.player();
        if (mc.level != current.level() || mc.player != player || !inPrivateWorld() || !canThrow(player)
            || player.getInventory().getSelectedSlot() != current.selectedSlot()
            || player.position().distanceToSqr(current.origin()) > 0.0625
            || player.getLookAngle().dot(current.aim()) < 0.99939) {
            attempt = null;
            if (mc.level == current.level() && mc.player == player) warning("Auto Pearl interrupted.");
            return;
        }

        // A missing or cooling down charge must stop the sequence before the first item is spent.
        if (!isReady(player, current.chargeSlot(), Items.WIND_CHARGE)) {
            attempt = null;
            warning("The wind charge is no longer ready.");
            return;
        }
        if (!current.pearlUsed()) {
            attempt = null;
            if (!use(player, current.pearlSlot(), Items.ENDER_PEARL)) {
                warning("The pearl could not be used.");
                return;
            }
            attempt = new Attempt(current.level(), player, current.origin(), current.aim(), current.selectedSlot(),
                current.pearlSlot(), current.chargeSlot(), delay.get(), true);
        } else if (current.ticks() > 1) {
            attempt = new Attempt(current.level(), player, current.origin(), current.aim(), current.selectedSlot(),
                current.pearlSlot(), current.chargeSlot(), current.ticks() - 1, true);
        } else {
            attempt = null;
            if (!use(player, current.chargeSlot(), Items.WIND_CHARGE)) warning("The wind charge could not be used.");
        }
    }

    private boolean inPrivateWorld() {
        var server = mc.getSingleplayerServer();
        return server != null && !server.isPublished();
    }

    private boolean canThrow(LocalPlayer player) {
        return mc.gameMode != null && mc.gui.screen() == null && mc.getCameraEntity() == player
            && player.isAlive() && !player.isSpectator() && !player.isPassenger() && !player.isUsingItem()
            && player.onGround();
    }

    private static int readySlot(LocalPlayer player, Item item) {
        int selected = player.getInventory().getSelectedSlot();
        if (isReady(player, selected, item)) return selected;
        for (int slot = 0; slot < 9; slot++) {
            if (slot != selected && isReady(player, slot, item)) return slot;
        }
        return -1;
    }

    private static boolean isReady(LocalPlayer player, int slot, Item item) {
        var stack = player.getInventory().getItem(slot);
        return stack.is(item) && !player.getCooldowns().isOnCooldown(stack);
    }

    private boolean use(LocalPlayer player, int slot, Item item) {
        if (!isReady(player, slot, item)) return false;
        var inventory = player.getInventory();
        var gameMode = mc.gameMode;
        if (gameMode == null) return false;
        int previous = inventory.getSelectedSlot();
        inventory.setSelectedSlot(slot);
        try {
            return gameMode.useItem(player, InteractionHand.MAIN_HAND).consumesAction();
        } finally {
            if (mc.player == player && mc.gameMode == gameMode && previous != slot && inventory.getSelectedSlot() == slot) {
                inventory.setSelectedSlot(previous);
                ((IMultiPlayerGameMode) gameMode).meteor$syncSelected();
            }
        }
    }

    @Override
    public void onDeactivate() {
        attempt = null;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        attempt = null;
    }
}
