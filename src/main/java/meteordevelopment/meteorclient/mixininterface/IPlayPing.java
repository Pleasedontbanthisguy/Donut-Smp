/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client/).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.mixininterface;

import meteordevelopment.meteorclient.utils.network.PlayPingProbe;
import org.jspecify.annotations.Nullable;

public interface IPlayPing {
    PlayPingProbe.@Nullable Sample meteor$samplePlayPing();
}
