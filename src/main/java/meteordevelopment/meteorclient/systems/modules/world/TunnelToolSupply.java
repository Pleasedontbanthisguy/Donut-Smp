/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;

import java.util.function.IntFunction;

/** Selects a hotbar spare without changing tool type, enchantments, or other item components. */
final class TunnelToolSupply {
    static boolean nearlyBroken(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.isDamageableItem()
            && (long) stack.getMaxDamage() - stack.getDamageValue() <= 1;
    }

    static int findSpare(ItemStack held, int selectedSlot, IntFunction<ItemStack> hotbar) {
        if (!nearlyBroken(held) || hotbar == null) return -1;
        int bestSlot = -1;
        long mostRemaining = 1;
        for (int slot = 0; slot < 9; slot++) {
            if (slot == selectedSlot) continue;
            ItemStack candidate = hotbar.apply(slot);
            if (candidate == null || candidate.isEmpty() || !candidate.isDamageableItem()
                || !ItemStack.matchesIgnoringComponents(held, candidate, type -> type == DataComponents.DAMAGE)) continue;
            long remaining = (long) candidate.getMaxDamage() - candidate.getDamageValue();
            if (remaining > mostRemaining) {
                bestSlot = slot;
                mostRemaining = remaining;
            }
        }
        return bestSlot;
    }

    private TunnelToolSupply() {}
}
