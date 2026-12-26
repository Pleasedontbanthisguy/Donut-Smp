package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static meteordevelopment.meteorclient.systems.modules.world.TunnelSafety.Cell;
import static meteordevelopment.meteorclient.systems.modules.world.TunnelSafety.Check;

public final class TunnelRouteTest {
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
        var route = TunnelRoute.detour(start, 10, 2, step -> !blocked.contains(step));
        check(!route.isEmpty() && route.getFirst().side() == -1 && route.getLast().side() == 0
            && route.getLast().forward() >= 3, "detour bypasses the obstruction and rejoins the original line");
        TunnelRoute.Step prior = start;
        for (var step : route) {
            int advance = step.forward() - prior.forward();
            check(advance >= 0 && advance + Math.abs(step.side() - prior.side()) == 1
                && !blocked.contains(step), "route stays cardinal, forward only, and off hazards");
            prior = step;
        }
        check(TunnelRoute.detour(start, 2, 2, step -> !blocked.contains(step)).isEmpty(), "detour cannot exceed tunnel length");
        check(TunnelRoute.detour(start, 10, 0, step -> true).isEmpty(), "zero width disables detours");
        var farStart = new TunnelRoute.Step(300, 0);
        var unlimited = TunnelRoute.detour(farStart, 0, 2,
            step -> !step.equals(new TunnelRoute.Step(301, 0)));
        check(!unlimited.isEmpty() && unlimited.getLast().side() == 0
            && unlimited.getLast().forward() >= 302 && unlimited.getLast().forward() <= 308,
            "unlimited tunnels can detour beyond the old length limit with bounded lookahead");
        check(TunnelRoute.detour(new TunnelRoute.Step(Integer.MAX_VALUE - 1, 0), 0, 1, step -> true).isEmpty(),
            "lookahead cannot overflow at the integer boundary");
        var visited = new HashSet<TunnelRoute.Step>();
        check(TunnelRoute.detour(start, 256, 4, step -> {
            check(step.forward() <= TunnelRoute.LOOK_AHEAD && Math.abs(step.side()) <= 4
                && visited.add(step), "each candidate is inspected once inside the configured bounds");
            return step.side() != 0;
        }).isEmpty(), "parallel tunnel with no safe return is rejected");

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
        blocks.put(feet.relative(Direction.EAST), Cell.Unloaded);
        check(inspect(feet, blocks) == Check.Unloaded && !Check.Unloaded.usable(),
            "an unavailable adjacent chunk is distinct from a world boundary and remains unsafe");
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
        preview();
    }

    private static void preview() {
        var lava = new TunnelRoute.Step(2, 0);
        var diamond = new TunnelRoute.Step(4, 0);
        var seen = new HashSet<TunnelRoute.Step>();
        var survey = TunnelPreview.survey(32, 2, step -> {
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

        var drop = TunnelPreview.survey(5, 0, step -> step.equals(lava) ? Check.NoFloor : Check.MineFeet, step -> false);
        check(drop.obstruction() == Check.NoFloor && drop.advance() == 1 && !drop.diamond(),
            "a drop with no detours is the end of the usable route");

        var atHorizon = new TunnelRoute.Step(TunnelRoute.LOOK_AHEAD, 0);
        var edge = TunnelPreview.survey(32, 2, step -> step.equals(atHorizon) ? Check.Fluid : Check.Clear, step -> false);
        check(edge.obstruction() == null && edge.advance() == TunnelRoute.LOOK_AHEAD
            && edge.marks().stream().noneMatch(mark -> mark.step().forward() > TunnelRoute.LOOK_AHEAD),
            "a detour may rejoin beyond the preview without drawing beyond it or reporting a false obstruction");
        var unlimited = TunnelPreview.survey(0, 2, step -> step.equals(lava) ? Check.Fluid : Check.Clear, step -> false);
        check(unlimited.obstruction() == null && unlimited.advance() == TunnelRoute.LOOK_AHEAD
            && unlimited.marks().stream().anyMatch(mark -> mark.kind() == TunnelPreview.Kind.Detour),
            "unlimited preview shows a bounded route and detours normally");

        var missing = TunnelPreview.survey(0, 2, step -> step.equals(lava) ? Check.Unloaded : Check.Clear, step -> false);
        check(missing.obstruction() == Check.Unloaded && missing.advance() == 1
            && missing.marks().stream().noneMatch(mark -> mark.kind() == TunnelPreview.Kind.Detour),
            "preview waits at a missing chunk instead of suggesting a bypass");
        var missingDetour = TunnelPreview.survey(0, 1, step -> step.equals(lava) ? Check.Fluid
            : step.forward() == 2 && step.side() != 0 ? Check.Unloaded : Check.Clear, step -> false);
        check(missingDetour.obstruction() == Check.Unloaded && missingDetour.advance() == 1,
            "a detour that depends on unloaded terrain reports the missing chunk");
    }

    private static Check inspect(BlockPos feet, Map<BlockPos, Cell> terrain) {
        return TunnelSafety.inspect(feet, pos -> terrain.getOrDefault(pos, Cell.Air));
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
