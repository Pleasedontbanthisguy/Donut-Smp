/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.player;

import meteordevelopment.meteorclient.events.entity.player.InteractBlockEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.meteor.KeyInputEvent;
import meteordevelopment.meteorclient.events.meteor.MouseClickEvent;
import meteordevelopment.meteorclient.events.packets.InventoryEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WVerticalList;
import meteordevelopment.meteorclient.mixininterface.IMultiPlayerGameMode;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.meteorclient.utils.misc.input.KeyAction;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.SectionPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Lists matching stacks from one manually opened physical Ender Chest. */
public final class AutoAuction extends Module {
    private final Setting<Item> item = settings.getDefaultGroup().add(new ItemSetting.Builder()
        .name("item").description("Item to withdraw from the Ender Chest.").defaultValue(Items.DIAMOND).build());
    private final Setting<Long> price = settings.getDefaultGroup().add(new LongSetting.Builder()
        .name("price").description("Listing price; set a positive amount before starting.")
        .defaultValue(0L).range(0, Long.MAX_VALUE).build());
    private final Setting<Boolean> perItem = settings.getDefaultGroup().add(new BoolSetting.Builder()
        .name("price-per-item").description("Multiply the price by each stack's count before listing.")
        .defaultValue(false).build());
    private final Setting<String> command = settings.getDefaultGroup().add(new StringSetting.Builder()
        .name("sell-command").description("Server command with {price}; for example ah sell {price}.")
        .defaultValue(AuctionRules.DONUT_COMMAND).build());
    private final Setting<String> confirmation = settings.getDefaultGroup().add(new StringSetting.Builder()
        .name("success-message").description("Exact server system message for a successful listing. Required to start.")
        .defaultValue("").build());
    private final Setting<Integer> limit = settings.getDefaultGroup().add(new IntSetting.Builder()
        .name("stack-limit").description("Maximum number of stacks to list in one run.")
        .defaultValue(1).range(1, 64).sliderRange(1, 16).build());
    private final Setting<Integer> timeout = settings.getDefaultGroup().add(new IntSetting.Builder()
        .name("timeout-seconds").description("Stop if a server response is not received in time.")
        .defaultValue(15).range(3, 120).sliderRange(3, 60).build());
    private final Setting<Keybind> startKey = settings.getDefaultGroup().add(new KeybindSetting.Builder()
        .name("start-stop").description("Start or stop while your physical Ender Chest is open.")
        .defaultValue(Keybind.none()).build());

    private enum Phase { Idle, ReopenForTransfer, WaitTransfer, Sell, WaitSale, ReopenSaleCheck, WaitSaleCheck }
    private volatile Phase phase = Phase.Idle;
    private ClientLevel observedLevel;
    private BlockHitResult observedChest;
    private int observationAge, readyMenu = -1, elapsed, sold;
    private LocalPlayer player;
    private ClientLevel level;
    private Connection connection;
    private Item selectedItem;
    private String sellTemplate, successText;
    private long unitPrice;
    private boolean priceIsPerItem, successSeen;
    private int runLimit, timeoutTicks, sourceSlot, hotbarSlot, previousSlot;
    private ItemStack expected = ItemStack.EMPTY, firstStack = ItemStack.EMPTY;
    private ChestMenu previousMenu;
    private BlockHitResult chest;
    private boolean opening;
    private volatile Object token;
    private volatile Object captureToken;
    private Connection captureConnection;
    private String capturedMessage;
    private String status = "Idle";

    public AutoAuction() {
        super(Categories.Player, "auto-auction", "Lists selected Ender Chest stacks using a server auction command.");
    }

    @Override public void onActivate() { clearCapture(); reset(); }
    @Override public void onDeactivate() {
        if (saleUncertain()) {
            restoreSlot();
            warning("Listing result is unknown. Check your auction before retrying.");
        }
        clearCapture();
        reset();
    }
    @EventHandler private void onLeave(GameLeftEvent event) { clearCapture(); reset(); }

