package meteordevelopment.meteorclient.systems.modules.world;

import meteordevelopment.meteorclient.systems.modules.world.TunnelCost.Column;
import meteordevelopment.meteorclient.systems.modules.world.TunnelCost.Heading;
import meteordevelopment.meteorclient.systems.modules.world.TunnelCost.Model;
import meteordevelopment.meteorclient.systems.modules.world.TunnelCost.Preference;
import meteordevelopment.meteorclient.systems.modules.world.TunnelRoute.Step;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import static meteordevelopment.meteorclient.systems.modules.world.TunnelSafety.Cell;
import static meteordevelopment.meteorclient.systems.modules.world.TunnelSafety.Check;

public final class TunnelRouteTest {
    private static final Model SHORTEST = new Model(Preference.Shortest, 12);
    private static final Model FASTEST = new Model(Preference.Fastest, 12);

    public static void main(String[] args) {
        check(TunnelSafety.supportedAtFloor(80, 0, true), "a stationary player contacting a full floor can start after teleport");
        check(TunnelSafety.supportedAtFloor(-40, -0.0784, true), "ordinary gravity at floor contact is safe");
        check(!TunnelSafety.supportedAtFloor(80, 0, false), "unknown or non-solid flooring cannot support a player");
        check(!TunnelSafety.supportedAtFloor(80.1, -0.04, true), "a player above the floor is not supported");
        check(!TunnelSafety.supportedAtFloor(80.9999, 0, true), "the next block boundary is not the current floor");
        check(!TunnelSafety.supportedAtFloor(80, -0.2, true), "a fast fall is not treated as standing");
        check(!TunnelSafety.supportedAtFloor(80, 0.1, true), "a rising player is not treated as standing");
        check(!TunnelSafety.supportedAtFloor(Double.NaN, 0, true), "invalid position is not supported");
        var start = new TunnelRoute.Step(0, 0);
        Set<TunnelRoute.Step> blocked = Set.of(new TunnelRoute.Step(1, 0), new TunnelRoute.Step(2, 0),
            new TunnelRoute.Step(0, 1), new TunnelRoute.Step(1, 1));
        var route = shortestDetour(start, 10, 2, 8, step -> blocked.contains(step) ? Check.Fluid : Check.Clear).steps();
        check(!route.isEmpty() && route.getFirst().side() == -1 && route.getLast().side() == 0
            && route.getLast().forward() >= 3, "detour bypasses the obstruction and rejoins the original line");
        TunnelRoute.Step prior = start;
        for (var step : route) {
            int advance = step.forward() - prior.forward();
            check(advance >= 0 && advance + Math.abs(step.side() - prior.side()) == 1
                && !blocked.contains(step), "route stays cardinal, forward only, and off hazards");
            prior = step;
        }
        check(shortestDetour(start, 2, 2, 8, step -> blocked.contains(step) ? Check.Fluid : Check.Clear).steps().isEmpty(), "detour cannot exceed tunnel length");
        check(shortestDetour(start, 10, 0, 8, step -> Check.Clear).steps().isEmpty(), "zero width disables detours");
        var farStart = new TunnelRoute.Step(300, 0);
        var unlimited = shortestDetour(farStart, 0, 2, 8,
            step -> step.equals(new TunnelRoute.Step(301, 0)) ? Check.Fluid : Check.Clear).steps();
        check(!unlimited.isEmpty() && unlimited.getLast().side() == 0
            && unlimited.getLast().forward() >= 302 && unlimited.getLast().forward() <= 308,
            "unlimited tunnels can detour beyond the old length limit with bounded lookahead");
        check(shortestDetour(new TunnelRoute.Step(Integer.MAX_VALUE - 1, 0), 0, 1, 8, step -> Check.Clear).steps().isEmpty(),
            "lookahead cannot overflow at the integer boundary");
        var visited = new HashSet<TunnelRoute.Step>();
        check(shortestDetour(start, 256, 4, 8, step -> {
            check(step.forward() <= 8 && Math.abs(step.side()) <= 4
                && visited.add(step), "each candidate is inspected once inside the configured bounds");
            return step.side() == 0 ? Check.Fluid : Check.Clear;
        }).steps().isEmpty(), "parallel tunnel with no safe return is rejected");

        var feet = new BlockPos(-17, 42, -1);
        Map<BlockPos, Cell> blocks = new HashMap<>();
        blocks.put(feet.below(), Cell.Solid);
        blocks.put(feet.above(), Cell.Mineable);
        blocks.put(feet, Cell.Mineable);
        check(inspect(feet, blocks) == Check.MineHead, "mine head before feet through a two-block face");
        blocks.put(feet.above(2), Cell.Falling);
        check(inspect(feet, blocks) == Check.FallingBlocks, "gravel above the mined face blocks the route");
        blocks.remove(feet.above(2));
        blocks.put(feet.relative(Direction.EAST), Cell.Fluid);
        check(inspect(feet, blocks) == Check.Fluid, "beside the face, fluid can spill into the passage");
        blocks.put(feet.relative(Direction.EAST), Cell.Unknown);
        check(inspect(feet, blocks) == Check.Unknown, "unknown terrain cannot be considered safe");
        var missingNeighbor = feet.relative(Direction.EAST);
        blocks.put(missingNeighbor, Cell.Unloaded);
        var missingInspection = TunnelSafety.inspectDetails(feet, pos -> blocks.getOrDefault(pos, Cell.Air));
        check(missingInspection.check() == Check.Unloaded && !missingInspection.check().usable()
            && missingNeighbor.equals(missingInspection.missingBlock()),
            "an unavailable neighbor stays unsafe and identifies the inspected block");
        var snapshot = new TunnelTerrainSurvey(pos -> blocks.getOrDefault(pos, Cell.Air), pos -> {
            throw new AssertionError("missing terrain must not have a digging estimate");
        });
        check(snapshot.column(feet).check() == Check.Unloaded && missingNeighbor.equals(snapshot.missingBlock(feet)),
            "the route survey keeps the exact missing neighbor for a deferred detour");
        blocks.remove(feet.relative(Direction.EAST));
        blocks.put(feet, Cell.Diamond);
        check(feet.equals(TunnelSafety.visibleDiamond(feet, pos -> blocks.getOrDefault(pos, Cell.Air), feet::equals)),
            "visible diamond below the head block is found");
        check(TunnelSafety.visibleDiamond(feet, pos -> blocks.getOrDefault(pos, Cell.Air), pos -> false) == null,
            "occluded diamond does not produce a target or a preview hint");
        blocks.put(feet, Cell.Mineable);
        blocks.put(feet.above(), Cell.Diamond);
        check(feet.above().equals(TunnelSafety.visibleDiamond(feet, pos -> blocks.getOrDefault(pos, Cell.Air), pos -> true)),
            "the head block is also checked for diamond ore");
        blocks.remove(feet.above());
        check(inspect(feet, blocks) == Check.MineFeet, "after the head is clear, mine feet");
        blocks.remove(feet);
        check(inspect(feet, blocks) == Check.Clear, "advance only after both passage blocks are clear");
        blocks.remove(feet.below());
        check(inspect(feet, blocks) == Check.NoFloor, "a drop is rejected even when the tunnel is clear");
        blocks.put(feet.below(), Cell.Falling);
        check(inspect(feet, blocks) == Check.FallingBlocks, "gravel is not trusted as a floor");
        blocks.put(feet.below(), Cell.Unloaded);
        check(inspect(feet, blocks) == Check.Unloaded, "an unloaded floor cannot be treated as support");
        blocks.put(feet.below(), Cell.Unknown);
        check(inspect(feet, blocks) == Check.Unknown, "out-of-bounds terrain remains a separate stop");
        lavaPool();
        changedRoute();
        preview();
        weightedChoice();
        estimateLoadedTerrain();
    }

