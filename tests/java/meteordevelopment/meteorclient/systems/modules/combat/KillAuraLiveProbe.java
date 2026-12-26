/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiThemes;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WContainer;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.misc.Troubleshooting;
import meteordevelopment.meteorclient.utils.player.PlayerUtils;
import meteordevelopment.orbit.listeners.ConsumerListener;
import net.minecraft.core.BlockPos;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Opt-in combat regression using synthetic mobs on a disposable loopback server. */
public final class KillAuraLiveProbe {
    private enum Phase { Waiting, BodySetup, BodyVisible, HeadSetup, WallSetup, HeadResume, HeadAlways, HeadSmooth, FeetSetup, FeetAlways, Spawn, TypeExcluded, Initial, Retain, Replace, Rotated, Smooth, InvisibleSetup, InvisibleAttack, Damage, Paused, Complete }
    private Phase phase = Phase.Waiting;
    private int ticks;
    private int stableTicks;
    private KillAura aura;
    private Troubleshooting troubleshooting;
    private KillAuraDiagnostics diagnostics;
    private Entity first;
    private Entity second;
    private Entity damageTarget;
    private Entity bodyTarget;
    private Entity exposedTarget;
    private Entity invisibleTarget;
    private final Set<UUID> previousZombies = new HashSet<>();
    private long beforeRotation;
    private long beforePause;
    private long firstSmoothTick = -1;

    public static void install() {
        KillAuraLiveProbe probe = new KillAuraLiveProbe();
        MeteorClient.EVENT_BUS.subscribe(new ConsumerListener<>(TickEvent.Post.class, event -> probe.tick()));
    }

