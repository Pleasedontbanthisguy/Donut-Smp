package meteordevelopment.meteorclient.systems.modules.world;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.function.Predicate;

/** Searches only the rectangle ahead of the miner. Each step is level and cardinal. */
final class TunnelRoute {
    static final int LOOK_AHEAD = 8;

    record Step(int forward, int side) {}

    static List<Step> detour(Step start, int length, int width, Predicate<Step> safe) {
        if (width == 0) return List.of();
        long horizon = (long) start.forward + LOOK_AHEAD;
        int end = (int) Math.min(Integer.MAX_VALUE, length == 0 ? horizon : Math.min(length, horizon));
        var pending = new ArrayDeque<Step>();
        var previous = new HashMap<Step, Step>();
        pending.add(start);
        previous.put(start, null);
        while (!pending.isEmpty()) {
            Step here = pending.removeFirst();
            if (here.side == 0 && (long) here.forward >= (long) start.forward + 2) {
                var path = new ArrayList<Step>();
                for (Step step = here; !step.equals(start); step = previous.get(step)) path.add(step);
                Collections.reverse(path);
                return List.copyOf(path);
            }
            if (here.forward < end) visit(new Step(here.forward + 1, here.side), here, safe, pending, previous);
            if (here.side < width) visit(new Step(here.forward, here.side + 1), here, safe, pending, previous);
            if (here.side > -width) visit(new Step(here.forward, here.side - 1), here, safe, pending, previous);
        }
        return List.of();
    }

    private static void visit(Step next, Step from, Predicate<Step> safe, ArrayDeque<Step> pending, HashMap<Step, Step> previous) {
        if (previous.containsKey(next)) return;
        // Remember rejected cells too, so each column is inspected at most once per plan.
        previous.put(next, from);
        if (safe.test(next)) pending.addLast(next);
    }

    private TunnelRoute() {}
}
