/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;
import java.util.List;
import java.util.Set;

public final class BaseLeadBrowserTest {
    public static void main(String[] args) {
        var near = lead(1, 9, false);
        var far = lead(100, 15, false);
        var generated = lead(-1, 12, true);
        var input = List.of(near, far, generated);
        check(BaseLeadBrowser.select(input, BaseLeadBrowser.Order.Strongest, 0, true, 0.5, 0.5, 0.5)
            .equals(List.of(far, generated, near)), "strongest ordering respects score");
        check(BaseLeadBrowser.select(input, BaseLeadBrowser.Order.Nearest, 0, true, 0.5, 0.5, 0.5)
            .equals(List.of(generated, near, far)), "nearest ties prefer stronger evidence");
        check(BaseLeadBrowser.select(input, BaseLeadBrowser.Order.Strongest, 10, false, 0, 0, 0)
            .equals(List.of(far)), "filters apply to score and generated clues");
        check(BaseLeadBrowser.select(input, BaseLeadBrowser.Order.Nearest, 0, true, Double.NaN, 0, 0)
            .equals(List.of(far, generated, near)), "invalid origin falls back to score order");
        check(input.equals(List.of(near, far, generated)), "selection leaves the scanner results unchanged");
        check(Double.isFinite(BaseLeadBrowser.distanceSquared(lead(Integer.MAX_VALUE, 10, false), Integer.MIN_VALUE, 0, 0)),
            "distance handles extreme coordinates without integer overflow");
    }

    private static BaseLeadClusters.Lead lead(int x, int score, boolean generated) {
        return new BaseLeadClusters.Lead(new BlockPos(x, 0, 0), score,
            Set.of(BaseLeadClusters.Kind.STORAGE, BaseLeadClusters.Kind.STATION, BaseLeadClusters.Kind.REDSTONE), generated);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
