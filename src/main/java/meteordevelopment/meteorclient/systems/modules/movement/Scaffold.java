/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.movement;

import com.google.common.collect.Streams;
import meteordevelopment.meteorclient.events.entity.player.ClipAtLedgeEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.mixin.MinecraftAccessor;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.world.AutoTunneler;
import meteordevelopment.meteorclient.utils.misc.ListMode;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.PlayerUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.meteorclient.utils.player.SlotUtils;
import meteordevelopment.meteorclient.utils.render.RenderUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.meteorclient.utils.world.BlockUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class Scaffold extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Boolean> naturalPlacement = sgGeneral.add(new BoolSetting.Builder()
        .name("natural-placement")
        .description("Turn the actual view gradually and use Minecraft's normal block interaction.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> naturalTurnSpeed = sgGeneral.add(new IntSetting.Builder()
        .name("natural-turn-speed")
        .description("Maximum camera turn in degrees per tick during natural placement.")
        .defaultValue(30)
        .range(1, 45)
        .sliderRange(1, 30)
        .visible(naturalPlacement::get)
        .build()
    );

    private final Setting<Integer> naturalDelay = sgGeneral.add(new IntSetting.Builder()
        .name("natural-place-delay")
        .description("Minimum ticks between automatic natural placement attempts. Faster placement may be rejected by servers.")
        .defaultValue(1)
        .range(1, 20)
        .sliderRange(1, 20)
        .visible(naturalPlacement::get)
        .build()
    );

    private final Setting<Double> naturalLookahead = sgGeneral.add(new DoubleSetting.Builder()
        .name("natural-lookahead")
        .description("Start aiming this far ahead while moving on solid ground. Set to zero to disable; Ahead Distance takes precedence.")
        .defaultValue(0.65)
        .range(0, 1)
        .sliderRange(0, 1)
        .visible(naturalPlacement::get)
        .build()
    );

    private final Setting<List<Block>> blocks = sgGeneral.add(new BlockListSetting.Builder()
        .name("blocks")
        .description("Selected blocks.")
        .build()
    );

    private final Setting<ListMode> blocksFilter = sgGeneral.add(new EnumSetting.Builder<ListMode>()
        .name("blocks-filter")
        .description("How to use the block list setting")
        .defaultValue(ListMode.Blacklist)
        .build()
    );

    private final Setting<Boolean> fastTower = sgGeneral.add(new BoolSetting.Builder()
        .name("fast-tower")
        .description("Whether or not to scaffold upwards faster.")
        .defaultValue(false)
        .visible(() -> !naturalPlacement.get())
        .build()
    );

    private final Setting<Double> towerSpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("tower-speed")
        .description("The speed at which to tower.")
        .defaultValue(0.5)
        .min(0)
        .sliderMax(1)
        .visible(() -> !naturalPlacement.get() && fastTower.get())
        .build()
    );

    private final Setting<Boolean> whileMoving = sgGeneral.add(new BoolSetting.Builder()
        .name("while-moving")
        .description("Allows you to tower while moving.")
        .defaultValue(false)
        .visible(() -> !naturalPlacement.get() && fastTower.get())
        .build()
    );

    private final Setting<Boolean> onlyOnClick = sgGeneral.add(new BoolSetting.Builder()
        .name("only-on-click")
        .description("Only places blocks when holding right click.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> renderSwing = sgGeneral.add(new BoolSetting.Builder()
        .name("swing")
        .description("Renders your client-side swing.")
        .defaultValue(false)
        .visible(() -> !naturalPlacement.get())
        .build()
    );

    private final Setting<Boolean> autoSwitch = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-switch")
        .description("Automatically swaps to a block before placing.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> safeWalk = sgGeneral.add(new BoolSetting.Builder()
        .name("safe-walk")
        .description("Keeps you from walking off ledges while Scaffold is enabled, even when waiting to place. Jumping overrides it.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> supplyWarning = sgGeneral.add(new BoolSetting.Builder()
        .name("warn-no-usable-blocks")
        .description("Warn once when a placement is needed but no suitable block is available for it.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
        .name("rotate")
        .description("Rotates towards the blocks being placed.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> airPlace = sgGeneral.add(new BoolSetting.Builder()
        .name("air-place")
        .description("Allow air place. This also allows you to modify scaffold radius.")
        .defaultValue(false)
        .visible(() -> !naturalPlacement.get())
        .build()
    );

    private final Setting<Double> aheadDistance = sgGeneral.add(new DoubleSetting.Builder()
        .name("ahead-distance")
        .description("How far ahead to place blocks.")
        .defaultValue(0)
        .min(0)
        .sliderMax(1)
        .visible(() -> naturalPlacement.get() || !airPlace.get())
        .build()
    );

    private final Setting<Double> placeRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("closest-block-range")
        .description("How far can scaffold place blocks when you are in air.")
        .defaultValue(4)
        .min(0)
        .sliderMax(8)
        .visible(() -> !naturalPlacement.get() && !airPlace.get())
        .build()
    );

    private final Setting<Double> radius = sgGeneral.add(new DoubleSetting.Builder()
        .name("radius")
        .description("Scaffold radius.")
        .defaultValue(0)
        .min(0)
        .max(6)
        .visible(() -> !naturalPlacement.get() && airPlace.get())
        .build()
    );

    private final Setting<Integer> blocksPerTick = sgGeneral.add(new IntSetting.Builder()
        .name("blocks-per-tick")
        .description("How many blocks to place in one tick.")
        .defaultValue(3)
        .min(1)
        .visible(() -> !naturalPlacement.get() && airPlace.get())
        .build()
    );

    // Render

    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
        .name("render")
        .description("Whether to render blocks that have been placed.")
        .defaultValue(true)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How the shapes are rendered.")
        .defaultValue(ShapeMode.Both)
        .visible(render::get)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("side-color")
        .description("The side color of the target block rendering.")
        .defaultValue(new SettingColor(197, 137, 232, 10))
        .visible(render::get)
        .build()
    );

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("line-color")
        .description("The line color of the target block rendering.")
        .defaultValue(new SettingColor(197, 137, 232))
        .visible(render::get)
        .build()
    );

    private final BlockPos.MutableBlockPos bp = new BlockPos.MutableBlockPos();
    private NaturalTarget naturalTarget;
    private int naturalCooldown;
    private final ScaffoldSupplyAlert supplyAlert = new ScaffoldSupplyAlert();

    private record NaturalTarget(ClientLevel level, LocalPlayer player, BlockPos target, BlockPos support, Direction face, Vec3 aim, boolean preview) {}

    public Scaffold() {
        super(Categories.Movement, "scaffold", "Automatically places blocks under you.");
    }

    @Override
    public void onDeactivate() {
        naturalTarget = null;
        naturalCooldown = 0;
        supplyAlert.clear();
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        naturalTarget = null;
        supplyAlert.clear();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (naturalPlacement.get()) {
            prepareNaturalPlacement();
            return;
        }
        naturalTarget = null;
        if (onlyOnClick.get() && !mc.options.keyUse.isDown()) return;

        Vec3 vec = mc.player.position().add(mc.player.getDeltaMovement()).add(0, -0.75, 0);
        if (airPlace.get()) {
            bp.set(vec.x(), vec.y(), vec.z());
        } else {
            Vec3 pos = mc.player.position();
            BlockPos below = mc.player.blockPosition().below();
            if (aheadDistance.get() != 0 && !towering() && !mc.level.getBlockState(below).getCollisionShape(mc.level, below).isEmpty()) {
                Vec3 dir = Vec3.directionFromRotation(0, mc.player.getYRot()).multiply(aheadDistance.get(), 0, aheadDistance.get());
                if (mc.options.keyUp.isDown()) pos = pos.add(dir.x, 0, dir.z);
                if (mc.options.keyDown.isDown()) pos = pos.add(-dir.x, 0, -dir.z);
                if (mc.options.keyLeft.isDown()) pos = pos.add(dir.z, 0, -dir.x);
                if (mc.options.keyRight.isDown()) pos = pos.add(-dir.z, 0, dir.x);
            }
            bp.set(pos.x, vec.y, pos.z);
        }
        if (mc.options.keyShift.isDown() && !mc.options.keyJump.isDown() && bp.getY() > mc.level.getMinY()) {
            bp.setY(bp.getY() - 1);
        }
        if (bp.getY() >= mc.player.blockPosition().getY()) {
            bp.setY(mc.player.blockPosition().getY() - 1);
        }
        BlockPos targetBlock = bp.immutable();

        if (!airPlace.get() && (BlockUtils.getPlaceSide(bp) == null)) {
            ScaffoldSearchBounds bounds = ScaffoldSearchBounds.around(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                mc.player.getEyeY(), placeRange.get(), mc.player.blockInteractionRange(), mc.level.getMinY(), mc.level.getMaxY());
            BlockPos best = null;
            double bestDistance = Double.POSITIVE_INFINITY;
            for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
                for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                    for (int y = bounds.minY(); y <= bounds.maxY(); y++) {
                        bp.set(x, y, z);
                        if (!BlockUtils.canPlace(bp)) continue;
                        Direction side = BlockUtils.getPlaceSide(bp);
                        if (side == null || !mc.player.isWithinBlockInteractionRange(bp.relative(side), 1.0)) continue;

                        double distance = bp.distSqr(targetBlock);
                        if (distance < bestDistance) {
                            bestDistance = distance;
                            best = bp.immutable();
                        }
                    }
                }
            }
            if (best == null) return;
            bp.set(best);
        }

        if (airPlace.get()) {
            List<BlockPos> blocks = new ArrayList<>();
            for (int x = (int) (bp.getX() - radius.get()); x <= bp.getX() + radius.get(); x++) {
                for (int z = (int) (bp.getZ() - radius.get()); z <= bp.getZ() + radius.get(); z++) {
                    BlockPos blockPos = BlockPos.containing(x, bp.getY(), z);
                    if (mc.player.position().distanceTo(Vec3.atCenterOf(blockPos)) <= radius.get() || (x == bp.getX() && z == bp.getZ())) {
                        blocks.add(blockPos);
                    }
                }
            }

            if (!blocks.isEmpty()) {
                blocks.sort(Comparator.comparingDouble(PlayerUtils::squaredDistanceTo));
                int counter = 0;
                for (BlockPos block : blocks) {
                    if (place(block)) {
                        counter++;
                    }

                    if (counter >= blocksPerTick.get()) {
                        break;
                    }
                }
            }
        } else {
            place(bp);
        }

        FindItemResult result = InvUtils.findInHotbar(itemStack -> validItem(itemStack, bp));
        if (fastTower.get() && mc.options.keyJump.isDown() && !mc.options.keyShift.isDown() && result.found() && (autoSwitch.get() || result.getHand() != null)) {
            Vec3 velocity = mc.player.getDeltaMovement();
            AABB playerBox = mc.player.getBoundingBox();
            if (Streams.stream(mc.level.getBlockCollisions(mc.player, playerBox.move(0, 1, 0))).toList().isEmpty()) {
                // If there is no block above the player: move the player up, so he can place another block
                if (whileMoving.get() || !PlayerUtils.isMoving()) {
                    velocity = new Vec3(velocity.x, towerSpeed.get(), velocity.z);
                }
                mc.player.setDeltaMovement(velocity);
            } else {
                // If there is a block above the player: move the player down, so he's on top of the placed block
                mc.player.setDeltaMovement(velocity.x, Math.ceil(mc.player.getY()) - mc.player.getY(), velocity.z);
                mc.player.setOnGround(true);
            }
        }
    }

    private void prepareNaturalPlacement() {
        naturalTarget = null;
        if (naturalCooldown > 0) naturalCooldown--;
        if (mc.player == null || mc.level == null || mc.gameMode == null || mc.gui.screen() != null || mc.isPaused()
            || mc.getCameraEntity() != mc.player || !mc.player.isAlive() || mc.player.isSpectator()
            || mc.player.isPassenger() || mc.player.isHandsBusy() || mc.player.isUsingItem() || mc.gameMode.isDestroying()
            || Modules.get().isActive(AutoTunneler.class) || onlyOnClick.get() && !mc.options.keyUse.isDown()) return;

        Vec3 pos = mc.player.position();
        BlockPos below = mc.player.blockPosition().below();
        if (aheadDistance.get() != 0 && !mc.options.keyJump.isDown()
            && !mc.level.getBlockState(below).getCollisionShape(mc.level, below).isEmpty()) {
            Vec3 dir = Vec3.directionFromRotation(0, mc.player.getYRot()).multiply(aheadDistance.get(), 0, aheadDistance.get());
            if (mc.options.keyUp.isDown()) pos = pos.add(dir.x, 0, dir.z);
            if (mc.options.keyDown.isDown()) pos = pos.add(-dir.x, 0, -dir.z);
            if (mc.options.keyLeft.isDown()) pos = pos.add(dir.z, 0, -dir.x);
            if (mc.options.keyRight.isDown()) pos = pos.add(-dir.z, 0, dir.x);
        }
        BlockPos target = BlockPos.containing(pos.x, mc.player.getY() - 0.75, pos.z);
        if (target.getY() >= mc.player.blockPosition().getY()) target = target.below();
        NaturalTarget candidate = null;
        BlockPos aheadTarget = null;
        if (naturalLookahead.get() > 0 && aheadDistance.get() == 0 && !mc.options.keyJump.isDown()
            && mc.player.onGround() && loaded(target)
            && !mc.level.getBlockState(target).getCollisionShape(mc.level, target).isEmpty()) {
            Vec3 facing = Vec3.directionFromRotation(0, mc.player.getYRot());
            double forward = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
            double left = (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
            Vec3 projected = ScaffoldNaturalAim.lookahead(pos, mc.player.getDeltaMovement(),
                facing.x * forward + facing.z * left, facing.z * forward - facing.x * left, naturalLookahead.get());
            BlockPos ahead = BlockPos.containing(projected.x, target.getY(), projected.z);
            if (!ahead.equals(target)) {
                aheadTarget = ahead;
                candidate = findNaturalTarget(ahead, target);
            }
        }
        if (candidate == null) candidate = findNaturalTarget(target, null);
        checkNaturalSupply(target, aheadTarget, candidate != null);
        if (candidate == null) return;
        naturalTarget = candidate;
        if (rotate.get()) {
            float yaw = (float) Rotations.getYaw(candidate.aim());
            float pitch = (float) Rotations.getPitch(candidate.aim());
            mc.player.setYRot(ScaffoldNaturalAim.steeringYaw(mc.player.getYRot(), yaw, naturalTurnSpeed.get(), candidate.preview()));
            mc.player.setXRot(ScaffoldNaturalAim.pitchStep(mc.player.getXRot(), pitch, naturalTurnSpeed.get()));
        }
    }

    private void checkNaturalSupply(BlockPos target, BlockPos ahead, boolean candidateFound) {
        if (!supplyWarning.get()) {
            supplyAlert.clear();
            return;
        }
        if (candidateFound) {
            supplyAlert.update(true, false, true);
            return;
        }
        BlockPos needed = replaceableTarget(target) ? target : replaceableTarget(ahead) ? ahead : null;
        if (needed == null) return;
        boolean available = findNaturalItem(needed).found();
        if (supplyAlert.update(true, true, available)) {
            warning("No suitable block for Scaffold here. Check your hand, hotbar, and block filter.");
        }
    }

    private boolean replaceableTarget(BlockPos target) {
        return target != null && loaded(target) && !mc.level.isOutsideBuildHeight(target)
            && mc.level.getWorldBorder().isWithinBounds(target) && mc.level.getBlockState(target).canBeReplaced();
    }

    private NaturalTarget findNaturalTarget(BlockPos target, BlockPos previewFloor) {
        if (!loaded(target) || mc.level.isOutsideBuildHeight(target) || !mc.level.getWorldBorder().isWithinBounds(target)) return null;
        BlockPos placeAt = target;
        FindItemResult item = findNaturalItem(placeAt);
        if (!item.found() || item.getHand() == null && !autoSwitch.get()) return null;
        ItemStack stack = item.isOffhand() ? mc.player.getOffhandItem() : mc.player.getInventory().getItem(item.slot());
        if (!(stack.getItem() instanceof BlockItem blockItem) || !BlockUtils.canPlaceBlock(target, true, blockItem.getBlock())) return null;
        return rotate.get() ? visibleNaturalTarget(target, previewFloor) : currentNaturalTarget(target);
    }

    private NaturalTarget currentNaturalTarget(BlockPos target) {
        if (!(mc.hitResult instanceof BlockHitResult hit) || !ScaffoldNaturalAim.matches(target, hit)
            || !validNaturalSupport(hit.getBlockPos())) return null;
        return new NaturalTarget(mc.level, mc.player, target, hit.getBlockPos().immutable(), hit.getDirection(), hit.getLocation(), false);
    }

    private NaturalTarget visibleNaturalTarget(BlockPos target, BlockPos previewFloor) {
        Vec3 eye = mc.player.getEyePosition();
        double reachSquared = mc.player.blockInteractionRange() * mc.player.blockInteractionRange();
        double bestTurn = Double.POSITIVE_INFINITY;
        NaturalTarget best = null;
        for (Direction direction : Direction.values()) {
            BlockPos support = target.relative(direction);
            if (!validNaturalSupport(support)) continue;
            Direction face = direction.getOpposite();
            Vec3 aim = ScaffoldNaturalAim.visibleAim(target, support, face, previewFloor, eye, reachSquared,
                point -> mc.level.clip(new ClipContext(eye, point, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player)),
                point -> Math.abs(Mth.wrapDegrees((float) Rotations.getYaw(point) - mc.player.getYRot()))
                    + Math.abs(Rotations.getPitch(point) - mc.player.getXRot()));
            if (aim == null) continue;
            double turn = Math.abs(Mth.wrapDegrees((float) Rotations.getYaw(aim) - mc.player.getYRot()))
                + Math.abs(Rotations.getPitch(aim) - mc.player.getXRot());
            if (turn < bestTurn) {
                bestTurn = turn;
                best = new NaturalTarget(mc.level, mc.player, target, support, face, aim, previewFloor != null);
            }
        }
        return best;
    }

    private boolean loaded(BlockPos pos) {
        return mc.level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private boolean validNaturalSupport(BlockPos pos) {
        if (!loaded(pos) || mc.level.isOutsideBuildHeight(pos) || !mc.level.getWorldBorder().isWithinBounds(pos)) return false;
        BlockState state = mc.level.getBlockState(pos);
        return !state.canBeReplaced() && state.getFluidState().isEmpty() && !BlockUtils.isClickable(state.getBlock());
    }

    private FindItemResult findNaturalItem(BlockPos target) {
        ItemStack main = mc.player.getMainHandItem();
        if (validItem(main, target)) return new FindItemResult(mc.player.getInventory().getSelectedSlot(), main.getCount());
        ItemStack offhand = mc.player.getOffhandItem();
        if (main.isEmpty() && validItem(offhand, target)) return new FindItemResult(SlotUtils.OFFHAND, offhand.getCount());
        return autoSwitch.get() ? InvUtils.find(stack -> validItem(stack, target), 0, 8) : new FindItemResult(-1, 0);
    }

    /** Select a block after vanilla updates the crosshair, before it handles held use. */
    @EventHandler
    private void onNaturalHeldUse(TickEvent.AfterPick event) {
        NaturalTarget target = naturalTarget;
        if (!naturalPlacement.get() || !onlyOnClick.get() || !autoSwitch.get() || !mc.options.keyUse.isDown()
            || target == null || mc.player != target.player() || mc.level != target.level() || mc.gameMode == null
            || mc.gui.screen() != null || mc.isPaused() || mc.getCameraEntity() != mc.player
            || !mc.player.isAlive() || mc.player.isSpectator() || mc.player.isPassenger() || mc.player.isHandsBusy()
            || mc.player.isUsingItem() || mc.gameMode.isDestroying() || Modules.get().isActive(AutoTunneler.class)
            || ((MinecraftAccessor) mc).meteor$getRightClickDelay() > 0 || !matchesNaturalHit(target)) return;

        FindItemResult item = findNaturalItem(target.target());
        if (!item.found() || item.getHand() != null) return;
        ItemStack stack = mc.player.getInventory().getItem(item.slot());
        if (!(stack.getItem() instanceof BlockItem blockItem)
            || !BlockUtils.canPlaceBlock(target.target(), true, blockItem.getBlock())) return;
        mc.player.getInventory().setSelectedSlot(item.slot());
    }

    /** Run after Minecraft sends this tick's ordinary player movement and view. */
    @EventHandler
    private void onNaturalPlacement(TickEvent.Post event) {
        NaturalTarget target = naturalTarget;
        naturalTarget = null;
        if (!naturalPlacement.get() || onlyOnClick.get() || target == null || naturalCooldown > 0 || mc.player != target.player()
            || mc.level != target.level() || mc.gameMode == null || mc.gui.screen() != null || mc.isPaused()
            || mc.getCameraEntity() != mc.player || !mc.player.isAlive() || mc.player.isSpectator()
            || mc.player.isPassenger() || mc.player.isHandsBusy() || mc.player.isUsingItem() || mc.gameMode.isDestroying()
            || ((MinecraftAccessor) mc).meteor$getRightClickDelay() > 0
            || mc.options.keyUse.isDown() || Modules.get().isActive(AutoTunneler.class)
            || !matchesNaturalHit(target)) return;

        FindItemResult item = findNaturalItem(target.target());
        if (!item.found() || item.getHand() == null && !autoSwitch.get()) return;
        ItemStack candidate = item.isOffhand() ? mc.player.getOffhandItem() : mc.player.getInventory().getItem(item.slot());
        if (!(candidate.getItem() instanceof BlockItem blockItem)
            || !BlockUtils.canPlaceBlock(target.target(), true, blockItem.getBlock())) return;
        if (item.getHand() == null) mc.player.getInventory().setSelectedSlot(item.slot());
        naturalCooldown = naturalDelay.get();
        MinecraftAccessor client = (MinecraftAccessor) mc;
        client.meteor$startUseItem();
        if (!mc.level.getBlockState(target.target()).canBeReplaced()) {
            // Shorten vanilla's use cooldown only after our block was actually placed.
            client.meteor$setRightClickDelay(Math.min(client.meteor$getRightClickDelay(), naturalDelay.get()));
            if (render.get()) RenderUtils.renderTickingBlock(target.target(), sideColor.get(), lineColor.get(), shapeMode.get(), 0, 8, true, false);
        }
    }

    private boolean matchesNaturalHit(NaturalTarget target) {
        if (!(mc.hitResult instanceof BlockHitResult hit) || !ScaffoldNaturalAim.matches(target.target(), hit)
            || !hit.getBlockPos().equals(target.support()) || hit.getDirection() != target.face()
            || !validNaturalSupport(target.support()) || !loaded(target.target())) return false;
        Vec3 eye = mc.player.getEyePosition();
        double reach = mc.player.blockInteractionRange();
        var actual = mc.level.clip(new ClipContext(eye, eye.add(mc.player.getViewVector(1).scale(reach)),
            ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        return ScaffoldNaturalAim.matches(target.target(), actual) && actual.getBlockPos().equals(target.support())
            && actual.getDirection() == target.face() && eye.distanceToSqr(hit.getLocation()) <= reach * reach;
    }

    @EventHandler
    private void onClipAtLedge(ClipAtLedgeEvent event) {
        // Placement input and ledge protection are independent. Classic can also suppress vanilla sneak clipping.
        if (safeWalk.get() && isActive() && !mc.options.keyJump.isDown()) event.setClip(true);
    }

    public boolean scaffolding() {
        return isActive() && (!onlyOnClick.get() || (onlyOnClick.get() && mc.options.keyUse.isDown()));
    }

    public boolean suppressesSneak() {
        return !naturalPlacement.get() && scaffolding();
    }

    public boolean towering() {
        if (naturalPlacement.get()) return false;
        FindItemResult result = InvUtils.findInHotbar(itemStack -> validItem(itemStack, bp));
        return scaffolding() && fastTower.get() && mc.options.keyJump.isDown() && !mc.options.keyShift.isDown() &&
            (whileMoving.get() || !PlayerUtils.isMoving()) && result.found() && (autoSwitch.get() || result.getHand() != null);
    }

    private boolean validItem(ItemStack itemStack, BlockPos pos) {
        if (!(itemStack.getItem() instanceof BlockItem)) return false;

        Block block = ((BlockItem) itemStack.getItem()).getBlock();

        if (!blocksFilter.get().allows(blocks.get().contains(block))) return false;

        if (!Block.isShapeFullBlock(block.defaultBlockState().getCollisionShape(mc.level, pos))) return false;
        return !(block instanceof FallingBlock) || !FallingBlock.isFree(mc.level.getBlockState(pos.below()));
    }

    private boolean place(BlockPos bp) {
        FindItemResult item = InvUtils.findInHotbar(itemStack -> validItem(itemStack, bp));
        boolean available = item.found() && (item.getHand() != null || autoSwitch.get());
        if (supplyAlert.update(supplyWarning.get(), replaceableTarget(bp), available)) {
            warning("No suitable block for Scaffold here. Check your hand, hotbar, and block filter.");
        }
        if (!item.found()) return false;

        if (item.getHand() == null && !autoSwitch.get()) return false;

        if (BlockUtils.place(bp, item, rotate.get(), 50, renderSwing.get(), true)) {
            // Render block if was placed
            if (render.get())
                RenderUtils.renderTickingBlock(bp.immutable(), sideColor.get(), lineColor.get(), shapeMode.get(), 0, 8, true, false);
            return true;
        }
        return false;
    }

}
