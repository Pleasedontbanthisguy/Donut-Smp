/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.render;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class DroppedItemIndexTest {
    private record Drop(int id, UUID uuid, double distance, int count) {
        Drop(int id, int key, double distance, int count) {
            this(id, new UUID(0, key), distance, count);
        }
    }

    private record Sample(List<ESP.DropPoint> points, int stacks, long items) {}

    public static void main(String[] args) {
        lifecycle();
        crowdedScene();
    }

    private static void lifecycle() {
        var drops = new DroppedItemIndex<>(Drop.class, Drop::id);
        var old = new Drop(7, 1, 30, 2);
        var replacement = new Drop(7, 2, 1, 5);
        check(drops.reconciliationDue(1), "the first scan seeds items already in the world");
        drops.reconcile(1, List.of("not a drop", old));
        drops.added(replacement);
        drops.removed(old);
        check(drops.iterator().next() == replacement, "late removal cannot erase a replacement that reused an entity ID");
        drops.removed(replacement);
        check(!drops.iterator().hasNext(), "normal removal immediately drops the reference");

        drops.added(old);
        var iterator = drops.iterator();
        check(iterator.next() == old, "present drops are sampled");
        iterator.remove();
        check(!drops.iterator().hasNext(), "sampling can prune a client-side discard that skipped the removal event");

        check(!drops.reconciliationDue(120) && drops.reconciliationDue(121),
            "a missed notification can be reconciled periodically without walking every entity per sample");
        drops.reconcile(121, List.of(replacement, "unrelated entity"));
        check(drops.iterator().next() == replacement, "resynchronization sees items that were already loaded");
        drops.clear();
        check(!drops.iterator().hasNext() && drops.reconciliationDue(1), "changing worlds clears entities and starts a fresh seed");
    }

    private static void crowdedScene() {
        var drops = new DroppedItemIndex<>(Drop.class, Drop::id);
        var loaded = new ArrayList<>();
        for (int i = 0; i < 4_096; i++) {
            loaded.add(i % 8 == 0 ? new Drop(i, i + 1, 2 + (i * 17 % 532), i % 63 + 1) : i);
        }
        var arrive = new Drop(4_096, 4_097, 1, 12);
        long directVisits = 0, indexedVisits = 0;
        for (int tick = 1; tick <= 240; tick += 3) {
            if (tick == 31) {
                loaded.add(arrive);
                drops.added(arrive);
            }
            if (tick == 61) {
                loaded.remove(arrive);
                drops.removed(arrive);
            }
            if (drops.reconciliationDue(tick)) {
                indexedVisits += loaded.size();
                drops.reconcile(tick, loaded);
            }
            directVisits += loaded.size();
            var baseline = sample(loaded);
            var cached = sample(drops);
            indexedVisits += cached.stacks();
            check(baseline.equals(cached), "indexed and full scans must agree at tick " + tick);
            if (tick == 31) check(cached.points().getFirst().uuid().equals(arrive.uuid()), "the next sample sees a fresh drop");
            if (tick == 61) check(cached.points().stream().noneMatch(p -> p.uuid().equals(arrive.uuid())), "the next sample omits a removed drop");
        }
        check(indexedVisits * 5 < directVisits, "crowded scene should visit fewer than one fifth as many entries");
        System.out.printf("Crowded item ESP scene: %,d entity visits by full scans, %,d with the loaded drop index.%n",
            directVisits, indexedVisits);
    }

    private static Sample sample(Iterable<?> entities) {
        var sampler = new ESP.DropSampler(128, ESP.DropSampling.Balanced);
        for (Object entity : entities) {
            if (!(entity instanceof Drop drop)) continue;
            sampler.countEligible(drop.count());
            if (!sampler.accepts(drop.distance(), drop.uuid())) continue;
            sampler.offer(new ESP.DropPoint(drop.uuid(), drop.id(), "minecraft:diamond", "Diamond", drop.count(),
                0, 60, 0, 0, 60, 0, 1, 61, 1, drop.distance()));
        }
        return new Sample(sampler.points(), sampler.eligible(), sampler.eligibleItems());
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