    @Override
    public WWidget getWidget(GuiTheme theme) {
        WVerticalList list = theme.verticalList();
        var preset = list.add(theme.button("Use Donut SMP command")).widget();
        preset.action = () -> {
            if (phase != Phase.Idle) { warning("Stop the current run first."); return; }
            command.set(AuctionRules.DONUT_COMMAND);
            info("Sell command set to /ah sell {price}.");
        };
        list.add(theme.label("Capture the next server message after a manual listing."));
        list.add(theme.label("Review it before applying: unrelated messages can arrive first."));
        String preview = capturedMessage == null ? "(none)" : capturedMessage;
        if (preview.length() > 100) preview = preview.substring(0, 100) + "...";
        list.add(theme.label("Captured: " + preview));
        var capture = list.add(theme.button("Capture next system message")).widget();
        capture.action = this::beginCapture;
        var copy = list.add(theme.button("Copy captured message")).widget();
        copy.action = () -> {
            if (capturedMessage == null) { warning("No captured message to copy."); return; }
            mc.keyboardHandler.setClipboard(capturedMessage);
            info("Captured message copied. Review it before applying.");
        };
        var apply = list.add(theme.button("Use captured message")).widget();
        apply.action = this::applyCapture;
        return list;
    }

    private void beginCapture() {
        if (!isActive() || phase != Phase.Idle || mc.getConnection() == null || mc.level == null) {
            warning("Enable Auto Auction in a world and stop any current run first.");
            return;
        }
        capturedMessage = null;
        captureConnection = mc.getConnection().getConnection();
        captureToken = new Object();
        info("Capturing the next server system message. Review it before applying.");
    }

    private void applyCapture() {
        if (phase != Phase.Idle || capturedMessage == null) {
            warning("Stop the current run and capture a message first.");
            return;
        }
        confirmation.set(capturedMessage);
        capturedMessage = null;
        info("Captured message applied as the listing confirmation.");
    }

    private void clearCapture() {
        captureToken = null;
        captureConnection = null;
        capturedMessage = null;
    }

    @EventHandler
    private void onInteract(InteractBlockEvent event) {
        if (opening || phase != Phase.Idle || mc.level == null) return;
        if (mc.level.getBlockState(event.result.getBlockPos()).is(Blocks.ENDER_CHEST)) {
            observedLevel = mc.level;
            observedChest = event.result;
            observationAge = 0;
            readyMenu = -1;
        } else {
            observedChest = null;
            readyMenu = -1;
        }
    }

    @EventHandler
    private void onKey(KeyInputEvent event) {
        if (event.action != KeyAction.Press) return;
        if (startKey.get().matches(event.input)) toggleRun();
        else if (phase != Phase.Idle) stop("Stopped by keyboard input.");
    }

    @EventHandler
    private void onMouse(MouseClickEvent event) {
        if (event.action != KeyAction.Press) return;
        if (startKey.get().matches(event.input)) toggleRun();
        else if (phase != Phase.Idle) stop("Stopped by mouse input.");
    }

    private void toggleRun() {
        if (phase != Phase.Idle) { stop("Stopped by request."); return; }
        if (!(mc.gui.screen() instanceof ContainerScreen screen) || mc.player == null || mc.level == null
            || mc.gameMode == null || mc.getConnection() == null || observedLevel != mc.level || observedChest == null
            || observationAge > 200 || readyMenu != screen.getMenu().containerId
            || screen.getMenu() != mc.player.containerMenu || screen.getMenu().getContainer().getContainerSize() != 27
            || !screen.getMenu().getCarried().isEmpty()) {
            warning("Enable Auto Auction, open a physical Ender Chest, then press Start/Stop.");
            return;
        }
        if (item.get() == null || item.get() == Items.AIR || price.get() <= 0
            || AuctionRules.command(command.get(), price.get(), 1, perItem.get()) == null
            || confirmation.get() == null || confirmation.get().isBlank()) {
            warning("Set an item, positive price, valid command with {price}, and the exact success message.");
            return;
        }
        captureToken = null;
        captureConnection = null;
        player = mc.player;
        level = mc.level;
        connection = mc.getConnection().getConnection();
        chest = observedChest;
        selectedItem = item.get();
        sellTemplate = command.get();
        successText = confirmation.get();
        unitPrice = price.get();
        priceIsPerItem = perItem.get();
        runLimit = limit.get();
        timeoutTicks = timeout.get() * 20;
        previousSlot = player.getInventory().getSelectedSlot();
        sold = 0;
        firstStack = ItemStack.EMPTY;
        token = new Object();
        if (!validChest()) { stop("The original Ender Chest is out of reach or no longer visible."); return; }
        if (!takeStack(screen)) stop("No matching stack and empty hotbar slot available.");
    }

