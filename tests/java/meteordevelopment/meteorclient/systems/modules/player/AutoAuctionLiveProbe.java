/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.player;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.meteor.KeyInputEvent;
import meteordevelopment.meteorclient.gui.GuiKeyEvents;
import meteordevelopment.meteorclient.gui.GuiThemes;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.settings.KeybindSetting;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.meteorclient.utils.misc.input.KeyAction;
import meteordevelopment.orbit.listeners.ConsumerListener;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;

/** Disposable loopback fixture. The server substitutes /clear for an auction plugin. */
public final class AutoAuctionLiveProbe {
    private static final BlockPos CHEST = new BlockPos(0, 81, 2);
    private AutoAuction module;
    private int phase, phaseTicks, ticks;
    private final AtomicInteger commands = new AtomicInteger();

    public static void install() {
        var probe = new AutoAuctionLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, ignored -> probe.tick()));
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(PacketEvent.Sent.class, event -> {
            if (event.packet instanceof net.minecraft.network.protocol.game.ServerboundChatCommandPacket command
                && command.command().startsWith("clear @s minecraft:")) probe.commands.incrementAndGet();
        }));
    }

    private void tick() {
        if (phase == 6) return;
        if (++ticks > 1600) throw new AssertionError("Auction fixture timed out in phase " + phase);
        var mc = MeteorClient.mc;
        if (mc.player == null || mc.level == null || mc.gameMode == null || mc.getConnection() == null) return;
        var address = mc.getConnection().getConnection().getRemoteAddress();
        check(address instanceof InetSocketAddress inet && inet.getAddress().isLoopbackAddress(), "fixture requires loopback");
        phaseTicks++;
        if (phase == 0) {
            if (!mc.player.getName().getString().equals("AuctionTester") || mc.player.position().distanceToSqr(0.5, 81, 0.5) > 1
                || !mc.level.getBlockState(CHEST).is(Blocks.ENDER_CHEST) || mc.gui.screen() != null) return;
            module = Modules.get().get(AutoAuction.class);
            module.disable();
            check(AuctionRules.DONUT_COMMAND.equals(module.settings.get("sell-command").getDefaultValue()), "Donut command should be the default");
            setting("price", "2");
            setting("sell-command", "auction sell {price}");
            setting("success-message", "");
            setting("timeout-seconds", "3");
            setting("stack-limit", "2");
            ((KeybindSetting) module.settings.get("start-stop")).set(Keybind.fromKey(InputConstants.KEY_F8));
            module.enable();
            press("Use Donut SMP command");
            check(AuctionRules.DONUT_COMMAND.equals(module.settings.get("sell-command").get()), "preset must update an existing command");
            setting("sell-command", "clear @s minecraft:diamond {price}");
            press("Capture next system message");
            mc.player.connection.sendCommand("tellraw @s {\"text\":\"Unrelated server message\"}");
            phase = 10;
            phaseTicks = 0;
        } else if (phase == 10) {
            if (!hasLabel(module.getWidget(GuiThemes.get()), "Captured: Unrelated server message")) return;
            check("".equals(module.settings.get("success-message").get()), "capture must not apply an unrelated message automatically");
            press("Capture next system message");
            mc.player.connection.sendCommand("tellraw @s {\"text\":\"Removed 2 item(s) from player AuctionTester\"}");
            phase = 11;
            phaseTicks = 0;
        } else if (phase == 11) {
            if (!hasLabel(module.getWidget(GuiThemes.get()), "Captured: Removed 2 item(s) from player AuctionTester")) return;
            check("".equals(module.settings.get("success-message").get()), "capture must require explicit review");
            press("Use captured message");
            check("Removed 2 item(s) from player AuctionTester".equals(module.settings.get("success-message").get()), "reviewed message should be applied");
            MeteorClient.LOG.info("AUCTION_CAPTURE_REVIEW_PASS");
            openChest();
            phase = 1;
            phaseTicks = 0;
        } else if (phase == 1) {
            if (!(mc.gui.screen() instanceof ContainerScreen screen) || phaseTicks < 10) return;
            check(screen.getMenu().getContainer().getItem(0).is(Items.DIAMOND), "missing first server fixture stack");
            start();
            phase = 2;
            phaseTicks = 0;
        } else if (phase == 2) {
            if (phaseTicks < 10 || !module.getInfoString().startsWith("Finished:")) return;
            check(module.getInfoString().contains("2 listing"), "both listings should complete after confirmation");
            check(commands.get() == 2, "each stack should produce one command");
            check(mc.player.getInventory().countItem(Items.DIAMOND) == 0, "synthetic sale must remove transferred diamonds");
            MeteorClient.LOG.info("AUCTION_LOCAL_SUCCESS_PASS");
            setting("sell-command", "clear @s minecraft:emerald {price}");
            check(mc.gui.screen() instanceof ContainerScreen, "sale verification should reopen the chest");
            ((ContainerScreen) mc.gui.screen()).onClose();
            openChest();
            phase = 3;
            phaseTicks = 0;
        } else if (phase == 3) {
            if (!(mc.gui.screen() instanceof ContainerScreen screen) || phaseTicks < 10) return;
            check(screen.getMenu().getContainer().getItem(2).is(Items.DIAMOND), "missing rejection fixture stack");
            start();
            phase = 4;
            phaseTicks = 0;
        } else if (phase == 4) {
            if (!module.getInfoString().contains("Timed out")) return;
            check(mc.player.getInventory().countItem(Items.DIAMOND) == 2, "unconfirmed listing must leave its stack alone");
            MeteorClient.LOG.info("AUCTION_LOCAL_TIMEOUT_PASS");
            phase = 5;
            phaseTicks = 0;
        } else if (phase == 5 && phaseTicks >= 30) {
            check(commands.get() == 3, "a rejected listing must not be retried automatically");
            MeteorClient.LOG.info("AUCTION_LOCAL_NO_RETRY_PASS");
            phase = 6;
            mc.stop();
        }
    }

    private void openChest() {
        var mc = MeteorClient.mc;
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
            new BlockHitResult(new Vec3(0.5, 81.5, 2.0), Direction.NORTH, CHEST, false));
    }

    private void start() {
        check(GuiKeyEvents.canUseKeys, "keybinds should be usable in the chest screen");
        MeteorClient.EVENT_BUS.post(KeyInputEvent.get(new KeyEvent(InputConstants.KEY_F8, 0, 0, false), KeyAction.Press));
    }

    private void setting(String name, String value) {
        check(module.settings.get(name) != null && module.settings.get(name).parse(value), "could not set " + name);
    }

    private void press(String text) {
        WButton button = findButton(module.getWidget(GuiThemes.get()), text);
        check(button != null && button.action != null, "missing button " + text);
        button.action.run();
    }

    private static WButton findButton(WWidget widget, String text) {
        if (widget instanceof WButton button && text.equals(button.getText())) return button;
        if (widget instanceof WContainer container) for (var cell : container.cells) {
            WButton found = findButton(cell.widget(), text);
            if (found != null) return found;
        }
        return null;
    }

    private static boolean hasLabel(WWidget widget, String text) {
        if (widget instanceof WLabel label && text.equals(label.get())) return true;
        if (widget instanceof WContainer container) for (var cell : container.cells) {
            if (hasLabel(cell.widget(), text)) return true;
        }
        return false;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
