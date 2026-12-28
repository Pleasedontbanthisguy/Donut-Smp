/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.events.packets;

import net.minecraft.world.entity.item.ItemEntity;

/** A pickup packet for a known item, delivered before vanilla updates the entity. */
public record ServerDroppedItemPickupEvent(ItemEntity item, int amount) {}
