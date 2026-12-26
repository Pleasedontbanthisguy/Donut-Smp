package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.function.Function;
import java.util.function.Predicate;

final class TunnelSafety {
    enum Cell { Air, Solid, Mineable, Diamond, Falling, Fluid, Hazard, Blocked, Unloaded, Unknown }
    enum Check {
        Clear, MineHead, MineFeet, NoFloor, FallingBlocks, Fluid, Obstructed, Unloaded, Unknown;

        boolean usable() { return this == Clear || this == MineHead || this == MineFeet; }
    }
    private static final Direction[] SIDES = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    /** The client ground flag can lag after a teleport; accept only contact with a full block while not rising or falling quickly. */
    static boolean supportedAtFloor(double footY, double verticalVelocity, boolean fullFloor) {
        return fullFloor && Double.isFinite(footY) && Double.isFinite(verticalVelocity)
            && footY - Math.floor(footY) <= 0.001
            && verticalVelocity <= 0 && verticalVelocity >= -0.08;
    }

    static Check inspect(BlockPos feet, Function<BlockPos, Cell> read) {
        Cell floor = read.apply(feet.below());
        Check unsafe = hazard(floor);
        if (unsafe != null) return unsafe;
        if (floor != Cell.Solid && !mineable(floor)) return Check.NoFloor;

        BlockPos head = feet.above();
        Cell body = read.apply(feet), upper = read.apply(head), roof = read.apply(head.above());
        if ((unsafe = hazard(body)) != null || (unsafe = hazard(upper)) != null || (unsafe = hazard(roof)) != null)
            return unsafe;
        if (!passable(body) || !passable(upper)) return Check.Obstructed;
        for (Direction side : SIDES) {
            unsafe = adjacent(read.apply(feet.relative(side)));
            if (unsafe != null) return unsafe;
            unsafe = adjacent(read.apply(head.relative(side)));
            if (unsafe != null) return unsafe;
        }
        if (mineable(upper)) return Check.MineHead;
        if (mineable(body)) return Check.MineFeet;
        return Check.Clear;
    }

    static BlockPos visibleDiamond(BlockPos feet, Function<BlockPos, Cell> read, Predicate<BlockPos> visible) {
        if (read.apply(feet) == Cell.Diamond && visible.test(feet)) return feet;
        BlockPos head = feet.above();
        return read.apply(head) == Cell.Diamond && visible.test(head) ? head : null;
    }

    private static boolean passable(Cell cell) {
        return cell == Cell.Air || mineable(cell);
    }

    private static boolean mineable(Cell cell) { return cell == Cell.Mineable || cell == Cell.Diamond; }

    private static Check hazard(Cell cell) {
        return switch (cell) {
            case Unloaded -> Check.Unloaded;
            case Unknown -> Check.Unknown;
            case Fluid -> Check.Fluid;
            case Falling -> Check.FallingBlocks;
            case Hazard -> Check.Obstructed;
            default -> null;
        };
    }

    private static Check adjacent(Cell cell) {
        return switch (cell) {
            case Unloaded -> Check.Unloaded;
            case Unknown -> Check.Unknown;
            case Fluid -> Check.Fluid;
            default -> null;
        };
    }

    private TunnelSafety() {}
}
