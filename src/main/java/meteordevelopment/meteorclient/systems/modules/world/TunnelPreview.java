/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.systems.modules.world.TunnelRoute.Step;
import meteordevelopment.meteorclient.systems.modules.world.TunnelSafety.Check;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/** A terrain snapshot for display. Mining still checks the next column right before acting. */
final class TunnelPreview {
    enum Kind { Clear, Dig, Detour, Hazard, Diamond }
    record Mark(Step step, Kind kind) {}
    record Survey(List<Mark> marks, int advance, Check obstruction, boolean diamond) {
        Survey { marks = List.copyOf(marks); }
    }

    static Survey survey(int length, int width, Function<Step, Check> inspect, Predicate<Step> diamondPause) {
        var marks = new ArrayList<Mark>();
        var seen = new HashMap<Step, Check>();
        Function<Step, Check> read = step -> seen.computeIfAbsent(step, inspect);
        int horizon = length == 0 ? TunnelRoute.LOOK_AHEAD : Math.min(length, TunnelRoute.LOOK_AHEAD);
        Step current = new Step(0, 0);
        int advance = 0;
        while (current.forward() < horizon) {
            var ahead = new Step(current.forward() + 1, current.side());
            Check check = read.apply(ahead);
            if (check == Check.Unloaded) {
                marks.add(new Mark(ahead, Kind.Hazard));
                return new Survey(marks, advance, Check.Unloaded, false);
            }
            boolean detouring = !check.usable();
            List<Step> path;
            if (detouring) {
                marks.add(new Mark(ahead, Kind.Hazard));
                // Use the real trip limit so the edge of the preview is not mistaken for an impassable route.
                boolean[] unloaded = {false};
                path = TunnelRoute.detour(current, length, width, step -> {
                    Check candidate = read.apply(step);
                    if (candidate == Check.Unloaded) unloaded[0] = true;
                    return candidate.usable();
                });
                if (path.isEmpty()) return new Survey(marks, advance, unloaded[0] ? Check.Unloaded : check, false);
            } else path = List.of(ahead);

            for (Step step : path) {
                if (step.forward() > horizon) return new Survey(marks, advance, null, false);
                if (diamondPause.test(step)) {
                    marks.add(new Mark(step, Kind.Diamond));
                    return new Survey(marks, advance, null, true);
                }
                Kind kind = detouring ? Kind.Detour : read.apply(step) == Check.Clear ? Kind.Clear : Kind.Dig;
                marks.add(new Mark(step, kind));
                advance = Math.max(advance, step.forward());
                current = step;
            }
        }
        return new Survey(marks, advance, null, false);
    }

    private TunnelPreview() {}
}
