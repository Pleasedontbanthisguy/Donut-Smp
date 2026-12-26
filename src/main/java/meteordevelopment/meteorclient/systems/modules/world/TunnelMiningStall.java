package meteordevelopment.meteorclient.systems.modules.world;

/** Detects repeated or frozen vanilla mining progress without treating slow progress as a stall. */
final class TunnelMiningStall {
    private final int limit;
    private float best = -1;
    private float previous = -1;
    private int unchanged;
    private int regressions;

    TunnelMiningStall(int limit) { this.limit = Math.max(1, limit); }

    boolean observe(float progress) {
        if (!Float.isFinite(progress) || progress < 0) return false;
        if (progress > best) {
            best = progress;
            unchanged = 0;
            regressions = 0;
        } else {
            if (progress < previous) regressions++;
            // One interrupted attempt can make genuine progress again below the old
            // high-water mark. Repeated regressions still exhaust the stall budget.
            if (regressions == 1 && progress > previous) unchanged = 0;
            else unchanged++;
        }
        previous = progress;
        return unchanged >= limit;
    }

    void clear() {
        best = -1;
        previous = -1;
        unchanged = 0;
        regressions = 0;
    }
}
