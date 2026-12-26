package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;

public final class TunnelBreakRecoveryTest {
    public static void main(String[] args) {
        var recovery = new TunnelBreakRecovery();
        var original = new BlockPos(0, 65, 1);
        var alternate = new BlockPos(0, 64, 1);
        check(!recovery.begin(original, original, alternate), "the alternate must differ from the failed block");
        check(recovery.begin(original, alternate, alternate), "one recovery can start");
        check(!recovery.begin(original, original.east(), alternate), "another failure cannot restart recovery");
        recovery.observe(original.east(), true);
        check(!recovery.originalAir(), "unrelated updates do not confirm the failed block");
        recovery.observe(original, true);
        check(recovery.originalAir(), "a later server air update is remembered during recovery");
        recovery.observe(original, false);
        check(!recovery.originalAir(), "a newer solid correction replaces the air report");
        recovery.confirmed(original);
        check(recovery.alternatePending(), "the alternate must be confirmed before retrying");
        recovery.confirmed(alternate);
        check(recovery.active() && !recovery.alternatePending(), "confirmation advances to one original retry");
        check(!recovery.begin(original, original.east(), alternate), "a retry cannot start another recovery");
        recovery.confirmed(original);
        check(!recovery.active(), "only the confirmed original completes recovery");
        check(recovery.begin(original, alternate, alternate), "a later independent failure can recover");
        recovery.clear();
        check(recovery.beginRetry(original), "an isolated stalled block can restart without an alternate");
        check(!recovery.alternatePending() && recovery.original().equals(original), "the retry uses the original target");
        check(!recovery.beginRetry(original) && !recovery.begin(original, alternate, alternate),
            "a failed restart cannot loop or start an alternate");
        recovery.confirmed(alternate);
        check(recovery.active(), "an unrelated confirmation cannot consume the retry");
        recovery.confirmed(original);
        check(recovery.beginRetry(alternate), "a later block has its own retry");
        recovery.clear();
        check(!recovery.active() && recovery.original() == null && !recovery.originalAir(), "cleanup removes all state");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
