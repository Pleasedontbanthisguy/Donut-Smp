/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.events.packets;

import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;

/** A spawn packet observed on the client thread before vanilla creates the entity. */
public record ServerEntitySpawnEvent(ClientboundAddEntityPacket packet) {}
