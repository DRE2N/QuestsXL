package de.erethon.questsxl.livingworld;

import de.erethon.questsxl.livingworld.defense.DefensePlan;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

/** A bounded, main-thread diagnostic history for the current or most recent run. */
public final class EventRunTrace {
    private static final int LIMIT = 120;

    private final Deque<Entry> entries = new ArrayDeque<>();
    private UUID runId;
    private long startedAt;
    private DefenseStatus defense;

    void begin(UUID id) {
        entries.clear();
        runId = id;
        startedAt = System.currentTimeMillis();
        defense = null;
        add("start", "Event started");
    }

    public void add(String kind, String detail) {
        if (runId == null) return;
        if (entries.size() == LIMIT) entries.removeFirst();
        entries.addLast(new Entry(System.currentTimeMillis(), kind, detail));
    }

    public void defense(DefensePlan plan, int wavesSpawned, int attackersDefeated, int defendersLost, int secondsLeft) {
        defense = new DefenseStatus(plan, wavesSpawned, attackersDefeated, defendersLost, secondsLeft);
    }

    Snapshot snapshot(String eventId, EventState state, Integer stage, boolean playtest, int cooldown, int nearby,
                      int ownedMobs, int queuedActions, List<Progress> progress, List<Credit> credit) {
        return new Snapshot(eventId, state, stage, playtest, cooldown, nearby, ownedMobs, queuedActions, runId, startedAt,
                defense, progress, credit, List.copyOf(entries));
    }

    public record Entry(long at, String kind, String detail) {}
    public record DefenseStatus(DefensePlan plan, int wavesSpawned, int attackersDefeated, int defendersLost,
                                int secondsLeft) {}
    public record Progress(String objective, int progress, int goal, boolean complete) {}
    public record Credit(String player, int points) {}
    public record Snapshot(String eventId, EventState state, Integer stage, boolean playtest, int cooldownSeconds, int nearbyPlayers,
                           int ownedMobs, int queuedActions, UUID runId, long startedAt, DefenseStatus defense,
                           List<Progress> objectives, List<Credit> credit, List<Entry> entries) {}
}
