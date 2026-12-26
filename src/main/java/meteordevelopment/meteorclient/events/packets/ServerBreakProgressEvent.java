/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.events.packets;

import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;

/** A block-break progress report received on the client thread. */
public record ServerBreakProgressEvent(ClientboundBlockDestructionPacket packet) {}