    private static void lavaPool() {
        // A pool runs north/south for 13 blocks and spans nine columns. Neither the old
        // eight-block horizon nor the old four-block width can produce a safe return.
        var start = new TunnelRoute.Step(0, 0);
        Function<TunnelRoute.Step, Check> terrain = step -> TunnelSafety.inspect(
            new BlockPos(step.side(), 40, step.forward()), pos -> {
                if (pos.getY() == 39) return Cell.Solid;
                if (pos.getY() == 40 && pos.getZ() >= 2 && pos.getZ() <= 14 && Math.abs(pos.getX()) <= 4) return Cell.Fluid;
                return pos.getY() == 41 ? Cell.Mineable : Cell.Air;
            });
        check(shortestDetour(start, 0, 6, 8, terrain).steps().isEmpty(), "short search cannot clear a long lava pool");
        check(shortestDetour(start, 0, 4, 24, terrain).steps().isEmpty(), "narrow detour cannot clear a wide pool");
        check(shortestDetour(start, 15, 6, 24, terrain).steps().isEmpty(), "a return beyond the length limit does not count");
        var plan = shortestDetour(start, 0, 6, 24, terrain);
        check(!plan.steps().isEmpty() && plan.steps().getLast().equals(new TunnelRoute.Step(16, 0))
            && plan.steps().stream().mapToInt(step -> Math.abs(step.side())).max().orElseThrow() == 6,
            "wide search detours around the pool and keeps the adjacent-block fluid clearance");
        checkPath(start, plan.steps(), terrain);
    }

