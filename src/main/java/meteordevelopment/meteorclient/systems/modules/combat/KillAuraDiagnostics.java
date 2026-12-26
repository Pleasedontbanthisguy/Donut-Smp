/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */
package meteordevelopment.meteorclient.systems.modules.combat;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Client-side decisions and outgoing requests; this does not infer server hit registration. */
final class KillAuraDiagnostics {
    static final int HISTORY_LIMIT = 256;
    private static final int NAME_LIMIT = 64;

    enum Phase {
        Off("Disabled"),
        Waiting("Waiting for a target"),
        PlayerUnavailable("Player unavailable or spectator"),
        UsingItem("Paused while using or mining"),
        AwaitingClick("Waiting for attack input"),
        ServerLag("Waiting for server updates"),
        CrystalAura("Paused for Crystal Aura"),
        NoTarget("No eligible target"),
        NoWeapon("No acceptable held weapon"),
        Switching("Waiting after a hotbar switch"),
        Cooldown("Waiting for attack cooldown"),
        Pacing("Waiting for attack pacing"),
        Turning("Turning toward target"),
        AimUnavailable("Could not calculate a rotation"),
        Queued("Attack queued"),
        AimChanged("Target moved outside the queued aim"),
        CrosshairBlocked("Current crosshair does not have a clear hit on the target"),
        TargetChanged("Target is no longer eligible"),
        AttackBlocked("Attack conditions changed"),
        Sent("Attack request sent");

        final String label;

        Phase(String label) {
            this.label = label;
        }
    }

    record Event(long tick, Phase phase, String target, String detail) {}

    private final ArrayDeque<Event> history = new ArrayDeque<>();
    private WeakReference<Object> world = new WeakReference<>(null);
    private Object generation = new Object();
    private Phase phase = Phase.Off;
    private UUID targetId;
    private String target = "";
    private String searchTarget = "";
    private KillAuraTargetSearch.Reason searchReason;
    private boolean searchOnlyOnLook;
    private boolean recordedSearch;
    private UUID recordedSearchId;
    private KillAuraTargetSearch.Reason recordedSearchReason;
    private boolean recordedOnlyOnLook;
    private long tick;
    private long sent;
    private long canceled;

    void begin(Object currentWorld) {
        world = new WeakReference<>(currentWorld);
        generation = new Object();
        history.clear();
        phase = Phase.Waiting;
        targetId = null;
        target = "";
        clearSearch();
        resetRecordedSearch();
        tick = 0;
        sent = 0;
        canceled = 0;
    }

    void tick() {
        if (tick < Long.MAX_VALUE) tick++;
    }

    boolean currentWorld(Object currentWorld) {
        return currentWorld != null && world.get() == currentWorld;
    }

    Object generation() {
        return generation;
    }

    boolean current(Object expectedGeneration, Object currentWorld) {
        return expectedGeneration == generation && currentWorld(currentWorld);
    }

    boolean changes(Phase next, UUID nextTargetId) {
        return phase != next || !Objects.equals(targetId, nextTargetId);
    }

    void transition(Phase next, UUID nextTargetId, String name, boolean record) {
        if (next == null || !changes(next, nextTargetId)) return;
        if (next != Phase.NoTarget) resetRecordedSearch();
        phase = next;
        targetId = nextTargetId;
        target = cleanName(name);
        if (record) add(new Event(tick, phase, target, ""));
    }

    void sent(UUID nextTargetId, String name, boolean record) {
        if (sent < Long.MAX_VALUE) sent++;
        transition(Phase.Sent, nextTargetId, name, record);
    }

    void canceled(Phase reason, UUID nextTargetId, String name, boolean record) {
        if (canceled < Long.MAX_VALUE) canceled++;
        transition(reason, nextTargetId, name, record);
    }

    Phase phase() {
        return phase;
    }

    String target() {
        return target;
    }

    void searchResult(KillAuraTargetSearch.Reason reason, String name, boolean onlyOnLook) {
        searchReason = reason;
        searchTarget = reason == null ? "" : cleanName(name);
        searchOnlyOnLook = onlyOnLook;
    }

    void clearSearch() {
        searchResult(null, "", false);
    }

    void recordSearch(UUID candidateId, boolean record) {
        if (!record || phase != Phase.NoTarget) {
            resetRecordedSearch();
            return;
        }
        if (recordedSearch && recordedSearchReason == searchReason && recordedOnlyOnLook == searchOnlyOnLook
            && Objects.equals(recordedSearchId, candidateId)) return;
        Event last = history.peekLast();
        if (last != null && last.tick() == tick && last.phase() == Phase.NoTarget && last.detail().isEmpty()) history.removeLast();
        add(new Event(tick, Phase.NoTarget, searchTarget, searchSummary()));
        recordedSearch = true;
        recordedSearchId = candidateId;
        recordedSearchReason = searchReason;
        recordedOnlyOnLook = searchOnlyOnLook;
    }

    private void resetRecordedSearch() {
        recordedSearch = false;
        recordedSearchId = null;
        recordedSearchReason = null;
        recordedOnlyOnLook = false;
    }

    String searchSummary() {
        if (searchReason != null) return searchReason.label;
        return searchOnlyOnLook ? "No entity under crosshair" : "No nearby entity observed";
    }

    String searchDetail() {
        if (searchReason == null) {
            return searchOnlyOnLook ? "Only On Look requires an entity under the crosshair."
                : "No nearby player or mob was observed by the client.";
        }
        return searchReason.explanation;
    }

    String searchTarget() {
        return searchTarget;
    }

    long sent() {
        return sent;
    }

    long canceled() {
        return canceled;
    }

    long tickCount() {
        return tick;
    }

    List<Event> events() {
        List<Event> result = new ArrayList<>(history.size());
        history.descendingIterator().forEachRemaining(result::add);
        return List.copyOf(result);
    }

    void clearHistory() {
        history.clear();
        resetRecordedSearch();
    }

    private void add(Event event) {
        history.addLast(event);
        while (history.size() > HISTORY_LIMIT) history.removeFirst();
    }

    static String eventText(Event event) {
        String elapsed = String.format(java.util.Locale.ROOT, "%.1fs", event.tick() / 20.0);
        return elapsed + " · " + event.phase().label + (event.detail().isEmpty() ? "" : " · " + event.detail())
            + (event.target().isEmpty() ? "" : " · " + event.target());
    }

    static String cleanName(String name) {
        if (name == null || name.isBlank()) return "";
        StringBuilder result = new StringBuilder(Math.min(name.length(), NAME_LIMIT));
        name.codePoints().limit(NAME_LIMIT).forEach(codePoint -> {
            if (Character.isISOControl(codePoint)) result.append(' ');
            else result.appendCodePoint(codePoint);
        });
        return result.toString().strip();
    }
}
