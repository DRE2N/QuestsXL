package de.erethon.questsxl.livingworld;

import java.util.EnumMap;
import java.util.Map;

/** What one character did in one run of an event. */
public final class EventVisit {
    private final long joinedAt;
    private final int joinedStage;
    private long seenAt;
    private int lastStage;
    private int tasks;
    private final Map<EventParticipationProfile.Signal, Integer> signals = new EnumMap<>(EventParticipationProfile.Signal.class);

    EventVisit(long now, int stage) {
        joinedAt = now;
        joinedStage = stage;
        see(now, stage);
    }

    void see(long now, int stage) {
        seenAt = now;
        lastStage = stage;
    }

    /** @param signal null for a task of the event */
    void count(EventParticipationProfile.Signal signal) {
        if (signal == null) tasks++;
        else signals.merge(signal, 1, Integer::sum);
    }

    public long joinedAt() {
        return joinedAt;
    }

    public long seenAt() {
        return seenAt;
    }

    /** @return the position of the stage, counted from 0 */
    public int joinedStage() {
        return joinedStage;
    }

    public int lastStage() {
        return lastStage;
    }

    /** @return how often the character helped with a task */
    public int tasks() {
        return tasks;
    }

    public int times(EventParticipationProfile.Signal signal) {
        return signals.getOrDefault(signal, 0);
    }
}
