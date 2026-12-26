package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;

/** One optional alternate break and one retry. Multiplayer still requires server confirmation. */
final class TunnelBreakRecovery {
    enum Stage { Idle, Alternate, Retry }

    private Stage stage = Stage.Idle;
    private BlockPos original, alternate, alternateColumn;
    private boolean originalAir;

    boolean active() { return stage != Stage.Idle; }
    boolean alternatePending() { return stage == Stage.Alternate; }
    BlockPos original() { return original; }
    BlockPos alternate() { return alternate; }
    BlockPos alternateColumn() { return alternateColumn; }
    boolean originalAir() { return originalAir; }

    boolean begin(BlockPos original, BlockPos alternate, BlockPos alternateColumn) {
        if (active() || original == null || alternate == null || alternateColumn == null || original.equals(alternate)) return false;
        this.original = original.immutable();
        this.alternate = alternate.immutable();
        this.alternateColumn = alternateColumn.immutable();
        originalAir = false;
        stage = Stage.Alternate;
        return true;
    }

    boolean beginRetry(BlockPos original) {
        if (active() || original == null) return false;
        this.original = original.immutable();
        stage = Stage.Retry;
        return true;
    }

    void observe(BlockPos pos, boolean air) {
        if (active() && original.equals(pos)) originalAir = air;
    }

    void confirmed(BlockPos pos) {
        if (stage == Stage.Alternate && alternate.equals(pos)) stage = Stage.Retry;
        else if (stage == Stage.Retry && original.equals(pos)) clear();
    }

    void clear() {
        stage = Stage.Idle;
        original = alternate = alternateColumn = null;
        originalAir = false;
    }
}
