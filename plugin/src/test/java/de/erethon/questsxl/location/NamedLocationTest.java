package de.erethon.questsxl.location;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NamedLocationTest {

    @Test
    void buildsStableEventScopedIds() {
        assertEquals("event.Arvisburg_OverchargedWarden.center",
                NamedLocation.eventId("Arvisburg_OverchargedWarden", "center"));
    }

    @Test
    void lookupKeysAreCaseInsensitive() {
        assertEquals("event.example.center", NamedLocation.lookupKey("Event.Example.Center"));
    }

    @Test
    void rejectsIdsThatCannotBeRepresentedInYamlAndCommands() {
        assertThrows(IllegalArgumentException.class, () -> NamedLocation.requireValidId("event example center"));
        assertThrows(IllegalArgumentException.class, () -> NamedLocation.requireValidId(""));
    }
}
