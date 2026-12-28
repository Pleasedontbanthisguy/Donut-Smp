package meteordevelopment.meteorclient.systems.modules.world;

import static meteordevelopment.meteorclient.systems.modules.world.TunnelSafety.Check;

final class TunnelCost {
    private static final int WALK_TICKS = 16;
    private static final int MINE_OVERHEAD = 5;
    private static final int MAX_ESTIMATED_BREAK_TICKS = 1200;

    enum Heading {
        Forward(0), Right(1), Back(2), Left(3);

        final int quarterTurns;

        Heading(int quarterTurns) {
            this.quarterTurns = quarterTurns;
        }

        static Heading between(TunnelRoute.Step from, TunnelRoute.Step to) {
            if (from.forward() != to.forward()) return Forward;
            return to.side() > from.side() ? Right : Left;
        }
    }

    enum Preference { Fastest, Shortest }

    record Column(Check check, int blocksToMine, int digTicks) {}

    record Model(Preference preference, int turnDegreesPerTick) {
        int estimatedTicks(Heading before, Heading after, Column column) {
            int delta = Math.abs(after.quarterTurns - before.quarterTurns);
            int degrees = 90 * Math.min(delta, 4 - delta);
            int speed = Math.max(1, turnDegreesPerTick);
            int turn = (degrees + speed - 1) / speed;
            return WALK_TICKS + turn + column.digTicks();
        }

        int score(Heading before, Heading after, Column column) {
            return preference == Preference.Shortest ? 1 : estimatedTicks(before, after, column);
        }
    }

    static int breakTicks(float progress, boolean creative) {
        if (creative) return 1 + MINE_OVERHEAD;
        if (progress == Float.POSITIVE_INFINITY) return 1 + MINE_OVERHEAD; // Zero hardness.
        if (!Float.isFinite(progress) || progress <= 0) return MAX_ESTIMATED_BREAK_TICKS + MINE_OVERHEAD;
        return (int) Math.min(MAX_ESTIMATED_BREAK_TICKS, Math.max(1, Math.ceil(1.0 / progress))) + MINE_OVERHEAD;
    }

    private TunnelCost() {}
}
