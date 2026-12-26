/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.utils.render.postprocess;

public final class EntityOutlinePassTest {
    public static void main(String[] args) {
        check(!EntityOutlinePass.required(false, false, true, 3.5), "inactive or unrelated modes need no pass");
        check(!EntityOutlinePass.required(false, true, false, 3.5), "disabled glow halo needs no pass");
        check(!EntityOutlinePass.required(false, true, true, 0), "transparent glow halo needs no pass");
        check(EntityOutlinePass.required(false, true, true, 0.01), "visible glow halo needs a pass");
        check(EntityOutlinePass.required(true, false, true, 0), "shader outline remains at zero halo strength");
        check(EntityOutlinePass.required(true, false, false, 0), "shader works with soft glow disabled");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
