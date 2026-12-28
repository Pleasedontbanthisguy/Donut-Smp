package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.systems.modules.world.TunnelCost.Column;
import meteordevelopment.meteorclient.systems.modules.world.TunnelCost.Heading;
import meteordevelopment.meteorclient.systems.modules.world.TunnelCost.Model;
import meteordevelopment.meteorclient.systems.modules.world.TunnelCost.Preference;
import meteordevelopment.meteorclient.systems.modules.world.TunnelSafety.Check;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.Function;

/** Searches only the rectangle ahead of the miner. Each step is level and cardinal. */
final class TunnelRoute {
    static final int DEFAULT_LOOK_AHEAD = 24;
    static final int MAX_LOOK_AHEAD = 48;
    static final int MAX_WIDTH = 12;

    record Step(int forward, int side) {}
    record Plan(List<Step> steps, Step unloaded) {}

    private record State(Step step, Heading heading) {}
    private record Entry(State state, int cost, int order) {}

    static Plan detour(Step start, int length, int width, int lookAhead, Heading heading, Model cost,
                       Function<Step, Column> inspect) {
        if (width <= 0) return new Plan(List.of(), null);
        long horizon = (long) start.forward + lookAhead;
        int end = (int) Math.min(Integer.MAX_VALUE, length == 0 ? horizon : Math.min(length, horizon));
        // When replanning from a side lane, make progress unless the remaining move is the final return.
        long rejoinFrom = (long) start.forward + (start.side == 0 ? 2 : end == start.forward ? 0 : 1);
        Step unloaded = null;
        var pending = new PriorityQueue<Entry>(Comparator.comparingInt(Entry::cost).thenComparingInt(Entry::order));
        var previous = new HashMap<State, State>();
        var costs = new HashMap<State, Integer>();
        var terrain = new HashMap<Step, Column>();
        var candidates = new Step[3];
        // Shortest can ignore heading entirely; Fastest keeps it because the next turn has a cost.
        boolean weighted = cost.preference() == Preference.Fastest;
        var seed = new State(start, weighted ? heading : Heading.Forward);
        int order = 0;
        pending.add(new Entry(seed, 0, order++));
        costs.put(seed, 0);

        while (!pending.isEmpty()) {
            Entry entry = pending.remove();
            State state = entry.state;
            if (entry.cost != costs.get(state)) continue;
            Step here = state.step;
            if (here.side == 0 && here.forward >= rejoinFrom) {
                var path = new ArrayList<Step>();
                for (State node = state; !node.equals(seed); node = previous.get(node)) path.add(node.step);
                Collections.reverse(path);
                return new Plan(List.copyOf(path), null);
            }
            int count = 0;
            if (here.forward < end) candidates[count++] = new Step(here.forward + 1, here.side);
            if (here.side < width) candidates[count++] = new Step(here.forward, here.side + 1);
            if (here.side > -width) candidates[count++] = new Step(here.forward, here.side - 1);
            for (int i = 0; i < count; i++) {
                Step next = candidates[i];
                if (next.equals(start)) continue;
                Column column = terrain.computeIfAbsent(next, inspect);
                if (!column.check().usable()) {
                    if (column.check() == Check.Unloaded && unloaded == null) unloaded = next;
                    continue;
                }
                Heading move = Heading.between(here, next);
                var destination = new State(next, weighted ? move : Heading.Forward);
                int price = entry.cost + cost.score(state.heading, move, column);
                if (price >= costs.getOrDefault(destination, Integer.MAX_VALUE)) continue;
                costs.put(destination, price);
                previous.put(destination, state);
                pending.add(new Entry(destination, price, order++));
            }
        }
        return new Plan(List.of(), unloaded);
    }

    private TunnelRoute() {}
}
