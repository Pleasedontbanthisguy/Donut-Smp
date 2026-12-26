/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import net.minecraft.core.BlockPos;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

public final class StorageIndividualBeamsTest {
    public static void main(String[] args) {
        var selection = new StorageIndividualBeams(2);
        var mutable = new BlockPos.MutableBlockPos(2, 0, 0);
        selection.offer(mutable, 4, 12);
        mutable.set(200, 0, 0);
        selection.offer(new BlockPos(-1, 0, 0), 1, 23);
        selection.offer(new BlockPos(1, 0, 0), 1, 34);
        selection.offer(new BlockPos(0, 0, 0), Double.NaN, 45);
        var beams = selection.nearest();
        check(beams.size() == 2 && beams.get(0).pos().getX() == -1 && beams.get(1).pos().getX() == 1,
            "the closest positions win, with stable ties");
        check(beams.get(0).color() == 23, "colors follow their selected positions");
        selection.clear();
        selection.offer(mutable.set(2, 0, 0), 4, 12);
        mutable.set(100, 0, 0);
        check(selection.nearest().equals(List.of(new StorageIndividualBeams.Beam(new BlockPos(2, 0, 0), 4, 12))),
            "a single position is kept as an immutable snapshot");
        selection.clear();
        selection.offer(new BlockPos(0, 0, 0), Double.POSITIVE_INFINITY, 1);
        selection.offer(new BlockPos(0, 0, 0), -1, 1);
        check(selection.nearest().isEmpty(), "invalid distances are ignored");

        selection.beginFrame(3, 10);
        selection.offer(new BlockPos(1, 0, 0), 99.99, 1);
        selection.offer(new BlockPos(2, 0, 0), 100, 2);
        selection.offer(new BlockPos(3, 0, 0), 101, 3);
        check(selection.nearest().stream().map(beam -> beam.pos().getX()).toList().equals(List.of(2, 3)),
            "minimum distance includes the boundary and excludes nearer blocks");
        selection.beginFrame(1, 0);
        selection.offer(new BlockPos(4, 0, 0), 1, 4);
        selection.offer(new BlockPos(5, 0, 0), 2, 5);
        check(selection.nearest().stream().map(beam -> beam.pos().getX()).toList().equals(List.of(4)),
            "changing settings clears the prior frame and applies the new limit");

        selection.beginFrame(2, 0);
        selection.offer(new BlockPos(1, 0, 0), 1, 1, false);
        selection.offer(new BlockPos(2, 0, 0), 4, 2, false);
        selection.offer(new BlockPos(10, 0, 0), 100, 3, true);
        check(selection.nearest().stream().map(beam -> beam.pos().getX()).toList().equals(List.of(10, 1)),
            "on-screen storage comes first and unused slots retain nearby off-screen storage");
        selection.offer(new BlockPos(8, 0, 0), 64, 4, true);
        selection.offer(new BlockPos(9, 0, 0), 81, 5, false);
        check(selection.nearest().stream().map(beam -> beam.pos().getX()).toList().equals(List.of(8, 10)),
            "preferred storage replaces off-screen entries even when farther away");
        selection.beginFrame(1, 10);
        selection.offer(new BlockPos(1, 0, 0), 1, 1, true);
        selection.offer(new BlockPos(10, 0, 0), 100, 2, false);
        check(selection.nearest().getFirst().pos().getX() == 10, "minimum distance applies to preferred entries");

        randomizedReference();
        randomizedPriorityReference();
    }

    private record Offered(StorageIndividualBeams.Beam beam, boolean preferred) {}

    private static void randomizedPriorityReference() {
        Random random = new Random(20261220);
        Comparator<Offered> order = Comparator.comparing(Offered::preferred).reversed()
            .thenComparingDouble(entry -> entry.beam().distanceSquared())
            .thenComparingInt(entry -> entry.beam().pos().getX())
            .thenComparingInt(entry -> entry.beam().pos().getY())
            .thenComparingInt(entry -> entry.beam().pos().getZ());
        var selection = new StorageIndividualBeams(16);
        for (int run = 0; run < 100; run++) {
            int limit = 1 + random.nextInt(64), minimum = random.nextInt(20);
            selection.beginFrame(limit, minimum);
            var all = new ArrayList<Offered>();
            for (int i = 0; i < 250; i++) {
                var pos = new BlockPos(i - 125, random.nextInt(5), random.nextInt(7));
                double distance = random.nextInt(1500);
                boolean preferred = random.nextBoolean();
                int color = random.nextInt();
                selection.offer(pos, distance, color, preferred);
                if (distance >= (double) minimum * minimum) all.add(new Offered(new StorageIndividualBeams.Beam(pos, distance, color), preferred));
            }
            var expected = all.stream().sorted(order).limit(limit).map(Offered::beam).toList();
            check(selection.nearest().equals(expected), "priority selection agrees with a full sort");
        }
    }

    private static void randomizedReference() {
        Random random = new Random(20261219);
        var selection = new StorageIndividualBeams(16);
        Comparator<StorageIndividualBeams.Beam> order = Comparator.comparingDouble(StorageIndividualBeams.Beam::distanceSquared)
            .thenComparingInt(beam -> beam.pos().getX()).thenComparingInt(beam -> beam.pos().getY())
            .thenComparingInt(beam -> beam.pos().getZ());
        for (int run = 0; run < 100; run++) {
            int limit = 1 + random.nextInt(64), minimum = random.nextInt(30);
            selection.beginFrame(limit, minimum);
            var all = new ArrayList<StorageIndividualBeams.Beam>();
            for (int i = 0; i < 250; i++) {
                var pos = new BlockPos(i - 125, random.nextInt(5), random.nextInt(7));
                double distance = random.nextInt(3000);
                int color = random.nextInt();
                selection.offer(pos, distance, color);
                if (distance >= (double) minimum * minimum) all.add(new StorageIndividualBeams.Beam(pos, distance, color));
            }
            var expected = all.stream().sorted(order).limit(limit).toList();
            check(selection.nearest().equals(expected), "bounded selection agrees with a full sort");
        }
    }

    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
