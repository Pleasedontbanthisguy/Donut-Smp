/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.combat;

import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.ServerEntityDamageEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;

import java.util.concurrent.TimeUnit;

/** Local audio feedback for damage the server attributes to the local player. */
public final class HitSounds extends Module {
    private final Setting<Tone> tone = settings.getDefaultGroup().add(new EnumSetting.Builder<Tone>()
        .name("tone").description("Sound played when your damage is reported.")
        .defaultValue(Tone.Pickup).build());

    private final Setting<Double> volume = settings.getDefaultGroup().add(new DoubleSetting.Builder()
        .name("volume").description("Local volume for the hit sound.")
        .defaultValue(0.65).range(0, 1).sliderRange(0, 1).build());

    private final Setting<Boolean> playersOnly = settings.getDefaultGroup().add(new BoolSetting.Builder()
        .name("players-only").description("Only play the sound for damage to loaded players.")
        .defaultValue(false).build());

    private final Setting<Integer> minimumGap = settings.getDefaultGroup().add(new IntSetting.Builder()
        .name("minimum-gap").description("Minimum time in milliseconds between cues for rapid damage reports.")
        .defaultValue(120).range(0, 1000).sliderRange(0, 500).build());

    private boolean played;
    private long lastPlayed;

    public HitSounds() {
        super(Categories.Combat, "hit-sounds", "Plays a local sound when the server reports damage you caused.");
    }

    @Override
    public void onActivate() {
        played = false;
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        played = false;
    }

    @EventHandler
    private void onDamage(ServerEntityDamageEvent event) {
        if (mc.player == null || mc.level == null) return;
        var packet = event.packet();
        int localId = mc.player.getId();
        if (packet.sourceCauseId() != localId || packet.entityId() == localId) return;
        var victim = mc.level.getEntity(packet.entityId());
        if (victim == null || victim.isRemoved() || (playersOnly.get() && !(victim instanceof Player))) return;
        float loudness = volume.get().floatValue();
        if (loudness <= 0) return;

        long now = System.nanoTime();
        if (played && now - lastPlayed < TimeUnit.MILLISECONDS.toNanos(minimumGap.get())) return;
        lastPlayed = now;
        played = true;
        mc.player.playSound(tone.get().sound(), loudness, 1.0f);
    }

    public enum Tone {
        Pickup, Chime, Hat;

        private SoundEvent sound() {
            return switch (this) {
                case Pickup -> SoundEvents.EXPERIENCE_ORB_PICKUP;
                case Chime -> SoundEvents.NOTE_BLOCK_CHIME.value();
                case Hat -> SoundEvents.NOTE_BLOCK_HAT.value();
            };
        }
    }
}
