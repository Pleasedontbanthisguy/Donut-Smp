package meteordevelopment.meteorclient.systems.modules.world;

import net.minecraft.core.BlockPos;

import static meteordevelopment.meteorclient.systems.modules.world.TunnelBreakConfirmation.Result;

public final class TunnelBreakConfirmationTest {
    public static void main(String[] args) {
        var tracker = new TunnelBreakConfirmation(3);
        var ore = new BlockPos(-17, 64, -3);
        tracker.begin(ore);
        check(tracker.tick(false) == Result.Mining, "an intact face can continue vanilla mining");
        tracker.observe(ore.east(), true);
        check(tracker.tick(true) == Result.Waiting, "prediction and nearby air reports do not confirm the break");
        tracker.begin(ore);
        check(tracker.tick(true) == Result.Waiting, "reselecting the same block keeps the original timeout");
        tracker.observe(ore, true);
        check(tracker.tick(true) == Result.Confirmed, "the matching server air report permits movement");

        tracker.begin(ore.above());
        check(tracker.tick(true) == Result.Waiting, "confirmation from the old target does not carry over");
        tracker.observe(ore.above(), false);
        check(tracker.tick(true) == Result.Waiting, "a solid update may precede the final break response");
        check(tracker.tick(true) == Result.Rejected, "a solid response with no later air update is rejected at the deadline");

        tracker.clear();
        tracker.begin(ore);
        tracker.predictedAir();
        check(tracker.tick(false) == Result.Waiting, "a restored predicted block never permits movement");
        tracker.observe(ore, false);
        tracker.observe(ore, true);
        check(tracker.tick(true) == Result.Confirmed, "an earlier solid response can be followed by confirmed air");

        tracker.clear();
        tracker.begin(ore);
        tracker.predictedAir();
        tracker.observe(ore, true);
        tracker.observe(ore, false);
        check(tracker.tick(true) == Result.Rejected, "a correction after server-confirmed air stops the tunnel");

        tracker.clear();
        tracker.begin(ore);
        check(tracker.tick(true) == Result.Waiting && tracker.tick(true) == Result.Waiting
            && tracker.tick(true) == Result.TimedOut, "prediction without confirmation waits only for the configured time");

        tracker.clear();
        tracker.begin(ore);
        tracker.predictedAir();
        check(tracker.tick(false) == Result.Waiting && tracker.tick(false) == Result.Waiting,
            "a locally restored block still waits for a delayed server update");
        check(tracker.tick(false) == Result.Restored,
            "a restored prediction without a separate block report can enter recovery");

        tracker.clear();
        tracker.begin(ore);
        tracker.predictedAir();
        check(tracker.tick(false) == Result.Waiting, "do not treat an early restoration as rejection");
        tracker.observe(ore, true);
        check(tracker.tick(true) == Result.Confirmed, "a later server air report still confirms the break");

        tracker.clear();
        tracker.setTimeout(100);
        tracker.begin(ore);
        for (int i = 0; i < 80; i++) check(tracker.tick(true) == Result.Waiting, "a slow server must not time out at the old three-second limit");
        tracker.observe(ore, true);
        check(tracker.tick(true) == Result.Confirmed, "a delayed matching server report still permits movement");

        tracker.clear();
        tracker.setTimeout(100);
        tracker.begin(ore);
        check(tracker.tick(true) == Result.Waiting, "prediction alone is not confirmation");
        tracker.observe(ore, false);
        for (int i = 0; i < 98; i++) check(tracker.tick(true) == Result.Waiting, "a longer timeout still waits for confirmation");
        check(tracker.tick(true) == Result.Rejected, "a longer timeout must still stop on an uncorrected solid response");

        tracker.clear();
        tracker.begin(ore);
        tracker.predictedAir();
        for (int i = 0; i < 19; i++) check(tracker.tick(false) == Result.Waiting, "allow time for a delayed server update");
        check(tracker.tick(false) == Result.Restored, "a block that stays restored can enter bounded recovery early");

        tracker.clear();
        tracker.begin(ore);
        tracker.predictedAir();
        for (int i = 0; i < 15; i++) check(tracker.tick(false) == Result.Waiting, "a short restoration must wait");
        check(tracker.tick(true) == Result.Waiting, "unconfirmed predicted air must never allow movement");
        for (int i = 0; i < 19; i++) check(tracker.tick(false) == Result.Waiting, "a new restoration gets a fresh grace period");
        tracker.observe(ore, true);
        check(tracker.tick(true) == Result.Confirmed, "server air during the grace period still confirms normally");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
