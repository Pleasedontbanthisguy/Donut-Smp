package meteordevelopment.meteorclient.systems.modules.world;

public final class TunnelMiningStallTest {
    public static void main(String[] args) {
        var stall = new TunnelMiningStall(3);
        for (int i = 0; i < 100; i++) check(!stall.observe(i / 1000f), "slow progress is still progress");
        check(!stall.observe(0) && !stall.observe(0), "a progress reset is not an immediate stall");
        check(stall.observe(0), "repeated resets eventually count as a stall");
        stall.clear();
        check(!stall.observe(0.8f) && !stall.observe(0), "a reset has a grace period");
        for (int i = 1; i <= 7; i++) {
            check(!stall.observe(i / 10f), "renewed progress below the previous high must not stall");
        }
        check(!stall.observe(0.9f), "a new high must reset the regression count");
        check(!stall.observe(0), "a later independent reset gets its own grace period");
        check(!stall.observe(0.1f), "the new attempt is making progress");
        check(!stall.observe(0), "a second regression starts exhausting the stall budget");
        check(!stall.observe(0.1f), "repeated regressions still have a bounded grace period");
        check(stall.observe(0.2f), "repeated regressions must not loop forever");
        stall.clear();
        check(!stall.observe(0.2f) && !stall.observe(0.2f) && !stall.observe(0.2f), "a frozen target has a grace period");
        check(stall.observe(0.2f), "frozen mining reaches the limit");
        stall.clear();
        check(!stall.observe(Float.NaN) && !stall.observe(Float.POSITIVE_INFINITY) && !stall.observe(-1), "invalid readings are ignored");
        check(!stall.observe(0), "a new target starts with a fresh timer");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
