/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.combat;

import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.containers.WVerticalList;
import meteordevelopment.meteorclient.pathing.PathManagers;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.misc.Troubleshooting;
import meteordevelopment.meteorclient.utils.entity.*;
import meteordevelopment.meteorclient.utils.entity.fakeplayer.FakePlayerEntity;
import meteordevelopment.meteorclient.utils.player.*;
import meteordevelopment.meteorclient.utils.world.TickRate;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.monster.Zoglin;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public class KillAura extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgTargeting = settings.createGroup("Targeting");
    private final SettingGroup sgTiming = settings.createGroup("Timing");
    private final SettingGroup sgDiagnostics = settings.createGroup("Combat Status");

    private final Setting<Boolean> requireClearCrosshair = sgTargeting.add(new BoolSetting.Builder()
        .name("require-clear-crosshair")
        .description("Cancel an attack unless your current view directly points at the selected target within normal reach.")
        .defaultValue(false)
        .build());

    // General

    private final Setting<AttackItems> attackWhenHolding = sgGeneral.add(new EnumSetting.Builder<AttackItems>()
        .name("attack-when-holding")
        .description("Only attacks an entity when a specified item is in your hand.")
        .defaultValue(AttackItems.Weapons)
        .build()
    );

    private final Setting<List<Item>> weapons = sgGeneral.add(new ItemListSetting.Builder()
        .name("selected-weapon-types")
        .description("Which types of weapons to attack with (if you select the diamond sword, any type of sword may be used to attack).")
        .defaultValue(Items.DIAMOND_SWORD, Items.DIAMOND_AXE, Items.TRIDENT)
        .filter(FILTER::contains)
        .visible(() -> attackWhenHolding.get() == AttackItems.Weapons)
        .build()
    );

    private final Setting<RotationMode> rotation = sgGeneral.add(new EnumSetting.Builder<RotationMode>()
        .name("rotate")
        .description("Determines when you should rotate towards the target. Smooth follows one target and waits for alignment.")
        .defaultValue(RotationMode.Always)
        .build()
    );

    private final Setting<Integer> smoothTurnSpeed = sgGeneral.add(new IntSetting.Builder()
        .name("smooth-turn-speed")
        .description("Maximum yaw and pitch change per tick in Smooth rotation mode.")
        .defaultValue(35)
        .range(1, 180)
        .sliderRange(1, 90)
        .visible(() -> rotation.get() == RotationMode.Smooth)
        .build()
    );

    private final Setting<Integer> smoothEase = sgGeneral.add(new IntSetting.Builder()
        .name("smooth-ease-percent")
        .description("Lower values slow the turn as it approaches a target; 100 keeps the original Smooth behavior.")
        .defaultValue(100)
        .range(10, 100)
        .sliderRange(10, 100)
        .visible(() -> rotation.get() == RotationMode.Smooth)
        .build()
    );

    private final Setting<Boolean> smoothHitboxAim = sgGeneral.add(new BoolSetting.Builder()
        .name("smooth-hitbox-aim")
        .description("Attack when the smooth turn reaches the observed hitbox instead of waiting for its center.")
        .defaultValue(false)
        .visible(() -> rotation.get() == RotationMode.Smooth)
        .build()
    );

    private final Setting<Boolean> autoSwitch = sgGeneral.add(new BoolSetting.Builder()
        .name("auto-switch")
        .description("Switches to an acceptable weapon when attacking the target.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> swapBack = sgGeneral.add(new BoolSetting.Builder()
        .name("swap-back")
        .description("Switches to your previous slot when done attacking the target.")
        .defaultValue(false)
        .visible(autoSwitch::get)
        .build()
    );

    private final Setting<ShieldMode> shieldMode = sgGeneral.add(new EnumSetting.Builder<ShieldMode>()
        .name("shield-mode")
        .description("""
                What to do when your target is blocking with a shield:
                - Ignore:   Don't attack them if they are blocking
                - Break:    Swap to an axe to disable the shield (Only if Auto Switch is enabled)
                - None:     Attack them as normal
            """)
        .defaultValue(ShieldMode.None)
        .build()
    );

    private final Setting<Boolean> onlyOnClick = sgGeneral.add(new BoolSetting.Builder()
        .name("only-on-click")
        .description("Only attacks when holding left click.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> onlyOnLook = sgGeneral.add(new BoolSetting.Builder()
        .name("only-on-look")
        .description("Only attacks when looking at an entity.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> pauseOnCombat = sgGeneral.add(new BoolSetting.Builder()
        .name("pause-baritone")
        .description("Freezes Baritone temporarily until you are finished attacking the entity.")
        .defaultValue(true)
        .build()
    );

    // Targeting

    private final Setting<Set<EntityType<?>>> entities = sgTargeting.add(new EntityTypeListSetting.Builder()
        .name("entities")
        .description("Entities to attack.")
        .onlyAttackable()
        .defaultValue(EntityTypes.PLAYER)
        .build()
    );

    private final Setting<SortPriority> priority = sgTargeting.add(new EnumSetting.Builder<SortPriority>()
        .name("priority")
        .description("How to filter targets within range.")
        .defaultValue(SortPriority.ClosestAngle)
        .build()
    );

    private final Setting<Integer> maxTargets = sgTargeting.add(new IntSetting.Builder()
        .name("max-targets")
        .description("How many entities to target at once.")
        .defaultValue(1)
        .min(1)
        .sliderRange(1, 5)
        .visible(() -> !onlyOnLook.get())
        .build()
    );

    private final Setting<Boolean> retainTarget = sgTargeting.add(new BoolSetting.Builder()
        .name("retain-primary-target")
        .description("Keep the primary target while it remains eligible instead of switching on every ranking change.")
        .defaultValue(false)
        .visible(() -> !onlyOnLook.get())
        .build()
    );

    private final Setting<Integer> retainTicks = sgTargeting.add(new IntSetting.Builder()
        .name("target-retention-ticks")
        .description("Reconsider target priority after this many ticks; zero keeps an eligible target until it is lost.")
        .defaultValue(20)
        .range(0, 200)
        .sliderRange(0, 100)
        .visible(() -> retainTarget.get() && !onlyOnLook.get())
        .build()
    );

    private final Setting<Double> range = sgTargeting.add(new DoubleSetting.Builder()
        .name("range")
        .description("The maximum range the entity can be to attack it.")
        .defaultValue(4.5)
        .min(0)
        .sliderMax(6)
        .build()
    );

    private final Setting<Double> wallsRange = sgTargeting.add(new DoubleSetting.Builder()
        .name("walls-range")
        .description("The maximum range the entity can be attacked through walls.")
        .defaultValue(3.5)
        .min(0)
        .sliderMax(6)
        .build()
    );

    private final Setting<EntityAgeTest> passiveMobAgeFilter = sgTargeting.add(new EnumSetting.Builder<EntityAgeTest>()
        .name("passive-mob-age-filter")
        .description("Determines the age of passive mobs to target (animals, villagers).")
        .defaultValue(EntityAgeTest.Adult)
        .build()
    );

    private final Setting<EntityAgeTest> hostileMobAgeFilter = sgTargeting.add(new EnumSetting.Builder<EntityAgeTest>()
        .name("hostile-mob-age-filter")
        .description("Determines the age of hostile mobs to target (zombies, piglins, hoglins, zoglins).")
        .defaultValue(EntityAgeTest.Both)
        .build()
    );

    private final Setting<Boolean> ignoreNamed = sgTargeting.add(new BoolSetting.Builder()
        .name("ignore-named")
        .description("Whether or not to attack mobs with a name.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> ignorePassive = sgTargeting.add(new BoolSetting.Builder()
        .name("ignore-passive")
        .description("Will only attack sometimes passive mobs if they are targeting you.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> ignoreTamed = sgTargeting.add(new BoolSetting.Builder()
        .name("ignore-tamed")
        .description("Will avoid attacking mobs you tamed.")
        .defaultValue(false)
        .build()
    );

    // Timing

    private final Setting<Boolean> pauseOnLag = sgTiming.add(new BoolSetting.Builder()
        .name("pause-on-lag")
        .description("Pauses if the server is lagging.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Double> lagTimeout = sgTiming.add(new DoubleSetting.Builder()
        .name("lag-timeout")
        .description("Seconds without a server time update before pausing attacks.")
        .defaultValue(2.5)
        .range(1.1, 30)
        .sliderRange(1.1, 10)
        .visible(pauseOnLag::get)
        .build()
    );

    private final Setting<Boolean> pauseOnUse = sgTiming.add(new BoolSetting.Builder()
        .name("pause-on-use")
        .description("Does not attack while using an item.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> pauseOnCA = sgTiming.add(new BoolSetting.Builder()
        .name("pause-on-CA")
        .description("Does not attack while CA is placing.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> tpsSync = sgTiming.add(new BoolSetting.Builder()
        .name("TPS-sync")
        .description("Tries to sync attack delay with the server's TPS.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> customDelay = sgTiming.add(new BoolSetting.Builder()
        .name("custom-delay")
        .description("Use a custom delay instead of the vanilla cooldown.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> hitDelay = sgTiming.add(new IntSetting.Builder()
        .name("hit-delay")
        .description("How fast you hit the entity in ticks.")
        .defaultValue(11)
        .min(0)
        .sliderMax(60)
        .visible(customDelay::get)
        .build()
    );

    private final Setting<Integer> switchDelay = sgTiming.add(new IntSetting.Builder()
        .name("switch-delay")
        .description("How many ticks to wait before hitting an entity after switching hotbar slots.")
        .defaultValue(0)
        .min(0)
        .sliderMax(10)
        .build()
    );

    private final Setting<Boolean> naturalPacing = sgTiming.add(new BoolSetting.Builder()
        .name("natural-pacing")
        .description("Focus on one target and add a small variable delay after the normal attack cooldown.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> pacingExtraTicks = sgTiming.add(new IntSetting.Builder()
        .name("pacing-max-extra-ticks")
        .description("Maximum randomly chosen extra ticks after the normal cooldown; zero only limits attacks to one per tick.")
        .defaultValue(2)
        .range(0, 10)
        .sliderRange(0, 5)
        .visible(naturalPacing::get)
        .build()
    );

    private final Setting<Boolean> recordCombatHistory = sgDiagnostics.add(new BoolSetting.Builder()
        .name("record-combat-history")
        .description("Keep a short local history of combat decisions for the current activation.")
        .defaultValue(false)
        .build()
    );

    private final static Set<Item> FILTER = Set.of(Items.DIAMOND_SWORD, Items.DIAMOND_AXE, Items.DIAMOND_PICKAXE, Items.DIAMOND_SHOVEL, Items.DIAMOND_HOE, Items.MACE, Items.DIAMOND_SPEAR, Items.TRIDENT);
    private final List<Entity> targets = new ArrayList<>();
    private final KillAuraTargetRetention<Entity> targetRetention = new KillAuraTargetRetention<>();
    private final KillAuraDiagnostics diagnostics = new KillAuraDiagnostics();
    private final KillAuraTargetSearch<Entity> targetSearch = new KillAuraTargetSearch<>();
    private final KillAuraPacing pacing = new KillAuraPacing();
    private int switchTimer, hitTimer;
    private long attackGeneration;
    private Vec3 crosshairAim;
    private boolean wasPathing = false;
    public boolean attacking, swapped;
    public static int previousSlot;

    public KillAura() {
        super(Categories.Combat, "kill-aura", "Attacks specified entities around you.");
    }

    @Override
    public void onActivate() {
        attackGeneration++;
        previousSlot = -1;
        swapped = false;
        hitTimer = 0;
        switchTimer = 0;
        targetRetention.clear();
        targetSearch.reset();
        pacing.reset();
        diagnostics.begin(mc.level);
    }

    @Override
    public void onDeactivate() {
        attackGeneration++;
        targets.clear();
        targetSearch.reset();
        pacing.reset();
        diagnostics.clearSearch();
        stopAttacking();
        reportPhase(KillAuraDiagnostics.Phase.Off, null);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        long generation = ++attackGeneration;
        // A queued rotation can temporarily change the player's angles before the callback runs.
        crosshairAim = requireClearCrosshair.get() && mc.player != null ? mc.player.getLookAngle() : null;
        diagnostics.tick();
        targetSearch.reset();
        diagnostics.clearSearch();
        if (!naturalPacing.get()) pacing.reset();
        if (mc.player == null || mc.level == null || mc.gameMode == null
            || !mc.player.isAlive() || PlayerUtils.getGameMode() == GameType.SPECTATOR) {
            reportPhase(KillAuraDiagnostics.Phase.PlayerUnavailable, null);
            stopAttacking();
            return;
        }
        if (pauseOnUse.get() && (mc.gameMode.isDestroying() || mc.player.isUsingItem())) {
            reportPhase(KillAuraDiagnostics.Phase.UsingItem, null);
            stopAttacking();
            return;
        }
        if (onlyOnClick.get() && !mc.options.keyAttack.isDown()) {
            reportPhase(KillAuraDiagnostics.Phase.AwaitingClick, null);
            stopAttacking();
            return;
        }
        if (waitingForServer()) {
            reportPhase(KillAuraDiagnostics.Phase.ServerLag, null);
            stopAttacking();
            return;
        }
        if (pauseOnCA.get() && Modules.get().get(CrystalAura.class).isActive() && Modules.get().get(CrystalAura.class).kaTimer > 0) {
            reportPhase(KillAuraDiagnostics.Phase.CrystalAura, null);
            stopAttacking();
            return;
        }
        if (onlyOnLook.get()) {
            targetRetention.clear();
            Entity targeted = mc.crosshairPickEntity;

            if (targeted == null || !scanTarget(targeted)) {
                reportNoTarget(true);
                stopAttacking();
                return;
            }

            targets.clear();
            targets.add(mc.crosshairPickEntity);
        } else {
            targets.clear();
            int limit = rotation.get() == RotationMode.Smooth || naturalPacing.get() ? 1 : maxTargets.get();
            TargetUtils.getList(targets, this::scanTarget, priority.get(), limit);
            if (retainTarget.get()) {
                Entity previous = targetRetention.target();
                boolean eligible = previous != null && previous.level() == mc.level && !previous.isRemoved()
                    && mc.level.getEntity(previous.getId()) == previous && entityCheck(previous);
                targetRetention.apply(targets, eligible, retainTicks.get(), limit);
            } else targetRetention.clear();
        }

        if (targets.isEmpty()) {
            reportNoTarget(false);
            stopAttacking();
            return;
        }

        Entity primary = targets.getFirst();

        if (autoSwitch.get()) {
            FindItemResult weaponResult = new FindItemResult(mc.player.getInventory().getSelectedSlot(), -1);
            if (attackWhenHolding.get() == AttackItems.Weapons)
                weaponResult = InvUtils.find(this::acceptableWeapon, 0, 8);

            if (shouldShieldBreak()) {
                FindItemResult axeResult = InvUtils.find(itemStack -> itemStack.is(ItemTags.AXES), 0, 8);
                if (axeResult.found()) weaponResult = axeResult;
            }

            if (weaponResult.found()) {
                if (!swapped) {
                    previousSlot = mc.player.getInventory().getSelectedSlot();
                    swapped = true;
                }

                InvUtils.swap(weaponResult.slot(), false);
            }
        }

        if (!acceptableWeapon(mc.player.getMainHandItem())) {
            reportPhase(KillAuraDiagnostics.Phase.NoWeapon, primary);
            stopAttacking();
            return;
        }

        attacking = true;
        if (pauseOnCombat.get() && PathManagers.get().isPathing() && !wasPathing) {
            PathManagers.get().pause();
            wasPathing = true;
        }

        boolean switching = switchTimer > 0;
        boolean ready = delayCheck();
        boolean pacingWait = ready && naturalPacing.get() && pacing.waitTick();
        if (pacingWait) ready = false;
        if (!ready) reportPhase(pacingWait ? KillAuraDiagnostics.Phase.Pacing
            : switching ? KillAuraDiagnostics.Phase.Switching : KillAuraDiagnostics.Phase.Cooldown, primary);
        if (rotation.get() == RotationMode.Smooth) {
            rotateSmoothly(primary, generation, ready);
            return;
        }
        if (!ready) {
            if (rotation.get() == RotationMode.Always) {
                Vec3 aim = attackAimPoint(primary);
                Rotations.rotate(Rotations.getYaw(aim), Rotations.getPitch(aim));
            }
            return;
        }

        for (Entity target : List.copyOf(targets)) {
            reportPhase(KillAuraDiagnostics.Phase.Queued, target);
            if (rotation.get() == RotationMode.None) {
                attackIfValid(target, generation);
            } else {
                Vec3 aim = attackAimPoint(target);
                float yaw = (float) Rotations.getYaw(aim);
                float pitch = (float) Rotations.getPitch(aim);
                Rotations.rotate(yaw, pitch, () -> attackIfAimed(target, generation, yaw, pitch));
            }
        }
    }

    @EventHandler
    private void onSendPacket(PacketEvent.Send event) {
        if (event.packet instanceof ServerboundSetCarriedItemPacket) {
            switchTimer = switchDelay.get();
        }
    }

    private void stopAttacking() {
        // A paused aura must not expose its last target to other modules.
        targets.clear();
        targetRetention.clear();
        attacking = false;
        if (wasPathing) {
            PathManagers.get().resume();
            wasPathing = false;
        }
        if (swapBack.get() && swapped) {
            if (mc.player != null && mc.gameMode != null) InvUtils.swap(previousSlot, false);
            swapped = false;
            previousSlot = -1;
        }
    }

    private boolean shouldShieldBreak() {
        for (Entity target : targets) {
            if (target instanceof Player player) {
                if (player.isBlocking() && shieldMode.get() == ShieldMode.Break) {
                    return true;
                }
            }
        }

        return false;
    }

    private boolean scanTarget(Entity entity) {
        if (entity == mc.player || entity == mc.getCameraEntity()) return false;
        KillAuraTargetSearch.Reason reason = targetRejection(entity);
        if (reason == null) return true;
        if (reason == KillAuraTargetSearch.Reason.Unavailable
            && !(onlyOnLook.get() && entity == mc.crosshairPickEntity)) return false;
        if (entity == mc.crosshairPickEntity || entity instanceof LivingEntity || entities.get().contains(entity.getType())) {
            targetSearch.consider(entity, reason, entity.distanceToSqr(mc.player), entity == mc.crosshairPickEntity);
        }
        return false;
    }

    private void reportNoTarget(boolean onlyLook) {
        Entity candidate = targetSearch.candidate();
        diagnostics.searchResult(targetSearch.reason(), candidate == null ? "" : EntityUtils.getName(candidate), onlyLook);
        reportPhase(KillAuraDiagnostics.Phase.NoTarget, null);
        diagnostics.recordSearch(candidate == null ? null : candidate.getUUID(), captureCombatHistory());
    }

    private boolean entityCheck(Entity entity) {
        return entity != mc.player && entity != mc.getCameraEntity() && targetRejection(entity) == null;
    }

    private KillAuraTargetSearch.Reason targetRejection(Entity entity) {
        if ((entity instanceof LivingEntity livingEntity && livingEntity.isDeadOrDying()) || !entity.isAlive())
            return KillAuraTargetSearch.Reason.Unavailable;

        AABB hitbox = entity.getBoundingBox();
        if (!PlayerUtils.isWithin(
            Math.clamp(mc.player.getX(), hitbox.minX, hitbox.maxX),
            Math.clamp(mc.player.getY(), hitbox.minY, hitbox.maxY),
            Math.clamp(mc.player.getZ(), hitbox.minZ, hitbox.maxZ),
            range.get()
        )) return KillAuraTargetSearch.Reason.OutOfRange;

        if (!entities.get().contains(entity.getType())) return KillAuraTargetSearch.Reason.TypeNotSelected;
        if (ignoreNamed.get() && entity.hasCustomName()) return KillAuraTargetSearch.Reason.Named;
        if (!PlayerUtils.isWithin(entity, wallsRange.get()) && !PlayerUtils.canSeeEntity(entity) && !canSeeBody(entity)
            && KillAuraAim.visibleSide(entity.getBoundingBox(), this::canSeePoint) == null)
            return KillAuraTargetSearch.Reason.Obstructed;
        if (ignoreTamed.get()) {
            if (entity instanceof OwnableEntity tameable
                && tameable.getOwner() != null
                && tameable.getOwner().equals(mc.player)
            ) return KillAuraTargetSearch.Reason.Owned;
        }
        if (ignorePassive.get()) {
            if (entity instanceof Enderman enderman && !enderman.isCreepy()) return KillAuraTargetSearch.Reason.Passive;
            if ((entity instanceof Piglin || entity instanceof ZombifiedPiglin || entity instanceof Wolf) && !((Mob) entity).isAggressive())
                return KillAuraTargetSearch.Reason.Passive;
        }
        if (entity instanceof Player player) {
            if (player.isCreative()) return KillAuraTargetSearch.Reason.Creative;
            if (!Friends.get().shouldAttack(player)) return KillAuraTargetSearch.Reason.Friend;
            if (shieldMode.get() == ShieldMode.Ignore && player.isBlocking()) return KillAuraTargetSearch.Reason.Blocking;
            if (player instanceof FakePlayerEntity fakePlayer && fakePlayer.noHit) return KillAuraTargetSearch.Reason.NoHit;
        }
        if (entity instanceof LivingEntity livingEntity) {
            // Hostile mobs with baby variants (zombies, piglins, hoglins, zoglins)
            if (entity instanceof Zombie || entity instanceof Piglin
                || entity instanceof Hoglin || entity instanceof Zoglin) {
                return hostileMobAgeFilter.get().test(livingEntity) ? null : KillAuraTargetSearch.Reason.Age;
            }
            // Passive mobs with baby variants (animals, villagers)
            if (entity instanceof AgeableMob && (!(entity instanceof Frog || entity instanceof Parrot))) {
                return passiveMobAgeFilter.get().test(livingEntity) ? null : KillAuraTargetSearch.Reason.Age;
            }
        }
        return null;
    }

    private boolean canSeeBody(Entity entity) {
        return canSeePoint(bodyPoint(entity));
    }

    private Vec3 bodyPoint(Entity entity) {
        return new Vec3(entity.getX(), entity.getY() + entity.getBbHeight() / 2, entity.getZ());
    }

    private boolean canSeePoint(Vec3 point) {
        return mc.level.clip(new ClipContext(mc.player.getEyePosition(), point, ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.MISS;
    }

    private Vec3 attackAimPoint(Entity entity) {
        Vec3 body = bodyPoint(entity);
        // Prefer a visible point, falling back to the body if only through-wall targeting applies.
        if (canSeePoint(body)) return body;
        AABB box = entity.getBoundingBox();
        double inset = Math.min(0.01, (box.maxY - box.minY) / 4);
        Vec3 head = new Vec3(entity.getX(), Math.clamp(entity.getEyeY(), box.minY + inset, box.maxY - inset), entity.getZ());
        if (canSeePoint(head)) return head;
        Vec3 feet = new Vec3(entity.getX(), box.minY + inset, entity.getZ());
        if (canSeePoint(feet)) return feet;
        Vec3 side = KillAuraAim.visibleSide(box, this::canSeePoint);
        return side != null ? side : body;
    }

    private boolean delayCheck() {
        if (switchTimer > 0) {
            switchTimer--;
            return false;
        }

        float rate = tpsSync.get() ? TickRate.INSTANCE.getTickRate() : 20;

        if (customDelay.get()) {
            float delay = hitDelay.get() * KillAuraTiming.tickScale(tpsSync.get(), rate);
            if (hitTimer < delay) {
                hitTimer++;
                return false;
            } else return true;
        } else return mc.player.getAttackStrengthScale(KillAuraTiming.chargeOffset(
            tpsSync.get(), rate, mc.player.getCurrentItemAttackStrengthDelay())) >= 1;
    }

    private boolean waitingForServer() {
        return KillAuraTiming.waitingForTimeUpdate(pauseOnLag.get(), TickRate.INSTANCE.getTimeSinceLastTick(), lagTimeout.get());
    }

    private void rotateSmoothly(Entity target, long generation, boolean ready) {
        float startYaw = Rotations.rotating ? Rotations.serverYaw : mc.player.getYRot();
        float startPitch = Rotations.rotating ? Rotations.serverPitch : mc.player.getXRot();
        Vec3 aim = attackAimPoint(target);
        var step = KillAuraAim.step(startYaw, startPitch, (float) Rotations.getYaw(aim),
            (float) Rotations.getPitch(aim), smoothTurnSpeed.get(), smoothEase.get() / 100f);
        if (step == null) {
            reportPhase(KillAuraDiagnostics.Phase.AimUnavailable, target);
            return;
        }
        if (!ready || !KillAuraAim.canAttack(step, smoothHitboxAim.get(), mc.player.getEyePosition(), target.getBoundingBox())) {
            if (ready) reportPhase(KillAuraDiagnostics.Phase.Turning, target);
            Rotations.rotate(step.yaw(), step.pitch());
            return;
        }
        reportPhase(KillAuraDiagnostics.Phase.Queued, target);
        // The target can move after rotation is queued. Its current hitbox, not its
        // center angle, determines whether that rotation is still a valid aim.
        Rotations.rotate(step.yaw(), step.pitch(), () -> attackIfAimed(target, generation, step.yaw(), step.pitch()));
    }

    private void attackIfAimed(Entity target, long generation, float yaw, float pitch) {
        if (generation != attackGeneration || mc.player == null || mc.level == null
            || target.level() != mc.level || target.isRemoved()) return;
        if (!KillAuraAim.hitsBox(yaw, pitch, mc.player.getEyePosition(), target.getBoundingBox())) {
            reportCanceled(KillAuraDiagnostics.Phase.AimChanged, target, generation);
            return;
        }
        attackIfValid(target, generation);
    }

    private void attackIfValid(Entity target, long generation) {
        if (generation != attackGeneration || !isActive() || !attacking || mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (!mc.player.isAlive() || PlayerUtils.getGameMode() == GameType.SPECTATOR) {
            reportCanceled(KillAuraDiagnostics.Phase.PlayerUnavailable, target, generation);
            return;
        }
        if (target.level() != mc.level || target.isRemoved() || mc.level.getEntity(target.getId()) != target || !targets.contains(target) || !entityCheck(target)) {
            reportCanceled(KillAuraDiagnostics.Phase.TargetChanged, target, generation);
            return;
        }
        if (onlyOnLook.get() && mc.crosshairPickEntity != target || onlyOnClick.get() && !mc.options.keyAttack.isDown()
            || pauseOnUse.get() && (mc.gameMode.isDestroying() || mc.player.isUsingItem())
            || waitingForServer()
            || pauseOnCA.get() && Modules.get().get(CrystalAura.class).isActive() && Modules.get().get(CrystalAura.class).kaTimer > 0) {
            reportCanceled(KillAuraDiagnostics.Phase.AttackBlocked, target, generation);
            return;
        }
        if (switchTimer > 0 || !acceptableWeapon(mc.player.getMainHandItem())
            || mc.player.cannotAttackWithItem(mc.player.getMainHandItem(), 0)) {
            reportCanceled(KillAuraDiagnostics.Phase.AttackBlocked, target, generation);
            return;
        }
        if (requireClearCrosshair.get() && !hasClearCrosshair(target)) {
            reportCanceled(KillAuraDiagnostics.Phase.CrosshairBlocked, target, generation);
            return;
        }
        if (naturalPacing.get() && !pacing.canSend(generation)) {
            reportCanceled(KillAuraDiagnostics.Phase.Pacing, target, generation);
            return;
        }

        mc.gameMode.attack(mc.player, target);
        SwingMode.Both.attackSwing(InteractionHand.MAIN_HAND);

        hitTimer = 0;
        if (naturalPacing.get()) pacing.sent(ThreadLocalRandom.current().nextInt(pacingExtraTicks.get() + 1), generation);
        diagnostics.sent(target.getUUID(), EntityUtils.getName(target), captureCombatHistory());
    }

    private boolean hasClearCrosshair(Entity target) {
        var player = mc.player;
        if (crosshairAim == null || mc.getCameraEntity() != player) return false;
        double reach = player.entityInteractionRange();
        if (!Double.isFinite(reach) || reach <= 0) return false;

        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(crosshairAim.scale(reach));
        var block = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        boolean blocked = block.getType() != HitResult.Type.MISS;
        if (blocked) end = block.getLocation();
        double distanceSquared = eye.distanceToSqr(end);
        var hit = ProjectileUtil.getEntityHitResult(player, eye, end,
            new AABB(eye, end).inflate(1), entity -> !entity.isSpectator() && entity.isPickable(), distanceSquared);
        return hit != null && hit.getEntity() == target
            && (!blocked || eye.distanceToSqr(hit.getLocation()) < distanceSquared);
    }

    private boolean acceptableWeapon(ItemStack stack) {
        if (shouldShieldBreak() && stack.is(ItemTags.AXES)) return true;
        if (attackWhenHolding.get() == AttackItems.All) return true;

        if (weapons.get().contains(Items.DIAMOND_SWORD) && stack.is(ItemTags.SWORDS)) return true;
        if (weapons.get().contains(Items.DIAMOND_AXE) && stack.is(ItemTags.AXES)) return true;
        if (weapons.get().contains(Items.DIAMOND_PICKAXE) && stack.is(ItemTags.PICKAXES)) return true;
        if (weapons.get().contains(Items.DIAMOND_SHOVEL) && stack.is(ItemTags.SHOVELS)) return true;
        if (weapons.get().contains(Items.DIAMOND_HOE) && stack.is(ItemTags.HOES)) return true;
        if (weapons.get().contains(Items.MACE) && stack.getItem() instanceof MaceItem) return true;
        if (weapons.get().contains(Items.DIAMOND_SPEAR) && stack.is(ItemTags.SPEARS)) return true;
        return weapons.get().contains(Items.TRIDENT) && stack.getItem() instanceof TridentItem;
    }

    private void reportPhase(KillAuraDiagnostics.Phase phase, Entity target) {
        var id = target == null ? null : target.getUUID();
        if (!diagnostics.changes(phase, id)) return;
        diagnostics.transition(phase, id, target == null ? "" : EntityUtils.getName(target), captureCombatHistory());
    }

    private void reportCanceled(KillAuraDiagnostics.Phase reason, Entity target, long generation) {
        if (generation != attackGeneration || !isActive()) return;
        var id = target == null ? null : target.getUUID();
        diagnostics.canceled(reason, id, target == null ? "" : EntityUtils.getName(target), captureCombatHistory());
    }

    private boolean captureCombatHistory() {
        if (recordCombatHistory.get()) return true;
        Modules modules = Modules.get();
        Troubleshooting troubleshooting = modules == null ? null : modules.get(Troubleshooting.class);
        return troubleshooting != null && troubleshooting.isActive();
    }

    @Override
    public long getWidgetRevision() {
        return super.getWidgetRevision() | (recordCombatHistory.get() ? 2L : 0L) | (captureCombatHistory() ? 4L : 0L);
    }

    @Override
    public WWidget getWidget(GuiTheme theme) {
        WVerticalList list = theme.verticalList();
        list.add(theme.label("Combat status: local decisions and outgoing requests."));
        list.add(theme.label("An attack request does not confirm a server hit."));
        list.add(theme.label("Preset: Smooth 18°/tick, 60% ease, hitbox aim."));
        list.add(theme.label("Retains target when Only On Look is off."));
        list.add(theme.label("Normal cooldown plus 0–2 extra ticks."));
        list.add(theme.button("Apply Smooth Preset")).widget().action = this::applySmoothPreset;
        WTable table = list.add(theme.table()).expandX().widget();
        Object generation = diagnostics.generation();
        Object level = mc.level;
        int[] page = {0};
        Runnable refresh = () -> fillCombatStatus(theme, table, page, generation, level);
        var navigation = list.add(theme.horizontalList()).widget();
        navigation.add(theme.button("Previous events")).widget().action = () -> {
            page[0] = Math.max(0, page[0] - 1);
            refresh.run();
        };
        navigation.add(theme.button("Next events")).widget().action = () -> {
            page[0]++;
            refresh.run();
        };
        navigation.add(theme.button("Refresh status")).widget().action = refresh;
        var actions = list.add(theme.horizontalList()).widget();
        actions.add(theme.button("Clear events")).widget().action = () -> {
            if (currentDiagnostics(generation, level)) diagnostics.clearHistory();
            page[0] = 0;
            refresh.run();
        };
        actions.add(theme.button("Copy status")).widget().action = () -> copyCombatStatus(generation, level);
        WTable nearby = list.add(theme.table()).expandX().widget();
        nearby.add(theme.label("Select Inspect nearby to check loaded entities."));
        nearby.row();
        actions.add(theme.button("Inspect nearby")).widget().action = () -> fillNearbyEntities(theme, nearby, generation, level);
        refresh.run();
        return list;
    }

    private void applySmoothPreset() {
        // Invalidate queued attacks before changing aim and timing settings.
        attackGeneration++;
        stopAttacking();
        pacing.reset();
        rotation.set(RotationMode.Smooth);
        smoothTurnSpeed.set(18);
        smoothEase.set(60);
        smoothHitboxAim.set(true);
        retainTarget.set(true);
        naturalPacing.set(true);
        pacingExtraTicks.set(2);
        customDelay.set(false);
    }

    private void fillNearbyEntities(GuiTheme theme, WTable table, Object generation, Object level) {
        table.clear();
        if (!currentDiagnostics(generation, level) || !isActive() || mc.player == null || mc.level == null) {
            table.add(theme.label("Enable Kill Aura in this world to inspect entities."));
            return;
        }
        var buffer = new KillAuraObservationBuffer<Entity>(24, KillAuraTargetSearch.DIAGNOSTIC_RANGE);
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity == null || entity == mc.player || entity == mc.getCameraEntity() || entity.isRemoved()) continue;
            boolean aimed = entity == mc.crosshairPickEntity;
            if (!aimed && !(entity instanceof LivingEntity) && !entities.get().contains(entity.getType())) continue;
            buffer.consider(entity, entity.distanceToSqr(mc.player), aimed);
        }
        var observations = buffer.snapshot();
        table.add(theme.label("Nearby loaded entities · refresh to update"));
        table.row();
        if (observations.isEmpty()) {
            table.add(theme.label("No nearby player or mob observed."));
            table.row();
            return;
        }
        for (var observation : observations) {
            Entity entity = observation.entity();
            String name = KillAuraDiagnostics.cleanName(EntityUtils.getName(entity));
            if (name.isEmpty()) name = "Entity";
            String distance = String.format(Locale.ROOT, "%.1f", Math.sqrt(observation.distanceSquared()));
            table.add(theme.label(name + " · " + distance + "m"));
            KillAuraTargetSearch.Reason reason = targetRejection(entity);
            String result = reason != null ? reason.label
                : onlyOnLook.get() && !observation.aimed() ? "Only On Look" : "Eligible";
            table.add(theme.label(result));
            table.row();
        }
        if (buffer.partial()) {
            table.add(theme.label("Showing 24 observations; other nearby entities are omitted."));
            table.row();
        }
    }

    private void fillCombatStatus(GuiTheme theme, WTable table, int[] page, Object generation, Object level) {
        table.clear();
        if (!currentDiagnostics(generation, level)) {
            table.add(theme.label("Enable Kill Aura in a world to view its status."));
            return;
        }
        table.add(theme.label("Status: " + diagnostics.phase().label));
        table.row();
        if (diagnostics.phase() == KillAuraDiagnostics.Phase.NoTarget) {
            table.add(theme.label(diagnostics.searchSummary()));
            table.row();
            if (!diagnostics.searchTarget().isEmpty()) {
                table.add(theme.label("Observed: " + diagnostics.searchTarget()));
                table.row();
            }
            table.add(theme.label(diagnostics.searchDetail()));
            table.row();
        }
        if (!diagnostics.target().isEmpty()) {
            table.add(theme.label("Last target: " + diagnostics.target()));
            table.row();
        }
        table.add(theme.label("Requests sent: " + diagnostics.sent() + " · canceled: " + diagnostics.canceled()));
        table.row();
        if (!captureCombatHistory()) {
            table.add(theme.label("Enable Record Combat History to keep decision changes."));
            return;
        }
        var events = diagnostics.events();
        int pages = Math.max(1, (events.size() + 4) / 5);
        page[0] = Math.clamp(page[0], 0, pages - 1);
        table.add(theme.label("Recent decisions · page " + (page[0] + 1) + "/" + pages));
        table.row();
        if (events.isEmpty()) {
            table.add(theme.label("No recorded decisions yet."));
            return;
        }
        int end = Math.min(events.size(), (page[0] + 1) * 5);
        for (int i = page[0] * 5; i < end; i++) {
            table.add(theme.label(KillAuraDiagnostics.eventText(events.get(i))));
            table.row();
        }
    }

    private boolean currentDiagnostics(Object generation, Object level) {
        return level == mc.level && diagnostics.current(generation, level);
    }

    private void copyCombatStatus(Object generation, Object level) {
        if (!currentDiagnostics(generation, level)) {
            warning("Combat status expired. Reopen the module settings.");
            return;
        }
        StringBuilder text = new StringBuilder("Kill Aura local status: ").append(diagnostics.phase().label);
        if (!diagnostics.target().isEmpty()) text.append(" · ").append(diagnostics.target());
        if (diagnostics.phase() == KillAuraDiagnostics.Phase.NoTarget) {
            text.append("\n").append(diagnostics.searchSummary());
            if (!diagnostics.searchTarget().isEmpty()) text.append(" · ").append(diagnostics.searchTarget());
            text.append("\n").append(diagnostics.searchDetail());
        }
        text.append("\nRequests sent: ").append(diagnostics.sent()).append("; canceled: ").append(diagnostics.canceled());
        text.append("\nRequests do not confirm server hits.");
        if (captureCombatHistory()) {
            for (var event : diagnostics.events()) text.append('\n').append(KillAuraDiagnostics.eventText(event));
        }
        mc.keyboardHandler.setClipboard(text.toString());
        info("Copied local combat status.");
    }

    /** Returns the position of the entity in the current target list for rendering, or zero. */
    public int getEngagedTargetRank(Entity entity) {
        if (!isActive() || !attacking || mc.level == null || entity.level() != mc.level) return 0;
        for (int i = 0; i < targets.size(); i++) {
            if (targets.get(i) == entity) return entity.isAlive() ? i + 1 : 0;
        }
        return 0;
    }

    public Entity getTarget() {
        if (!targets.isEmpty()) return targets.getFirst();
        return null;
    }

    /** Current local decision for overlays; an attack request does not confirm a hit. */
    public String getCombatStatusText() {
        return diagnostics.phase() == KillAuraDiagnostics.Phase.NoTarget
            ? diagnostics.searchSummary() : diagnostics.phase().label;
    }

    /** Adds settings and recorded decisions without entity names or positions. */
    public void appendTroubleshootingReport(StringBuilder out) {
        out.append("\nKill Aura: ").append(isActive() ? "enabled" : "disabled").append('\n');
        var selected = entities.get().stream().map(type -> BuiltInRegistries.ENTITY_TYPE.getKey(type).toString()).sorted().toList();
        out.append("Selected entity types (").append(selected.size()).append("): ");
        int shown = Math.min(32, selected.size());
        out.append(String.join(", ", selected.subList(0, shown)));
        if (shown < selected.size()) out.append("; ").append(selected.size() - shown).append(" more omitted");
        out.append('\n');
        out.append("Range: ").append(range.get()).append(" | walls range: ").append(wallsRange.get())
            .append(" | only on look: ").append(onlyOnLook.get()).append(" | only on click: ").append(onlyOnClick.get())
            .append(" | require clear crosshair: ").append(requireClearCrosshair.get()).append('\n');
        out.append("Priority: ").append(priority.get()).append(" | max targets: ").append(maxTargets.get())
            .append(" | retain target: ").append(retainTarget.get()).append(" | retention ticks: ").append(retainTicks.get()).append('\n');
        out.append("Ignore named/passive/tamed: ").append(ignoreNamed.get()).append('/')
            .append(ignorePassive.get()).append('/').append(ignoreTamed.get())
            .append(" | mob ages: ").append(passiveMobAgeFilter.get()).append('/').append(hostileMobAgeFilter.get())
            .append(" | shield: ").append(shieldMode.get()).append('\n');
        out.append("Rotation: ").append(rotation.get()).append(" | turn speed: ").append(smoothTurnSpeed.get())
            .append(" | ease: ").append(smoothEase.get()).append("% | hitbox aim: ").append(smoothHitboxAim.get())
            .append(" | natural pacing: ").append(naturalPacing.get())
            .append(" | max extra ticks: ").append(pacingExtraTicks.get()).append('\n');
        out.append("Attack item: ").append(attackWhenHolding.get()).append(" | auto switch: ").append(autoSwitch.get())
            .append(" | custom delay: ").append(customDelay.get()).append(" | hit delay: ").append(hitDelay.get())
            .append(" | switch delay: ").append(switchDelay.get()).append(" | TPS sync: ").append(tpsSync.get()).append('\n');
        out.append("Pause on lag/use/Crystal Aura: ").append(pauseOnLag.get()).append('/')
            .append(pauseOnUse.get()).append('/').append(pauseOnCA.get()).append(" | lag timeout: ").append(lagTimeout.get()).append('\n');
        out.append("Combat history recording: ").append(captureCombatHistory())
            .append(" | explicit history setting: ").append(recordCombatHistory.get()).append('\n');
        if (!diagnostics.currentWorld(mc.level)) {
            out.append("Current-world combat history unavailable.\n");
            return;
        }
        out.append("Current decision: ").append(getCombatStatusText()).append(" | requests: ").append(diagnostics.sent())
            .append(" | canceled: ").append(diagnostics.canceled()).append('\n');
        out.append("Requests do not confirm server hits. Recent decisions, newest first (client ticks):\n");
        var events = diagnostics.events();
        for (int i = 0; i < Math.min(80, events.size()); i++) {
            var event = events.get(i);
            out.append("- tick ").append(event.tick()).append(": ").append(event.phase().label);
            if (!event.detail().isEmpty()) out.append(" · ").append(event.detail());
            out.append('\n');
        }
        if (events.size() > 80) out.append("- ").append(events.size() - 80).append(" older decisions omitted\n");
    }

    @Override
    public String getInfoString() {
        if (!targets.isEmpty()) return EntityUtils.getName(getTarget());
        return null;
    }

    public enum AttackItems {
        Weapons,
        All
    }

    public enum RotationMode {
        Always,
        OnHit,
        None,
        Smooth
    }

    public enum ShieldMode {
        Ignore,
        Break,
        None
    }

}
