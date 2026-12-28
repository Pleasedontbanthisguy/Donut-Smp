package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

import java.util.function.Function;
import java.util.function.Predicate;

final class TunnelSafety {
    enum Cell { Air, Solid, Mineable, Diamond, Falling, Fluid, Hazard, Blocked, Unloaded, Unknown }
    enum Check {
        Clear, MineHead, MineFeet, NoFloor, FallingBlocks, Fluid, Obstructed, Unloaded, Unknown;

        private final Inspection noMissingBlock = new Inspection(this, null);

        boolean usable() { return this == Clear || this == MineHead || this == MineFeet; }

        Inspection at(BlockPos source) {
            return this == Unloaded ? new Inspection(this, source) : noMissingBlock;
        }
    }

    record Inspection(Check check, @Nullable BlockPos missingBlock) {}
    private static final Direction[] SIDES = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    /** The client ground flag can lag after a teleport; accept only contact with a full block while not rising or falling quickly. */
    static boolean supportedAtFloor(double footY, double verticalVelocity, boolean fullFloor) {
        return fullFloor && Double.isFinite(footY) && Double.isFinite(verticalVelocity)
            && footY - Math.floor(footY) <= 0.001
            && verticalVelocity <= 0 && verticalVelocity >= -0.08;
    }

    static Check inspect(BlockPos feet, Function<BlockPos, Cell> read) {
        return inspectDetails(feet, read).check();
    }

    static Inspection inspectDetails(BlockPos feet, Function<BlockPos, Cell> read) {
        BlockPos below = feet.below();
        Cell floor = read.apply(below);
        Check unsafe = hazard(floor);
        if (unsafe != null) return unsafe.at(below);
        if (floor != Cell.Solid && !mineable(floor)) return Check.NoFloor.noMissingBlock;

        BlockPos head = feet.above(), roof = head.above();
        Cell body = read.apply(feet), upper = read.apply(head);
        if ((unsafe = hazard(body)) != null) return unsafe.at(feet);
        if ((unsafe = hazard(upper)) != null) return unsafe.at(head);
        if ((unsafe = hazard(read.apply(roof))) != null) return unsafe.at(roof);
        if (!passable(body) || !passable(upper)) return Check.Obstructed.noMissingBlock;
        for (Direction side : SIDES) {
            BlockPos edge = feet.relative(side);
            unsafe = adjacent(read.apply(edge));
            if (unsafe != null) return unsafe.at(edge);
            BlockPos upperEdge = head.relative(side);
            unsafe = adjacent(read.apply(upperEdge));
            if (unsafe != null) return unsafe.at(upperEdge);
        }
        if (mineable(upper)) return Check.MineHead.noMissingBlock;
        if (mineable(body)) return Check.MineFeet.noMissingBlock;
        return Check.Clear.noMissingBlock;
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
