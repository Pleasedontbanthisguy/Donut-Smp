/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Arrays;

public final class TunnelToolSupplyTest {
    @SuppressWarnings("deprecation")
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Standalone tests have no loaded-world component registry.
        var defaults = DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE, 1)
            .set(DataComponents.MAX_DAMAGE, 250).set(DataComponents.DAMAGE, 0).build();
        Items.IRON_PICKAXE.builtInRegistryHolder().bindComponents(defaults);
        Items.DIAMOND_PICKAXE.builtInRegistryHolder().bindComponents(defaults);
        var held = new ItemStack(Items.IRON_PICKAXE);
        held.setDamageValue(held.getMaxDamage() - 1);
        var slots = new ItemStack[9];
        Arrays.fill(slots, ItemStack.EMPTY);
        slots[0] = held;
        slots[1] = new ItemStack(Items.DIAMOND_PICKAXE);
        slots[2] = new ItemStack(Items.IRON_PICKAXE);
        slots[2].setDamageValue(slots[2].getMaxDamage() - 1);
        slots[3] = new ItemStack(Items.IRON_PICKAXE);
        slots[3].setDamageValue(slots[3].getMaxDamage() - 15);
        slots[4] = new ItemStack(Items.IRON_PICKAXE);
        slots[4].set(DataComponents.CUSTOM_NAME, Component.literal("Special tool"));
        slots[5] = new ItemStack(Items.IRON_PICKAXE);
        check(TunnelToolSupply.nearlyBroken(held), "one remaining durability is protected");
        check(TunnelToolSupply.findSpare(held, 0, i -> slots[i]) == 5,
            "chooses the most durable matching spare and preserves custom components");
        slots[5] = ItemStack.EMPTY;
        check(TunnelToolSupply.findSpare(held, 0, i -> slots[i]) == 3, "partly used matching tools remain eligible");
        slots[3] = ItemStack.EMPTY;
        check(TunnelToolSupply.findSpare(held, 0, i -> slots[i]) == -1,
            "different tools, different components and nearly broken spares are rejected");
        check(TunnelToolSupply.findSpare(held, 0, null) == -1, "missing inventory is safe");
        held.setDamageValue(held.getMaxDamage() - 2);
        check(!TunnelToolSupply.nearlyBroken(held) && TunnelToolSupply.findSpare(held, 0, i -> slots[i]) == -1,
            "a usable held tool is not replaced early");
        check(!TunnelToolSupply.nearlyBroken(ItemStack.EMPTY) && !TunnelToolSupply.nearlyBroken(null),
            "empty hands do not trigger tool replacement");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
