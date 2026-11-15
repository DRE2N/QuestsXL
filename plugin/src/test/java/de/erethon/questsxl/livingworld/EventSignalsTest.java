package de.erethon.questsxl.livingworld;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventSignalsTest {
    @Test
    void eachDeathCountsOncePerObjectiveAndCannotLeakIntoTheNextStage() {
        EventSignals signals = new EventSignals();
        var death = new EventSignals.Source(EventParticipationProfile.Signal.MOB_KILL, UUID.randomUUID());
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        assertFalse(signals.seen(death));
        assertTrue(signals.accept(death, 0, first));
        assertTrue(signals.seen(death));
        assertFalse(signals.accept(death, 0, first));
        assertTrue(signals.accept(death, 0, second));
        assertFalse(signals.accept(death, 1, UUID.randomUUID()));
        signals.clear();
        assertFalse(signals.seen(death));
    }
}
