package de.erethon.questsxl.common.script;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QTranslatableTest {

    @Test
    void aNameNobodyHasWrittenFallsBackToTheId() {
        QTranslatable missing = QTranslatable.fromString(QTranslatable.MISSING);

        assertTrue(missing.isMissing());
        assertEquals("Greel Bank", missing.orId("Greel_Bank").getAsString());
        assertEquals("Greel Bank", QTranslatable.fromString("Greel_Bank").orId("Greel_Bank").getAsString());
    }

    @Test
    void aWrittenNameStays() {
        QTranslatable name = QTranslatable.fromString("Old Mill");

        assertFalse(name.isMissing());
        assertEquals("Old Mill", name.orId("Mill_3").getAsString());
    }
}
