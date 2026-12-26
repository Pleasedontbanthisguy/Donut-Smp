/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.world;

import java.util.ArrayList;
import java.util.Objects;
import java.util.Random;

public final class CameraChunkQueueTest {
    private record Chunk(int key, int x, int generation) {}

    public static void main(String[] args) {
        priorityAndFairness();
        replacementAndUnload();
        randomizedReference();
    }

    private static void priorityAndFairness() {
        var queue = new CameraChunkQueue<Integer, Chunk>();
        add(queue, 1, 100, 0); add(queue, 2, 1, 0); add(queue, 3, -1, 0);
        add(queue, 4, 2, 0); add(queue, 5, 3, 0);
        check(poll(queue, true, 0).key() == 2, "nearest first, with FIFO tie breaking");
        check(poll(queue, true, 0).key() == 3, "second nearest follows");
        check(poll(queue, true, 0).key() == 4, "third nearest follows");
        check(poll(queue, true, 0).key() == 1, "oldest scan progresses after three priority picks");
        check(poll(queue, true, 0).key() == 5, "remaining item is retained");
        check(poll(queue, true, 0) == null, "empty queue is safe");

        add(queue, 1, 0, 0); add(queue, 2, 100, 0);
        check(poll(queue, true, 100).key() == 2, "moving camera changes selection");
        add(queue, 3, 100, 0);
        check(poll(queue, false, 100).key() == 1, "disabled mode preserves FIFO");
        check(poll(queue, true, 100).key() == 3, "priority resumes after FIFO");
    }

    private static void replacementAndUnload() {
        var queue = new CameraChunkQueue<Integer, Chunk>();
        Chunk old = add(queue, 1, 0, 0);
        add(queue, 2, 1, 0);
        Chunk replacement = add(queue, 1, 2, 1);
        check(queue.size() == 2, "replacement does not leave stale work");
        queue.remove(1, old);
        check(queue.size() == 2, "a stale unload cannot remove a replacement");
        check(poll(queue, false, 0).key() == 2, "replacement moves behind older work");
        check(poll(queue, false, 0).equals(replacement), "replacement is returned once");
        Chunk unloaded = add(queue, 3, 0, 0);
        queue.remove(3, unloaded);
        check(queue.size() == 0 && poll(queue, true, 0) == null, "unloaded work is removed");
        add(queue, 4, 10, 0); add(queue, 5, 0, 0);
        poll(queue, true, 0);
        queue.clear();
        add(queue, 6, 10, 0); add(queue, 7, 0, 0);
        check(poll(queue, true, 0).key() == 7, "clear resets queue and priority state");
    }

    private static void randomizedReference() {
        var queue = new CameraChunkQueue<Integer, Chunk>();
        var reference = new ArrayList<Chunk>();
        var random = new Random(21987);
        int streak = 0;
        for (int i = 0; i < 20_000; i++) {
            int key = random.nextInt(60), action = random.nextInt(10);
            if (action < 5) {
                Chunk chunk = new Chunk(key, random.nextInt(101) - 50, i);
                reference.removeIf(old -> old.key() == key);
                reference.add(chunk);
                queue.add(key, chunk);
            } else if (action < 7) {
                Chunk candidate = reference.stream().filter(chunk -> chunk.key() == key).findFirst().orElse(null);
                if (candidate != null && action == 6) candidate = new Chunk(key, candidate.x(), -1);
                queue.remove(key, candidate);
                reference.remove(candidate);
            } else if (action == 7) {
                queue.clear(); reference.clear(); streak = 0;
            } else {
                boolean priority = random.nextBoolean();
                int camera = random.nextInt(101) - 50;
                Chunk expected = null;
                if (reference.isEmpty()) streak = 0;
                else if (!priority || streak >= 3) { streak = 0; expected = reference.removeFirst(); }
                else {
                    streak++;
                    int index = 0;
                    double best = Double.POSITIVE_INFINITY;
                    for (int j = 0; j < reference.size(); j++) {
                        double dx = (double) reference.get(j).x() - camera;
                        if (dx * dx < best) { index = j; best = dx * dx; }
                    }
                    expected = reference.remove(index);
                }
                check(Objects.equals(poll(queue, priority, camera), expected), "randomized selection at step " + i);
            }
            check(queue.size() == reference.size(), "randomized queue size at step " + i);
        }
    }

    private static Chunk add(CameraChunkQueue<Integer, Chunk> queue, int key, int x, int generation) {
        Chunk chunk = new Chunk(key, x, generation);
        queue.add(key, chunk);
        return chunk;
    }

    private static Chunk poll(CameraChunkQueue<Integer, Chunk> queue, boolean enabled, int cameraX) {
        return queue.poll(enabled, chunk -> {
            double dx = (double) chunk.x() - cameraX;
            return dx * dx;
        });
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
