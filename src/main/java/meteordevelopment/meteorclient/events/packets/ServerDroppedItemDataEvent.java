/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.events.packets;

import net.minecraft.world.entity.item.ItemEntity;

/** A received metadata update has been applied to a tracked dropped item. */
public record ServerDroppedItemDataEvent(ItemEntity entity) {}
