/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.events.packets;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;

/** Position or lifecycle packet delivered on the client thread before vanilla handles it. */
public record ServerUntrackedEntityEvent(Packet<ClientGamePacketListener> packet) {}
