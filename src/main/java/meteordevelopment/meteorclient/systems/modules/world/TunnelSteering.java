package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Bounded turns avoid snapping between walking, head and foot targets. */
final class TunnelSteering {
    static float yawStep(float current, float desired, float maximum) {
        return current + Math.clamp(Mth.wrapDegrees(desired - current), -maximum, maximum);
    }

    static float pitchStep(float current, float desired, float maximum) {
        return Math.clamp(current + Math.clamp(desired - current, -maximum, maximum), -90, 90);
    }

    static boolean yawAligned(float current, float desired, float tolerance) {
        return Math.abs(Mth.wrapDegrees(desired - current)) <= tolerance;
    }

    static Vec3 aimPoint(BlockPos block, Vec3 eye) {
        // Keep the aim close to eye height while remaining safely inside the target block.
        return new Vec3(block.getX() + 0.5, Math.clamp(eye.y, block.getY() + 0.1, block.getY() + 0.9), block.getZ() + 0.5);
    }

    /** Select only the other block of the same tunnel face while a break is unconfirmed. */
    static BlockPos waitingTarget(BlockPos pending, BlockPos destination, TunnelSafety.Check check,
                                  boolean recovering, boolean diamondPause) {
        if (pending == null || destination == null || recovering || diamondPause
            || (!pending.equals(destination) && !pending.equals(destination.above()))) return null;
        BlockPos candidate = switch (check) {
            case MineHead -> destination.above();
            case MineFeet -> destination;
            default -> null;
        };
        return candidate == null || candidate.equals(pending) ? null : candidate;
    }

    private TunnelSteering() {}
}