    private static void changedRoute() {
        var start = new TunnelRoute.Step(0, 0);
        var firstHazard = new TunnelRoute.Step(1, 0);
        var original = shortestDetour(start, 8, 2, 8,
            step -> step.equals(firstHazard) ? Check.Fluid : Check.Clear).steps();
        var reached = original.getFirst();
        var newlyUnsafe = original.get(1);
        Function<TunnelRoute.Step, Check> terrain = step ->
            step.equals(firstHazard) || step.equals(newlyUnsafe) ? Check.Fluid : Check.Clear;
        var replacement = shortestDetour(reached, 8, 2, 8, terrain).steps();
        check(!replacement.isEmpty() && replacement.getLast().side() == 0 && !replacement.contains(newlyUnsafe),
            "a new hazard can be avoided from the already reached side lane");
        checkPath(reached, replacement, terrain);

        var end = new TunnelRoute.Step(8, 2);
        var returnPath = shortestDetour(end, 8, 2, 8, step -> Check.Clear).steps();
        check(returnPath.equals(List.of(new TunnelRoute.Step(8, 1), new TunnelRoute.Step(8, 0))),
            "a replacement route can finish by returning sideways at the configured end");
        var unavailable = new TunnelRoute.Step(1, 1);
        var waiting = shortestDetour(start, 8, 1, 8, step -> step.equals(unavailable)
            ? Check.Unloaded : step.forward() == 1 ? Check.Fluid : Check.Clear);
        check(waiting.steps().isEmpty() && unavailable.equals(waiting.unloaded()),
            "a missing chunk prevents committing to that route and identifies the unchecked column");
    }

    private static void checkPath(TunnelRoute.Step start, List<TunnelRoute.Step> steps,
                                  Function<TunnelRoute.Step, Check> terrain) {
        for (var step : steps) {
            int forward = step.forward() - start.forward();
            check(forward >= 0 && forward + Math.abs(step.side() - start.side()) == 1 && terrain.apply(step).usable(),
                "detour stays level and cardinal and visits only checked terrain");
            start = step;
        }
    }

    private static void preview() {
        var lava = new TunnelRoute.Step(2, 0);
        var diamond = new TunnelRoute.Step(4, 0);
        var seen = new HashSet<TunnelRoute.Step>();
        var survey = shortestPreview(32, 2, 24, step -> {
            check(seen.add(step), "preview inspects each candidate only once");
            return step.equals(lava) ? Check.Fluid : step.forward() == 1 && step.side() == 0 ? Check.Clear : Check.MineHead;
        }, diamond::equals);
        var marks = survey.marks();
        check(marks.getFirst().kind() == TunnelPreview.Kind.Clear
            && marks.contains(new TunnelPreview.Mark(lava, TunnelPreview.Kind.Hazard))
            && marks.stream().anyMatch(mark -> mark.kind() == TunnelPreview.Kind.Detour && mark.step().side() != 0),
            "preview preserves both the lava warning and the planned bypass");
        check(survey.diamond() && survey.obstruction() == null
            && marks.getLast().equals(new TunnelPreview.Mark(diamond, TunnelPreview.Kind.Diamond))
            && survey.advance() == 3, "preview ends before the diamond column");

        var drop = shortestPreview(5, 0, 24, step -> step.equals(lava) ? Check.NoFloor : Check.MineFeet, step -> false);
        check(drop.obstruction() == Check.NoFloor && drop.advance() == 1 && !drop.diamond(),
            "a drop with no detours is the end of the usable route");

        var atHorizon = new TunnelRoute.Step(TunnelPreview.DEFAULT_DISPLAY_DISTANCE, 0);
        var edge = shortestPreview(32, 2, 24, step -> step.equals(atHorizon) ? Check.Fluid : Check.Clear, step -> false);
        check(edge.obstruction() == null && edge.advance() == TunnelPreview.DEFAULT_DISPLAY_DISTANCE
            && edge.marks().stream().noneMatch(mark -> mark.step().forward() > TunnelPreview.DEFAULT_DISPLAY_DISTANCE),
            "a detour may rejoin beyond the preview without drawing beyond it or reporting a false obstruction");
        var unlimited = shortestPreview(0, 2, 24, step -> step.equals(lava) ? Check.Fluid : Check.Clear, step -> false);
        check(unlimited.obstruction() == null && unlimited.advance() == TunnelPreview.DEFAULT_DISPLAY_DISTANCE
            && unlimited.marks().stream().anyMatch(mark -> mark.kind() == TunnelPreview.Kind.Detour),
            "unlimited preview shows a bounded route and detours normally");

        var missing = shortestPreview(0, 2, 24, step -> step.equals(lava) ? Check.Unloaded : Check.Clear, step -> false);
        check(missing.obstruction() == Check.Unloaded && missing.advance() == 1
            && missing.marks().stream().noneMatch(mark -> mark.kind() == TunnelPreview.Kind.Detour),
            "preview waits at a missing chunk instead of suggesting a bypass");
        var missingDetour = shortestPreview(0, 1, 24, step -> step.equals(lava) ? Check.Fluid
            : step.forward() == 2 && step.side() != 0 ? Check.Unloaded : Check.Clear, step -> false);
        check(missingDetour.obstruction() == Check.Unloaded && missingDetour.advance() == 1,
            "a detour that depends on unloaded terrain reports the missing chunk");
    }

