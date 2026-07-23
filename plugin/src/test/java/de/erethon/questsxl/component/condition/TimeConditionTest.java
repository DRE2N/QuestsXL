package de.erethon.questsxl.component.condition;

import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.util.TimeZone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TimeConditionTest {

    @Test
    void resolvesLegacyEctAliasWithoutFailingRegistryInitialization() {
        assertEquals(TimeZone.getTimeZone("ECT").toZoneId(), TimeCondition.resolveZoneId("ECT"));
    }

    @Test
    void preservesIanaZoneIdsAndRejectsUnknownIds() {
        assertEquals(ZoneId.of("Europe/Berlin"), TimeCondition.resolveZoneId("Europe/Berlin"));
        assertThrows(IllegalArgumentException.class, () -> TimeCondition.resolveZoneId("not/a-zone"));
    }
}
