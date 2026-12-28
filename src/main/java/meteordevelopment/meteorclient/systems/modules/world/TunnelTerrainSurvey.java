package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToIntFunction;

import static meteordevelopment.meteorclient.systems.modules.world.TunnelSafety.Cell;

/** Shares overlapping safety samples for one search or preview. Movement and mining still use live reads. */
final class TunnelTerrainSurvey {
    private final Map<BlockPos, Cell> cells = new HashMap<>();
    private final Function<BlockPos, Cell> read;
    private final ToIntFunction<BlockPos> breakTicks;

    TunnelTerrainSurvey(Function<BlockPos, Cell> read, ToIntFunction<BlockPos> breakTicks) {
        this.read = read;
        this.breakTicks = breakTicks;
    }

    TunnelCost.Column column(BlockPos feet) {
        var check = TunnelSafety.inspect(feet, this::cell);
        if (!check.usable() || check == TunnelSafety.Check.Clear) return new TunnelCost.Column(check, 0, 0);

        BlockPos head = feet.above();
        boolean digFeet = cell(feet) != Cell.Air;
        boolean digHead = cell(head) != Cell.Air;
        int ticks = (digHead ? breakTicks.applyAsInt(head) : 0) + (digFeet ? breakTicks.applyAsInt(feet) : 0);
        return new TunnelCost.Column(check, (digFeet ? 1 : 0) + (digHead ? 1 : 0), ticks);
    }

    @Nullable BlockPos missingBlock(BlockPos feet) {
        return TunnelSafety.inspectDetails(feet, this::cell).missingBlock();
    }

    private Cell cell(BlockPos pos) {
        return cells.computeIfAbsent(pos, read);
    }
}