    private boolean takeStack(ContainerScreen screen) {
        ChestMenu menu = screen.getMenu();
        if (menu != player.containerMenu || menu.getContainer().getContainerSize() != 27 || !menu.getCarried().isEmpty()) return false;
        int source = -1, destination = -1;
        for (int i = 0; i < 27; i++) {
            ItemStack candidate = menu.getContainer().getItem(i);
            if (candidate.is(selectedItem) && (firstStack.isEmpty() || ItemStack.matches(firstStack, candidate))) {
                source = i;
                break;
            }
        }
        for (int i = 0; i < 9; i++) if (player.getInventory().getItem(i).isEmpty()) { destination = i; break; }
        if (source < 0 || destination < 0 || !menu.slots.get(source).mayPickup(player)) return false;
        ItemStack candidate = menu.getContainer().getItem(source).copy();
        if (AuctionRules.command(sellTemplate, unitPrice, candidate.getCount(), priceIsPerItem) == null) return false;
        if (firstStack.isEmpty()) firstStack = candidate.copy();
        expected = candidate;
        sourceSlot = source;
        hotbarSlot = destination;
        previousMenu = menu;
        mc.gameMode.handleContainerInput(menu.containerId, source, destination, ContainerInput.SWAP, player);
        screen.onClose();
        phase = Phase.ReopenForTransfer;
        elapsed = 0;
        status = "Checking transfer";
        return true;
    }