    private void tick() {
        if (phase == Phase.Complete) return;
        if (++ticks > 1600) throw new AssertionError("Kill Aura live fixture timed out in " + phase
            + (aura == null ? "" : "; status=" + aura.getCombatStatusText()));
        var mc = MeteorClient.mc;
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;
        var address = mc.getConnection().getConnection().getRemoteAddress();
        check(address instanceof InetSocketAddress inet && inet.getAddress() != null && inet.getAddress().isLoopbackAddress(),
            "live combat fixture requires a loopback server");
        if (phase == Phase.Waiting) {
            if (!mc.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)
                || !mc.player.onGround() || mc.gui.screen() != null) return;
            aura = Modules.get().get(KillAura.class);
            aura.disable();
            troubleshooting = Modules.get().get(Troubleshooting.class);
            troubleshooting.disable();
            troubleshooting.enable();
            MeteorClient.LOG.warn("TROUBLESHOOTING_SYNTHETIC address 192.0.2.42");
            setting("entities", "minecraft:zombie");
            setting("priority", "LowestDistance");
            setting("range", "6");
            setting("walls-range", "0");
            setting("attack-when-holding", "All");
            setting("rotate", "None");
            setting("smooth-hitbox-aim", "false");
            setting("only-on-click", "false");
            setting("only-on-look", "false");
            setting("pause-on-use", "false");
            setting("natural-pacing", "false");
            setting("custom-delay", "true");
            setting("hit-delay", "2");
            setting("TPS-sync", "false");
            setting("pause-on-lag", "false");
            setting("pause-on-CA", "false");
            setting("retain-primary-target", "true");
            setting("target-retention-ticks", "0");
            setting("record-combat-history", "false");
            try {
                var field = KillAura.class.getDeclaredField("diagnostics");
                field.setAccessible(true);
                diagnostics = (KillAuraDiagnostics) field.get(aura);
            } catch (ReflectiveOperationException error) {
                throw new AssertionError(error);
            }
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (entity.getType() == EntityTypes.ZOMBIE) previousZombies.add(entity.getUUID());
            }
            command("kill @e[type=minecraft:zombie,tag=aura_body]");
            command("setblock 0 81 1 minecraft:oak_trapdoor[half=bottom,open=false]");
            command("setblock 0 81 2 minecraft:stone_slab[type=top]");
            command("setblock 2 80 1 minecraft:chest");
            command("summon minecraft:zombie 0.5 80 3.5 {NoAI:1b,IsBaby:0b,Invulnerable:1b,Tags:[\"aura_body\"]}");
            phase = Phase.BodySetup;
            return;
        }
        if (phase == Phase.BodySetup) {
            if (!mc.level.getBlockState(new BlockPos(0, 81, 1)).is(Blocks.OAK_TRAPDOOR)
                || !mc.level.getBlockState(new BlockPos(0, 81, 2)).is(Blocks.STONE_SLAB)) return;
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (entity.getType() == EntityTypes.ZOMBIE && entity.isAlive() && !entity.isRemoved()
                    && !previousZombies.contains(entity.getUUID()) && Math.abs(entity.getZ() - 3.5) < 0.15
                    && entity.distanceToSqr(mc.player) < 36) bodyTarget = entity;
            }
            if (bodyTarget == null) return;
            check(!PlayerUtils.canSeeEntity(bodyTarget), "feet and eye sight lines must be blocked in the fixture");
            try {
                var canSeeBody = KillAura.class.getDeclaredMethod("canSeeBody", Entity.class);
                canSeeBody.setAccessible(true);
                Vec3 body = new Vec3(bodyTarget.getX(), bodyTarget.getY() + bodyTarget.getBbHeight() / 2, bodyTarget.getZ());
                var hit = mc.level.clip(new ClipContext(mc.player.getEyePosition(), body, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, mc.player));
                check((boolean) canSeeBody.invoke(aura, bodyTarget),
                    "the body sight line must remain open: eye=" + mc.player.getEyePosition() + " body=" + body + " hit=" + hit);
            } catch (ReflectiveOperationException error) {
                throw new AssertionError(error);
            }
            aura.enable();
            phase = Phase.BodyVisible;
            return;
        }
        if (phase == Phase.BodyVisible) {
            if (aura.getTarget() != bodyTarget || diagnostics.sent() == 0) return;
            aura.disable();
            command("kill @e[type=minecraft:zombie,tag=aura_body]");
            command("setblock 0 81 1 minecraft:air");
            command("setblock 0 80 2 minecraft:stone");
            command("setblock 0 81 2 minecraft:stone_slab[type=bottom]");
            command("summon minecraft:zombie 0.5 80 3.5 {NoAI:1b,IsBaby:0b,Invulnerable:1b,Tags:[\"aura_exposed\"]}");
            setting("rotate", "Always");
            phase = Phase.HeadSetup;
            return;
        }
        if (phase == Phase.HeadSetup) {
            if (!mc.level.getBlockState(new BlockPos(0, 80, 2)).is(Blocks.STONE)
                || !mc.level.getBlockState(new BlockPos(0, 81, 2)).is(Blocks.STONE_SLAB)) return;
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (entity.getType() == EntityTypes.ZOMBIE && entity != bodyTarget && entity.isAlive()
                    && !previousZombies.contains(entity.getUUID()) && Math.abs(entity.getZ() - 3.5) < 0.15) exposedTarget = entity;
            }
            if (exposedTarget == null) return;
            Vec3 aim = exposedAim(exposedTarget);
            check(aim.y > exposedTarget.getBoundingBox().getCenter().y, "head opening must select a point above the blocked body");
            setting("walls-range", "6");
            check(aimPoint(exposedTarget).equals(aim), "visible aim must also be preferred within walls range");
            command("setblock 0 81 2 minecraft:stone");
            phase = Phase.WallSetup;
            return;
        }
        if (phase == Phase.WallSetup) {
            if (!mc.level.getBlockState(new BlockPos(0, 81, 2)).is(Blocks.STONE)) return;
            check(aimPoint(exposedTarget).equals(exposedTarget.getBoundingBox().getCenter()),
                "fully obscured targets must retain body aim for through-wall targeting");
            command("setblock 0 81 2 minecraft:stone_slab[type=bottom]");
            phase = Phase.HeadResume;
            return;
        }
        if (phase == Phase.HeadResume) {
            if (!mc.level.getBlockState(new BlockPos(0, 81, 2)).is(Blocks.STONE_SLAB)) return;
            aura.enable();
            phase = Phase.HeadAlways;
            return;
        }
        if (phase == Phase.HeadAlways) {
            if (aura.getTarget() != exposedTarget || diagnostics.sent() == 0) return;
            beforeRotation = diagnostics.sent();
            setting("rotate", "Smooth");
            setting("smooth-hitbox-aim", "true");
            phase = Phase.HeadSmooth;
            return;
        }
        if (phase == Phase.HeadSmooth) {
            if (diagnostics.sent() <= beforeRotation) return;
            aura.disable();
            command("setblock 0 80 2 minecraft:air");
            command("setblock 0 81 2 minecraft:stone");
            phase = Phase.FeetSetup;
            return;
        }
        if (phase == Phase.FeetSetup) {
            if (!mc.level.getBlockState(new BlockPos(0, 80, 2)).isAir()
                || !mc.level.getBlockState(new BlockPos(0, 81, 2)).is(Blocks.STONE)) return;
            setting("walls-range", "0");
            Vec3 aim = exposedAim(exposedTarget);
            check(aim.y < exposedTarget.getBoundingBox().getCenter().y, "feet opening must select a point below the blocked body");
            setting("rotate", "Always");
            aura.enable();
            phase = Phase.FeetAlways;
            return;
        }
        if (phase == Phase.FeetAlways) {
            if (aura.getTarget() != exposedTarget || diagnostics.sent() == 0) return;
            MeteorClient.LOG.info("KILL_AURA_EXPOSED_AIM_PASS");
            aura.disable();
            command("kill @e[type=minecraft:zombie,tag=aura_exposed]");
            command("setblock 0 81 2 minecraft:air");
            command("summon minecraft:cow 0.5 80 3.5 {NoAI:1b,Invulnerable:1b,Tags:[\"aura_a\"]}");
            command("summon minecraft:cow 0.5 80 4.5 {NoAI:1b,Invulnerable:1b,Tags:[\"aura_b\"]}");
            setting("entities", "minecraft:player");
            setting("walls-range", "6");
            phase = Phase.Spawn;
            return;
        }
        if (phase == Phase.Spawn) {
            List<Entity> cows = nearbyCows();
            if (cows.size() < 2) return;
            first = cows.get(0);
            second = cows.get(1);
            aura.enable();
            phase = Phase.TypeExcluded;
            return;
        }
        if (phase == Phase.TypeExcluded) {
            if (diagnostics.phase() != KillAuraDiagnostics.Phase.NoTarget) return;
            check(aura.getTarget() == null && diagnostics.sent() == 0, "unselected cows must remain protected");
            check(aura.getCombatStatusText().equals("Entity type not selected"),
                "the HUD should identify the type filter; actual=" + aura.getCombatStatusText()
                    + " observed=" + diagnostics.searchTarget());
            WWidget statusWidget = aura.getWidget(GuiThemes.get());
            check(hasLabel(statusWidget, "Entity type not selected"),
                "combat settings should show the same reason");
            WButton inspect = findButton(statusWidget, "Inspect nearby");
            check(inspect != null && inspect.action != null, "the nearby inspection action must be available");
            inspect.action.run();
            check(hasLabel(statusWidget, "Nearby loaded entities") && hasLabel(statusWidget, "Cow ·"),
                "nearby inspection must list received cows");
            WWidget reportWidget = troubleshooting.getWidget(GuiThemes.get());
            check(findButton(reportWidget, "Copy latest crash report") != null,
                "the report controls must offer crash report copying");
            List<WTextBox> notes = new ArrayList<>();
            collectTextBoxes(reportWidget, notes);
            check(notes.size() == 2, "report must offer expected and observed note fields");
            notes.get(0).set("Expected a target");
            notes.get(1).set("Observed no target");
            WButton copyReport = findButton(reportWidget, "Copy report");
            check(copyReport != null && copyReport.action != null, "report copy action must be available");
            copyReport.action.run();
            String report = mc.keyboardHandler.getClipboard();
            check(report.contains("Expected: Expected a target") && report.contains("Observed: Observed no target"),
                "the copied report must include both user notes");
            check(report.contains("Minecraft: 26.4.1") && report.contains("Packet observations")
                    && report.contains("net.minecraft.network.protocol.game.") && report.contains("Storage ESP:")
                    && report.contains("Chunk Insights:") && report.contains("Entity type not selected")
                    && report.contains("Combat history recording: true | explicit history setting: false"),
                "the report must include versions, observed packet types, storage coverage and the target rejection");
            check(report.contains("Selected packet callback timeline") && report.contains("ServerboundAttackPacket"),
                "the report must include the observed 26.4.1 attack packet type in its selected timeline");
            check(report.contains("recognized storage: 1") && report.contains("loaded storage type minecraft:chest: 1")
                    && report.contains("TROUBLESHOOTING_SYNTHETIC")
                    && !report.contains("192.0.2.42"), "report must include loaded storage and redacted error evidence");
            check(report.contains("Auto Clicker:") && report.contains("left mode/delay:")
                    && report.contains("right mode/delay:") && report.contains(" | Auto Clicker "),
                "the report must include clicker settings and sampled state");
            MeteorClient.LOG.info("TROUBLESHOOTING_REPORT_PASS");
            MeteorClient.LOG.info("KILL_AURA_TARGET_REASONS_PASS");
            setting("entities", "minecraft:cow");
            setting("max-targets", "2");
            setting("natural-pacing", "true");
            setting("pacing-max-extra-ticks", "0");
            setting("rotate", "Always");
            phase = Phase.Initial;
            return;
        }
        if (phase == Phase.Initial) {
            if (aura.getTarget() != first || diagnostics.sent() == 0) return;
            check(aura.getEngagedTargetRank(second) == 0,
                "natural pacing must not queue rotations for multiple targets");
            setting("natural-pacing", "false");
            setting("max-targets", "1");
            setting("rotate", "None");
            command("tp @e[type=minecraft:cow,tag=aura_b,limit=1] 0.5 80 1.5");
            phase = Phase.Retain;
            return;
        }
        if (phase == Phase.Retain) {
            if (second.getZ() > 2.0) return;
            check(aura.getTarget() == first, "eligible primary must remain selected when another target becomes nearer");
            if (++stableTicks < 8) return;
            command("tp @e[type=minecraft:cow,tag=aura_a,limit=1] 32 80 0");
            phase = Phase.Replace;
            return;
        }
        if (phase == Phase.Replace) {
            if (aura.getTarget() != second) return;
            beforeRotation = diagnostics.sent();
            setting("rotate", "Always");
            phase = Phase.Rotated;
            return;
        }
        if (phase == Phase.Rotated) {
            if (diagnostics.sent() <= beforeRotation) return;
            check(diagnostics.events().stream().anyMatch(event -> event.phase() == KillAuraDiagnostics.Phase.Sent),
                "history must record outgoing attack requests");
            setting("rotate", "Smooth");
            setting("smooth-ease-percent", "40");
            setting("smooth-hitbox-aim", "true");
            setting("natural-pacing", "true");
            setting("pacing-max-extra-ticks", "2");
            beforeRotation = diagnostics.sent();
            phase = Phase.Smooth;
            return;
        }
        if (phase == Phase.Smooth) {
            if (diagnostics.sent() <= beforeRotation) return;
            if (firstSmoothTick < 0) {
                firstSmoothTick = diagnostics.tickCount();
                return;
            }
            if (diagnostics.sent() <= beforeRotation + 1) return;
            check(diagnostics.tickCount() > firstSmoothTick, "paced attacks must be sent on different ticks");
            MeteorClient.LOG.info("KILL_AURA_NATURAL_PACING_PASS");
            setting("only-on-click", "true");
            command("tp @e[type=minecraft:cow,tag=aura_b,limit=1] 34 80 0");
            command("summon minecraft:cow 0.5 80 2.5 {NoAI:1b,Tags:[\"aura_invisible\"]}");
            command("effect give @e[type=minecraft:cow,tag=aura_invisible,limit=1] minecraft:invisibility 60 0 true");
            phase = Phase.InvisibleSetup;
            return;
        }
        if (phase == Phase.InvisibleSetup) {
            if (invisibleTarget == null) {
                for (Entity cow : nearbyCows()) {
                    if (cow != first && cow != second && cow.isInvisible()) invisibleTarget = cow;
                }
            }
            if (invisibleTarget == null) return;
            check(invisibleTarget instanceof LivingEntity living && living.getHealth() == living.getMaxHealth(),
                "the invisible mob must not be damaged before the test starts");
            beforeRotation = diagnostics.sent();
            setting("only-on-click", "false");
            phase = Phase.InvisibleAttack;
            return;
        }
        if (phase == Phase.InvisibleAttack) {
            if (!(invisibleTarget instanceof LivingEntity living) || !invisibleTarget.isInvisible()
                || living.getHealth() >= living.getMaxHealth() || diagnostics.sent() <= beforeRotation) return;
            MeteorClient.LOG.info("KILL_AURA_INVISIBLE_MOB_PASS");
            command("kill @e[type=minecraft:cow,tag=aura_invisible]");
            command("summon minecraft:cow 0.5 80 2.5 {NoAI:1b,Tags:[\"aura_damage\"]}");
            phase = Phase.Damage;
            return;
        }
        if (phase == Phase.Damage) {
            if (damageTarget == null) {
                for (Entity cow : nearbyCows()) if (cow != first && cow != second && cow != invisibleTarget) damageTarget = cow;
                if (damageTarget == null) return;
            }
            if (!(damageTarget instanceof LivingEntity living) || living.getHealth() >= living.getMaxHealth()) return;
            setting("only-on-click", "true");
            beforePause = diagnostics.sent();
            stableTicks = 0;
            phase = Phase.Paused;
            return;
        }
        if (phase == Phase.Paused) {
            if (++stableTicks < 5) return;
            check(aura.getTarget() == null && !aura.attacking, "click pause must release the selected target");
            check(diagnostics.phase() == KillAuraDiagnostics.Phase.AwaitingClick && diagnostics.sent() == beforePause,
                "paused status must explain the missing input and send no more attacks");
            aura.disable();
            check(diagnostics.phase() == KillAuraDiagnostics.Phase.Off, "disabled status must be visible");
            WWidget widget = aura.getWidget(GuiThemes.get());
            check(hasLabel(widget, "Status: Disabled"), "module settings must display the latest status");
            check(hasLabel(widget, "Requests sent:"), "module settings must display request counts");
            troubleshooting.disable();
            WWidget stoppedReport = troubleshooting.getWidget(GuiThemes.get());
            WButton copyStopped = findButton(stoppedReport, "Copy report");
            check(copyStopped != null && copyStopped.action != null, "stopped capture must remain copyable");
            copyStopped.action.run();
            check(mc.keyboardHandler.getClipboard().contains("TROUBLESHOOTING_SYNTHETIC"),
                "stopping capture must preserve the report");
            WButton clearCapture = findButton(stoppedReport, "Clear capture");
            check(clearCapture != null && clearCapture.action != null, "captured evidence must be clearable");
            clearCapture.action.run();
            copyStopped.action.run();
            String clearedReport = mc.keyboardHandler.getClipboard();
            check(!clearedReport.contains("TROUBLESHOOTING_SYNTHETIC") && clearedReport.contains("Capture: Capture is off.")
                    && clearedReport.contains("play connections observed: 0"),
                "clearing capture must remove prior evidence and reset its session summary");
            MeteorClient.LOG.info("KILL_AURA_RETENTION_STATUS_PASS");
            phase = Phase.Complete;
            mc.stop();
        }
    }

    private List<Entity> nearbyCows() {
        var mc = MeteorClient.mc;
        List<Entity> cows = new ArrayList<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity.getType() == EntityTypes.COW && !entity.isRemoved() && entity.distanceToSqr(mc.player) < 36) cows.add(entity);
        }
        cows.sort(Comparator.comparingDouble(entity -> entity.distanceToSqr(mc.player)));
        return cows;
    }

    private Vec3 aimPoint(Entity entity) {
        try {
            var method = KillAura.class.getDeclaredMethod("attackAimPoint", Entity.class);
            method.setAccessible(true);
            return (Vec3) method.invoke(aura, entity);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private Vec3 exposedAim(Entity entity) {
        var mc = MeteorClient.mc;
        Vec3 body = entity.getBoundingBox().getCenter();
        check(mc.level.clip(new ClipContext(mc.player.getEyePosition(), body, ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE, mc.player)).getType() != net.minecraft.world.phys.HitResult.Type.MISS,
            "the body must be blocked in the fixture");
        Vec3 aim = aimPoint(entity);
        check(mc.level.clip(new ClipContext(mc.player.getEyePosition(), aim, ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE, mc.player)).getType() == net.minecraft.world.phys.HitResult.Type.MISS,
            "the selected aim point must be visible");
        return aim;
    }

    private void setting(String name, String value) {
        var setting = aura.settings.get(name);
        check(setting != null && setting.parse(value), "could not set " + name);
    }

    private void command(String command) {
        MeteorClient.mc.player.connection.sendCommand(command);
    }

    private static boolean hasLabel(WWidget widget, String prefix) {
        if (widget instanceof WLabel label && label.get().startsWith(prefix)) return true;
        if (widget instanceof WContainer container) {
            for (var cell : container.cells) if (hasLabel(cell.widget(), prefix)) return true;
        }
        return false;
    }

    private static WButton findButton(WWidget widget, String text) {
        if (widget instanceof WButton button && text.equals(button.getText())) return button;
        if (widget instanceof WContainer container) {
            for (var cell : container.cells) {
                WButton found = findButton(cell.widget(), text);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void collectTextBoxes(WWidget widget, List<WTextBox> result) {
        if (widget instanceof WTextBox textBox) result.add(textBox);
        if (widget instanceof WContainer container) {
            for (var cell : container.cells) collectTextBoxes(cell.widget(), result);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
