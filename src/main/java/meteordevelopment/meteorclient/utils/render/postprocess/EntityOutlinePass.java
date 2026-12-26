/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.utils.render.postprocess;

final class EntityOutlinePass {
    private EntityOutlinePass() {}

    static boolean required(boolean shader, boolean glow, boolean softGlow, double strength) {
        // Shader mode also draws the outline or fill when the halo is transparent.
        return shader || (glow && softGlow && strength > 0);
    }
}