    @EventHandler
    private void onInventory(InventoryEvent event) {
        if (!(mc.gui.screen() instanceof ContainerScreen screen) || mc.player == null
            || screen.getMenu() != mc.player.containerMenu || event.packet.containerId() != screen.getMenu().containerId) return;
        if (phase == Phase.Idle && observedLevel == mc.level && observedChest != null && observationAge <= 200) {
            readyMenu = screen.getMenu().containerId;
        } else if (phase == Phase.WaitTransfer && mc.level == level && screen.getMenu() != previousMenu
            && screen.getMenu().getContainer().getContainerSize() == 27) {
            ChestMenu menu = screen.getMenu();
            ItemStack atDestination = menu.slots.get(54 + hotbarSlot).getItem();
            if (!menu.getCarried().isEmpty() || !menu.getContainer().getItem(sourceSlot).isEmpty()
                || !ItemStack.matches(expected, atDestination)) {
                stop("The server did not confirm the Ender Chest transfer.");
                return;
            }
            phase = Phase.Sell;
            elapsed = 0;
        } else if (phase == Phase.WaitSaleCheck && mc.level == level && screen.getMenu() != previousMenu
            && screen.getMenu().getContainer().getContainerSize() == 27) {
            ChestMenu menu = screen.getMenu();
            if (!menu.getCarried().isEmpty() || !menu.slots.get(54 + hotbarSlot).getItem().isEmpty()) {
                stop("The server did not confirm the listed stack was removed.");
                return;
            }
            sold++;
            restoreSlot();
            phase = Phase.Idle;
            if (sold >= runLimit) stop("Finished: received success messages for " + sold + " listing(s).");
            else if (!takeStack(screen)) stop("Finished: no more identical stacks or no empty hotbar slot.");
        }
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundSystemChatPacket chat) || chat.overlay()) return;
        Object pendingCapture = captureToken;
        if (pendingCapture != null && phase == Phase.Idle && event.connection == captureConnection) {
            var packetConnection = event.connection;
            mc.execute(() -> {
                if (captureToken != pendingCapture || phase != Phase.Idle || !isActive()
                    || mc.getConnection() == null || mc.getConnection().getConnection() != packetConnection) return;
                captureToken = null;
                captureConnection = null;
                capturedMessage = AuctionRules.captureMessage(chat.content().getString());
                if (capturedMessage == null) warning("Message could not be captured. Try another single-line message.");
                else info("Message captured. Reopen Auto Auction to review it before applying.");
            });
            return;
        }
        Object activeToken = token;
        if (activeToken == null || phase != Phase.WaitSale) return;
        var packetConnection = event.connection;
        mc.execute(() -> {
            if (activeToken != token || phase != Phase.WaitSale || packetConnection != connection) return;
            if (AuctionRules.matchesConfirmation(chat.content().getString(), successText)) successSeen = true;
        });
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (phase == Phase.Idle) { if (observationAge < 10000) observationAge++; return; }
        if (mc.level != level || mc.player != player || mc.gameMode == null || mc.getConnection() == null
            || mc.getConnection().getConnection() != connection || !player.isAlive()) {
            stop("World or connection changed.");
            return;
        }
        if (++elapsed > timeoutTicks) { stop("Timed out waiting for the server."); return; }
        switch (phase) {
            case ReopenForTransfer -> reopen(Phase.WaitTransfer);
            case ReopenSaleCheck -> reopen(Phase.WaitSaleCheck);
            case Sell -> sendListing();
            case WaitSale -> {
                if (mc.gui.screen() != null || player.getInventory().getSelectedSlot() != hotbarSlot) {
                    stop("Listing interrupted.");
                } else if (successSeen) {
                    phase = Phase.ReopenSaleCheck;
                    elapsed = 0;
                    status = "Checking listing";
                }
            }
            case WaitTransfer, WaitSaleCheck -> {
                if (mc.gui.screen() != null && !(mc.gui.screen() instanceof ContainerScreen)) stop("A different screen opened.");
            }
            default -> { }
        }
    }

    private void reopen(Phase waiting) {
        if (mc.gui.screen() != null || player.isShiftKeyDown() || player.isUsingItem()
            || mc.getCameraEntity() != player || !validChest()) { stop("Cannot reopen the original Ender Chest."); return; }
        phase = waiting;
        elapsed = 0;
        opening = true;
        try { mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, chest); }
        finally { opening = false; }
    }

    private boolean validChest() {
        var pos = chest.getBlockPos();
        if (level.getChunkSource().getChunk(SectionPos.blockToSectionCoord(pos.getX()),
            SectionPos.blockToSectionCoord(pos.getZ()), ChunkStatus.FULL, false) == null
            || !level.getBlockState(pos).is(Blocks.ENDER_CHEST)
            || player.getEyePosition().distanceToSqr(chest.getLocation()) > player.blockInteractionRange() * player.blockInteractionRange()) return false;
        // The hit point can be on the block boundary, outside an Ender Chest's inset outline.
        var inside = net.minecraft.world.phys.Vec3.atCenterOf(pos);
        var hit = level.clip(new ClipContext(player.getEyePosition(), inside, ClipContext.Block.OUTLINE,
            ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos);
    }

    private void sendListing() {
        if (!(mc.gui.screen() instanceof ContainerScreen screen) || screen.getMenu() != player.containerMenu
            || !ItemStack.matches(expected, player.getInventory().getItem(hotbarSlot))
            || player.getInventory().getSelectedSlot() != previousSlot) { stop("Inventory changed before listing."); return; }
        String listing = AuctionRules.command(sellTemplate, unitPrice, expected.getCount(), priceIsPerItem);
        if (listing == null) { stop("Invalid listing price or command."); return; }
        previousMenu = screen.getMenu();
        screen.onClose();
        player.getInventory().setSelectedSlot(hotbarSlot);
        ((IMultiPlayerGameMode) mc.gameMode).meteor$syncSelected();
        successSeen = false;
        // Discard callbacks queued for earlier listings in the same run.
        token = new Object();
        phase = Phase.WaitSale;
        elapsed = 0;
        status = "Waiting for listing response";
        try { player.connection.sendCommand(listing); }
        catch (RuntimeException exception) { stop("Could not send listing command."); }
    }

    private void restoreSlot() {
        if (player != null && mc.player == player && mc.gameMode != null
            && player.getInventory().getSelectedSlot() == hotbarSlot) {
            player.getInventory().setSelectedSlot(previousSlot);
            ((IMultiPlayerGameMode) mc.gameMode).meteor$syncSelected();
        }
    }

    private void stop(String message) {
        boolean uncertain = saleUncertain();
        if (uncertain) restoreSlot();
        reset();
        status = message;
        if (uncertain) warning("%s Check your auction before retrying.", message);
        else info("%s", message);
    }

    private boolean saleUncertain() {
        return phase == Phase.WaitSale || phase == Phase.ReopenSaleCheck || phase == Phase.WaitSaleCheck;
    }

    private void reset() {
        token = null;
        phase = Phase.Idle;
        observedLevel = null;
        observedChest = null;
        readyMenu = -1;
        player = null;
        level = null;
        connection = null;
        previousMenu = null;
        expected = firstStack = ItemStack.EMPTY;
        status = "Idle";
    }

    @Override public String getInfoString() { return status; }
}
