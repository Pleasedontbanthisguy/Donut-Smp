/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.systems.modules.world.TunnelCost.Column;
import meteordevelopment.meteorclient.systems.modules.world.TunnelCost.Heading;
import meteordevelopment.meteorclient.systems.modules.world.TunnelCost.Model;
import meteordevelopment.meteorclient.systems.modules.world.TunnelRoute.Step;
import meteordevelopment.meteorclient.systems.modules.world.TunnelSafety.Check;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/** A terrain snapshot for display. Mining still checks the next column right before acting. */
final class TunnelPreview {
    static final int DEFAULT_DISPLAY_DISTANCE = 8;
    static final int MAX_DISPLAY_DISTANCE = 48;
    enum Kind { Clear, Dig, Detour, Hazard, Diamond }
    record Mark(Step step, Kind kind) {}
    record Survey(List<Mark> marks, int advance, Check obstruction, boolean diamond, int blocksToMine, int estimatedTicks) {
        Survey { marks = List.copyOf(marks); }
    }

    static Survey survey(int length, int width, int detourLookAhead, int displayDistance, Model cost,
                         Function<Step, Column> inspect, Predicate<Step> diamondPause) {
        var marks = new ArrayList<Mark>();
        var seen = new HashMap<Step, Column>();
        Function<Step, Column> read = step -> seen.computeIfAbsent(step, inspect);
        int horizon = length == 0 ? displayDistance : Math.min(length, displayDistance);
        Step current = new Step(0, 0);
        Heading heading = Heading.Forward;
        int advance = 0, blocksToMine = 0, ticks = 0;
        while (current.forward() < horizon) {
            var ahead = new Step(current.forward() + 1, current.side());
            Check check = read.apply(ahead).check();
            if (check == Check.Unloaded) {
                marks.add(new Mark(ahead, Kind.Hazard));
                return new Survey(marks, advance, Check.Unloaded, false, blocksToMine, ticks);
            }
            boolean detouring = !check.usable();
            List<Step> path;
            if (detouring) {
                marks.add(new Mark(ahead, Kind.Hazard));
                // Use the real search bounds even when the route rejoins beyond the part being drawn.
                TunnelRoute.Plan plan = TunnelRoute.detour(current, length, width, detourLookAhead, heading, cost, read);
                path = plan.steps();
                if (path.isEmpty()) {
                    return new Survey(marks, advance, plan.unloaded() == null ? check : Check.Unloaded, false, blocksToMine, ticks);
                }
            } else path = List.of(ahead);

            for (Step step : path) {
                if (step.forward() > horizon) return new Survey(marks, advance, null, false, blocksToMine, ticks);
                if (diamondPause.test(step)) {
                    marks.add(new Mark(step, Kind.Diamond));
                    return new Survey(marks, advance, null, true, blocksToMine, ticks);
                }
                Column column = read.apply(step);
                Kind kind = detouring ? Kind.Detour : column.check() == Check.Clear ? Kind.Clear : Kind.Dig;
                marks.add(new Mark(step, kind));
                advance = Math.max(advance, step.forward());
                Heading nextHeading = Heading.between(current, step);
                ticks += cost.estimatedTicks(heading, nextHeading, column);
                blocksToMine += column.blocksToMine();
                heading = nextHeading;
                current = step;
            }
        }
        return new Survey(marks, advance, null, false, blocksToMine, ticks);
    }

    private TunnelPreview() {}
}