    private static TunnelRoute.Plan shortestDetour(Step start, int length, int width, int lookAhead, Function<Step, Check> inspect) {
        return TunnelRoute.detour(start, length, width, lookAhead, Heading.Forward, SHORTEST,
            step -> new Column(inspect.apply(step), 0, 0));
    }

    private static TunnelPreview.Survey shortestPreview(int length, int width, int lookAhead, Function<Step, Check> inspect,
                                                       Predicate<Step> diamond) {
        return TunnelPreview.survey(length, width, lookAhead, TunnelPreview.DEFAULT_DISPLAY_DISTANCE, SHORTEST,
            step -> new Column(inspect.apply(step), 0, 0), diamond);
    }

    private static void weightedChoice() {
        var start = new Step(0, 0);
        var clear = new Column(Check.Clear, 0, 0);
        var fluid = new Column(Check.Fluid, 0, 0);
        Function<Step, Column> terrain = step -> {
            if (step.forward() == 1 && (step.side() == 0 || step.side() == 1)) return fluid;
            if (step.forward() == 1 && step.side() < 0) return new Column(Check.MineHead, 2, 160);
            return clear;
        };
        var shortest = TunnelRoute.detour(start, 8, 2, 8, Heading.Forward, SHORTEST, terrain).steps();
        var sampled = new HashSet<Step>();
        var quickest = TunnelRoute.detour(start, 8, 2, 8, Heading.Forward, FASTEST, step -> {
            check(sampled.add(step), "the different arrival headings share the same terrain sample");
            return terrain.apply(step);
        }).steps();
        check(shortest.getFirst().side() < 0 && quickest.getFirst().side() > 0 && quickest.size() > shortest.size(),
            "fastest can take more steps to avoid lengthy digging");
        checkPath(start, quickest, step -> terrain.apply(step).check());

        Function<Step, Column> symmetric = step -> step.equals(new Step(1, 0)) ? fluid : clear;
        var right = TunnelRoute.detour(start, 8, 2, 8, Heading.Right, FASTEST, symmetric);
        var left = TunnelRoute.detour(start, 8, 2, 8, Heading.Left, FASTEST, symmetric);
        check(right.steps().getFirst().side() > 0 && left.steps().getFirst().side() < 0,
            "the player's facing breaks a tie between equally clear detours");
        check(FASTEST.estimatedTicks(Heading.Left, Heading.Right, clear) > FASTEST.estimatedTicks(Heading.Forward, Heading.Right, clear),
            "a U turn costs more than a quarter turn");
    }

    private static void estimateLoadedTerrain() {
        check(TunnelCost.breakTicks(0.25f, false) > TunnelCost.breakTicks(0.5f, false), "slower tools increase the dig estimate");
        check(TunnelCost.breakTicks(Float.POSITIVE_INFINITY, false) == TunnelCost.breakTicks(0, true)
            && TunnelCost.breakTicks(Float.NaN, false) > TunnelCost.breakTicks(0.01f, false),
            "instant breaks and unusable rates have finite positive costs");
        var origin = new BlockPos(0, 80, 0);
        var checked = new HashSet<BlockPos>();
        var estimated = new HashSet<BlockPos>();
        var survey = new TunnelTerrainSurvey(pos -> {
            check(checked.add(pos), "adjacent columns share block reads within a snapshot");
            if (pos.getY() == 79) return Cell.Solid;
            if (pos.getZ() == 13 && pos.getY() == 80) return Cell.Unloaded;
            if (pos.getZ() == 1 && (pos.getY() == 80 || pos.getY() == 81)) return Cell.Mineable;
            return Cell.Air;
        }, pos -> {
            check(estimated.add(pos), "each planned block is estimated once");
            return pos.getY() == 80 ? 20 : 40;
        });
        var view = TunnelPreview.survey(0, 3, 24, 16, FASTEST,
            step -> survey.column(origin.offset(step.side(), 0, step.forward())), step -> false);
        check(view.advance() == 11 && view.obstruction() == Check.Unloaded && view.blocksToMine() == 2
            && view.estimatedTicks() == 11 * 16 + 60 && estimated.size() == 2,
            "extended preview totals both blocks of the first face and ends before the unchecked column");
    }

    private static Check inspect(BlockPos feet, Map<BlockPos, Cell> terrain) {
        return TunnelSafety.inspect(feet, pos -> terrain.getOrDefault(pos, Cell.Air));
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
