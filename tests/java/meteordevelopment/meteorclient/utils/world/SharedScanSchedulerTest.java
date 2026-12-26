/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.utils.world;

import java.util.Random;
import java.util.function.IntUnaryOperator;

public final class SharedScanSchedulerTest {
    public static void main(String[] args) {
        equalAndSingleBudgets();
        unusedBudgetAndLimits();
        rotatingFairness();
        boundedCompletionMatchesUnsharedWork();
        randomizedBurstsRespectLimits();
        failedWorkDoesNotLeakIntoTheNextTick();
    }

    private static void randomizedBurstsRespectLimits() {
        var scheduler = new SharedScanScheduler();
        var random = new Random(2468);
        for (int tick = 0; tick < 2000; tick++) {
            int[] limit = {1 + random.nextInt(8192), 1 + random.nextInt(8192)};
            int[] backlog = {random.nextInt(12000), random.nextInt(12000)};
            int[] processed = {0, 0}, callbacks = {0, 0};
            for (int i = 0; i < 2; i++) {
                int index = i;
                scheduler.offer(SharedScanScheduler.Source.values()[i], limit[i], n -> {
                    int used = Math.min(n, backlog[index] - processed[index]);
                    processed[index] += used;
                    return used;
                }, () -> callbacks[index]++);
            }
            scheduler.runTick();
            int total = processed[0] + processed[1];
            check(processed[0] <= limit[0] && processed[1] <= limit[1]
                    && processed[0] <= backlog[0] && processed[1] <= backlog[1]
                    && total <= Math.max(limit[0], limit[1]), "bursty workloads respect all limits");
            check(total == Math.min(Math.max(limit[0], limit[1]), Math.min(limit[0], backlog[0]) + Math.min(limit[1], backlog[1])),
                "available work never strands usable capacity");
            check(callbacks[0] == 1 && callbacks[1] == 1, "each burst completes its tick exactly once");
        }
    }

    private static void equalAndSingleBudgets() {
        var scheduler = new SharedScanScheduler();
        int[] used = new int[2], finished = new int[2];
        scheduler.offer(SharedScanScheduler.Source.CHUNK_INSIGHTS, 8192, n -> { used[0] += n; return n; }, () -> finished[0]++);
        scheduler.offer(SharedScanScheduler.Source.STORAGE, 8192, n -> { used[1] += n; return n; }, () -> finished[1]++);
        scheduler.runTick();
        check(used[0] == 4096 && used[1] == 4096, "equal backlogs share one limit fairly");
        check(finished[0] == 1 && finished[1] == 1, "each submitted scan finishes once per tick");
        scheduler.offer(SharedScanScheduler.Source.CHUNK_INSIGHTS, 8192, n -> { used[0] += n; return n; }, () -> finished[0]++);
        scheduler.runTick();
        check(used[0] == 12288 && finished[0] == 2 && finished[1] == 1, "a lone scan receives its full original limit");
    }

    private static void unusedBudgetAndLimits() {
        var scheduler = new SharedScanScheduler();
        int[] used = new int[2];
        scheduler.offer(SharedScanScheduler.Source.CHUNK_INSIGHTS, 4096, n -> { int count = Math.min(n, 100); used[0] += count; return count; }, () -> {});
        scheduler.offer(SharedScanScheduler.Source.STORAGE, 8192, n -> { used[1] += n; return n; }, () -> {});
        scheduler.runTick();
        check(used[0] == 100 && used[1] == 8092, "unused work is available to the other scanner");
        used[0] = used[1] = 0;
        scheduler.offer(SharedScanScheduler.Source.CHUNK_INSIGHTS, 65536, n -> { used[0] += n; return n; }, () -> {});
        scheduler.offer(SharedScanScheduler.Source.STORAGE, 8192, n -> { used[1] += n; return n; }, () -> {});
        scheduler.runTick();
        check(used[0] == 57344 && used[1] == 8192, "combined work stays within the larger configured limit");
    }

    private static void rotatingFairness() {
        var scheduler = new SharedScanScheduler();
        int[] used = new int[2];
        for (int tick = 0; tick < 100; tick++) {
            scheduler.offer(SharedScanScheduler.Source.CHUNK_INSIGHTS, 1, n -> { used[0] += n; return n; }, () -> {});
            scheduler.offer(SharedScanScheduler.Source.STORAGE, 1, n -> { used[1] += n; return n; }, () -> {});
            scheduler.runTick();
        }
        check(used[0] == 50 && used[1] == 50, "even the smallest budget cannot starve either scan");
    }

    private static void boundedCompletionMatchesUnsharedWork() {
        var scheduler = new SharedScanScheduler();
        int[] remaining = {9871, 12419}, processed = {0, 0};
        int ticks = 0;
        while ((remaining[0] > 0 || remaining[1] > 0) && ticks++ < 20) {
            for (int i = 0; i < 2; i++) {
                int index = i;
                IntUnaryOperator scan = n -> {
                    int count = Math.min(n, remaining[index]);
                    remaining[index] -= count;
                    processed[index] += count;
                    return count;
                };
                scheduler.offer(SharedScanScheduler.Source.values()[i], 2048, scan, () -> {});
            }
            scheduler.runTick();
        }
        check(remaining[0] == 0 && remaining[1] == 0 && processed[0] == 9871 && processed[1] == 12419,
            "interleaving finishes all work without skipping or duplicating positions");
    }

    private static void failedWorkDoesNotLeakIntoTheNextTick() {
        var scheduler = new SharedScanScheduler();
        scheduler.offer(SharedScanScheduler.Source.CHUNK_INSIGHTS, 5, _ -> { throw new IllegalStateException("test"); }, () -> {});
        try {
            scheduler.runTick();
            throw new AssertionError("failure should propagate");
        } catch (IllegalStateException expected) {
            // The scheduler must discard the failed tick's callbacks.
        }
        int[] used = {0};
        scheduler.offer(SharedScanScheduler.Source.STORAGE, 2, n -> { used[0] += n; return n; }, () -> {});
        scheduler.runTick();
        check(used[0] == 2, "a failed scan does not retain work across ticks");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
