/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;

record ESPFocusStatus(String activity, String hazards, boolean hasHazard) {
    private static final String SEPARATOR = " · ";
    private static final String NO_HAZARDS = "No reported hazards";

    static ESPFocusStatus read(Entity entity) {
        LivingEntity living = entity instanceof LivingEntity value ? value : null;
        Entity vehicle = entity.getVehicle();
        String mount = vehicle != null && !vehicle.isRemoved() && vehicle.level() == entity.level()
            ? vehicle.getType().getDescription().getString() : null;
        boolean usingItem = living != null && living.isUsingItem();
        String item = null;
        if (usingItem) {
            // The active hand and its equipment update independently on remote entities.
            ItemStack stack = living.getItemInHand(living.getUsedItemHand());
            if (!stack.isEmpty()) item = ESP.watchSafeText(stack.getHoverName().getString());
        }
        String activity = activity(entity.getPose(), entity.isSprinting(), mount, usingItem, item);
        String hazards = hazards(living == null ? 0 : living.getAirSupply(), living == null ? 0 : living.getMaxAirSupply(),
            entity.isOnFire(), entity.getTicksFrozen(), entity.getTicksRequiredToFreeze());
        return hazards.isEmpty() ? new ESPFocusStatus(activity, NO_HAZARDS, false)
            : new ESPFocusStatus(activity, hazards, true);
    }

    static String activity(Pose pose, boolean sprinting, String mount, boolean usingItem, String item) {
        String movement;
        if (mount != null && !mount.isBlank()) movement = "Riding " + mount;
        else if (pose == Pose.STANDING) movement = sprinting ? "Sprinting" : "";
        else if (pose == Pose.FALL_FLYING) movement = "Gliding";
        else if (pose == Pose.SWIMMING) movement = "Swimming pose"; // Also used when crawling.
        else {
            String name = pose.getSerializedName().replace('_', ' ');
            movement = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        }

        if (usingItem) {
            String use = item == null || item.isBlank() ? "Using an item" : "Using " + item;
            return join(movement, use);
        }
        return movement.isEmpty() ? "Standing pose" : movement;
    }

    static String hazards(int air, int maxAir, boolean onFire, int frozenTicks, int ticksToFreeze) {
        // Low air is a reported value; it doesn't establish that the entity is drowning.
        String result = maxAir > 0 && air <= maxAir / 3 ? "Air " + percent(air, maxAir) + "%" : "";
        if (onFire) result = join(result, "On fire");
        if (frozenTicks > 0 && ticksToFreeze > 0) {
            result = join(result, frozenTicks >= ticksToFreeze ? "Frozen" : "Cold " + percent(frozenTicks, ticksToFreeze) + "%");
        }
        return result;
    }

    private static int percent(int current, int maximum) {
        return (int) (100L * Math.clamp(current, 0, maximum) / maximum);
    }

    private static String join(String first, String next) {
        return first.isEmpty() ? next : first + SEPARATOR + next;
    }
}
