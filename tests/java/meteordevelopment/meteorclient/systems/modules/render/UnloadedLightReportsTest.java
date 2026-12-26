/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.world.level.chunk.DataLayer;

import java.util.BitSet;
import java.util.ArrayList;
import java.util.List;

public final class UnloadedLightReportsTest {
    public static void main(String[] args) {
        byte[] light = new byte[2048];
        light[0] = (byte) 0xf3;
        light[17] = 0x10;
        byte[] dark = new byte[2048];
        BitSet dataMask = bits(1, 3);
        BitSet emptyMask = bits(0, 2, 3);
        var result = UnloadedLightReports.decode(dataMask, emptyMask, List.of(light, dark), -5, 5, 20);
        check(result.sectionsUsed() == 4, "all reported sections count toward the budget");
        check(result.sections().equals(List.of(
            new UnloadedLightReports.Section(-5, 0, 0),
            new UnloadedLightReports.Section(-4, 3, 15),
            new UnloadedLightReports.Section(-3, 0, 0),
            new UnloadedLightReports.Section(-2, 0, 0))), "mask order, negative Y, empty and data precedence");
        DataLayer vanilla = new DataLayer(light);
        int lit = 0, maximum = 0;
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int value = vanilla.get(x, y, z);
            if (value != 0) lit++;
            maximum = Math.max(maximum, value);
        }
        check(result.sections().get(1).litCells() == lit && result.sections().get(1).maximum() == maximum,
            "summary agrees with Minecraft's DataLayer decoding");
        var capped = UnloadedLightReports.decode(dataMask, emptyMask, List.of(light, dark), -5, 5, 2);
        check(capped.sectionsUsed() == 2 && capped.sections().size() == 2, "section budget stops further work");
        check(UnloadedLightReports.decode(dataMask, emptyMask, List.of(light, dark), -5, 5, 0).sections().isEmpty(),
            "zero budget does no work");
        var invalid = UnloadedLightReports.decode(bits(0, 1, 3), bits(), List.of(new byte[2], light), 7, 3, 10);
        check(invalid.sections().equals(List.of(new UnloadedLightReports.Section(8, 3, 15))),
            "invalid payload consumes its own array without shifting later data; out-of-range bit ignored");
        var missing = UnloadedLightReports.decode(bits(0, 1), bits(), List.of(light), 0, 3, 10);
        check(missing.sections().equals(List.of(new UnloadedLightReports.Section(0, 3, 15))),
            "truncated payload cannot create a false report");
        check(UnloadedLightReports.decode(bits(), bits(2), List.of(), -4, 2, 10).sections().isEmpty(),
            "ignore sections outside the light engine range");
        testPendingQueue();
        testBurstAndBudgets();
    }

    private static void testPendingQueue() {
        var queue = new UnloadedLightReports.PendingQueue(2);
        var reports = new ArrayList<UnloadedLightReports.Report>();
        byte[] light = new byte[2048];
        light[0] = (byte) 0xf3;
        queue.offer(-2, 3, bits(0), bits(), List.of(light), -4, 1, 10, 10);
        light[0] = 0; // The deferred sample must not depend on a mutable packet array.
        queue.offer(4, 5, bits(), bits(0), List.of(), 7, 1, 10, 11);
        check(queue.drain(1, 12, 100, reports::add) == 1 && queue.size() == 1,
            "draining respects the budget and leaves the rest queued");
        check(reports.getFirst().equals(new UnloadedLightReports.Report(
            new UnloadedLightReports.Position(-2, -4, 3), 2, 15, 10)),
            "the queue retains the received array, coordinates and timestamp");
        queue.drain(10, 12, 100, reports::add);
        check(reports.getLast().litCells() == 0 && reports.getLast().receivedAt() == 11,
            "empty sections remain explicit clearing reports");

        queue.offer(0, 0, bits(0), bits(), List.of(new byte[2048]), 0, 1, 10, 20);
        queue.offer(1, 0, bits(0), bits(), List.of(new byte[2048]), 0, 1, 10, 21);
        byte[] replacement = new byte[2048];
        replacement[0] = 7;
        queue.offer(0, 0, bits(0), bits(0), List.of(replacement), 0, 1, 10, 22);
        reports.clear();
        queue.drain(10, 23, 100, reports::add);
        check(reports.size() == 2 && reports.getFirst().position().chunkX() == 1
            && reports.getLast().position().chunkX() == 0 && reports.getLast().maximum() == 7,
            "a newer same-section report replaces the older one and follows earlier reports");

        queue.offer(0, 0, bits(0), bits(), List.of(replacement), 0, 1, 10, 24);
        queue.offer(0, 0, bits(), bits(0), List.of(), 0, 1, 10, 25);
        reports.clear();
        queue.drain(1, 26, 100, reports::add);
        check(reports.size() == 1 && reports.getFirst().litCells() == 0 && reports.getFirst().receivedAt() == 25,
            "a newer empty report supersedes an unprocessed lit section");

        queue.offer(0, 0, bits(), bits(0), List.of(), 0, 1, 10, 30);
        queue.offer(1, 0, bits(), bits(0), List.of(), 0, 1, 10, 31);
        queue.offer(2, 0, bits(), bits(0), List.of(), 0, 1, 10, 32);
        reports.clear();
        queue.drain(10, 33, 100, reports::add);
        check(reports.size() == 2 && reports.getFirst().position().chunkX() == 1,
            "capacity evicts the oldest queued section");
        queue.offer(0, 0, bits(), bits(0), List.of(), 0, 1, 10, 40);
        reports.clear();
        check(queue.drain(1, 50, 10, reports::add) == 1 && reports.isEmpty(),
            "expired queued reports consume work without creating fresh markers");
        queue.offer(0, 0, bits(), bits(0), List.of(), 0, 1, 10, 50);
        queue.clear();
        check(queue.size() == 0, "clearing drops pending world observations");
    }

    private static void testBurstAndBudgets() {
        var queue = new UnloadedLightReports.PendingQueue(256);
        var mask = new BitSet();
        mask.set(0, 130);
        var arrays = new ArrayList<byte[]>();
        for (int i = 0; i < 130; i++) {
            byte[] data = new byte[2048];
            if (i == 129) data[0] = 5;
            arrays.add(data);
        }
        check(queue.offer(2, 3, mask, bits(), arrays, -5, 130, 256, 1) == 130,
            "a burst within the offer budget is retained");
        var reports = new ArrayList<UnloadedLightReports.Report>();
        check(queue.drain(128, 2, 100, reports::add) == 128 && queue.size() == 2,
            "sections past a single tick's budget are deferred");
        queue.drain(128, 3, 100, reports::add);
        check(reports.size() == 130 && reports.getLast().position().sectionY() == 124
            && reports.getLast().maximum() == 5, "the deferred final section is decoded correctly");
        check(queue.offer(0, 0, mask, bits(), arrays, 0, 130, 3, 4) == 3 && queue.size() == 3,
            "offer work is bounded during excessive packet bursts");
        queue.clear();
        check(queue.offer(0, 0, bits(0, 1), bits(), List.of(new byte[2], new byte[2048]), 0, 2, 5, 5) == 2
            && queue.size() == 1, "invalid sections consume budget without shifting valid data");
    }

    private static BitSet bits(int... values) {
        BitSet bits = new BitSet();
        for (int value : values) bits.set(value);
        return bits;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
