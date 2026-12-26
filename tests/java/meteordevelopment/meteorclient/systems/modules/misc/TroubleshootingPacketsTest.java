/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.misc;

import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

public final class TroubleshootingPacketsTest {
    public static void main(String[] args) throws InterruptedException {
        separatesDirectionsAndSorts();
        capsDistinctTypes();
        snapshotsAndClear();
        concurrentUpdates();
        boundedSelectedTimeline();
    }

    private static void separatesDirectionsAndSorts() {
        var packets = new TroubleshootingPackets();
        packets.record(TroubleshootingPackets.Direction.Incoming, String.class);
        packets.record(TroubleshootingPackets.Direction.Incoming, Integer.class);
        packets.record(TroubleshootingPackets.Direction.Incoming, Integer.class);
        packets.record(TroubleshootingPackets.Direction.OutgoingAttempt, String.class);
        var incoming = packets.snapshot(TroubleshootingPackets.Direction.Incoming);
        check(incoming.types().size() == 2 && incoming.types().getFirst().type().equals(Integer.class.getName())
            && incoming.types().getFirst().count() == 2, "packet types are sorted by observed count");
        check(packets.snapshot(TroubleshootingPackets.Direction.OutgoingAttempt).types().getFirst().count() == 1,
            "incoming and outgoing observations remain separate");
        check(packets.snapshot(TroubleshootingPackets.Direction.OutgoingDispatch).types().isEmpty(),
            "an attempt does not imply a dispatch callback");
    }

    private static void capsDistinctTypes() {
        var packets = new TroubleshootingPackets();
        for (int i = 1; i <= TroubleshootingPackets.TYPE_LIMIT + 4; i++) {
            Class<?> arrayType = Array.newInstance(Object.class, new int[i]).getClass();
            packets.record(TroubleshootingPackets.Direction.Incoming, arrayType);
        }
        var result = packets.snapshot(TroubleshootingPackets.Direction.Incoming);
        check(result.types().size() == TroubleshootingPackets.TYPE_LIMIT && result.other() == 4,
            "the number of retained packet classes is bounded and overflow is counted");
    }

    private static void snapshotsAndClear() {
        var packets = new TroubleshootingPackets();
        packets.record(null, String.class);
        packets.record(TroubleshootingPackets.Direction.Incoming, null);
        packets.record(TroubleshootingPackets.Direction.Incoming, String.class);
        var snapshot = packets.snapshot(TroubleshootingPackets.Direction.Incoming);
        try {
            snapshot.types().clear();
            throw new AssertionError("snapshots must be immutable");
        } catch (UnsupportedOperationException expected) {
            // Reports cannot mutate live capture state.
        }
        packets.clear();
        check(packets.snapshot(TroubleshootingPackets.Direction.Incoming).types().isEmpty(), "clear resets counts");
        check(snapshot.types().size() == 1, "an earlier snapshot remains stable after clear");
    }

    private static void concurrentUpdates() throws InterruptedException {
        var packets = new TroubleshootingPackets();
        int workers = 4;
        int perWorker = 5000;
        var start = new CountDownLatch(1);
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < workers; i++) {
            Thread thread = new Thread(() -> {
                try {
                    start.await();
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(error);
                }
                for (int j = 0; j < perWorker; j++) packets.record(TroubleshootingPackets.Direction.Incoming, String.class);
            });
            threads.add(thread);
            thread.start();
        }
        start.countDown();
        for (Thread thread : threads) thread.join();
        check(packets.snapshot(TroubleshootingPackets.Direction.Incoming).types().getFirst().count() == (long) workers * perWorker,
            "simultaneous packet callbacks do not lose observations");
    }

    private static void boundedSelectedTimeline() {
        var packets = new TroubleshootingPackets();
        packets.record(TroubleshootingPackets.Direction.Incoming, String.class);
        check(packets.timeline().events().isEmpty(), "ordinary packet classes do not fill the selected timeline");
        packets.record(TroubleshootingPackets.Direction.Incoming, ClientboundPlayerPositionPacket.class);
        packets.record(TroubleshootingPackets.Direction.OutgoingAttempt, ServerboundAttackPacket.class);
        var first = packets.timeline();
        check(first.events().size() == 2 && first.events().getFirst().type().equals("ClientboundPlayerPositionPacket")
                && first.events().getLast().direction() == TroubleshootingPackets.Direction.OutgoingAttempt
                && first.events().getLast().type().equals("ServerboundAttackPacket"),
            "selected callbacks preserve their direction and order without packet contents");
        packets.record(TroubleshootingPackets.Direction.OutgoingDispatch, ServerboundInteractPacket.class);
        check(packets.timeline().events().getLast().type().equals("ServerboundInteractPacket"),
            "non-attack interactions remain distinct from attack requests");
        for (int i = 0; i < TroubleshootingPackets.TIMELINE_LIMIT; i++)
            packets.record(TroubleshootingPackets.Direction.Incoming, ClientboundPlayerPositionPacket.class);
        var full = packets.timeline();
        check(full.events().size() == TroubleshootingPackets.TIMELINE_LIMIT && full.omitted() == 3,
            "the timeline evicts and counts older callbacks");
        check(first.events().size() == 2, "earlier timeline snapshots remain unchanged");
        packets.clear();
        check(packets.timeline().events().isEmpty() && packets.timeline().omitted() == 0,
            "clearing the capture also clears its timeline");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
