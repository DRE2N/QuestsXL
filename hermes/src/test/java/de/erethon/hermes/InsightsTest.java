package de.erethon.hermes;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InsightsTest {

    @Test
    void limitsTheFilter() {
        assertEquals(new Insights.Filter(7, null, null, false, ""), Insights.Filter.read(Map.of()));
        assertEquals(new Insights.Filter(90, 3, "PVP", true, "Fireball"),
                Insights.Filter.read(Map.of("days", "999", "version", "3", "context", "PVP", "marked", "1", "name", "Fireball")));
        assertEquals(new Insights.Filter(7, null, null, false, ""), Insights.Filter.read(Map.of("days", "x", "version", "'", "context", "MOON", "marked", "2")));
        assertEquals(100, Insights.Filter.read(Map.of("name", "a".repeat(500))).name().length());
    }

    @Test
    void knowsWhatAFileIsAbout() {
        assertEquals(new Insights.Subject("skills", "Fireball"), Insights.Subject.of("Spellbook/spells/mage/Fireball.yml"));
        assertEquals(new Insights.Subject("disciplines", "Vanguard"), Insights.Subject.of("Hecate/traitlines/Vanguard.yml"));
        assertNull(Insights.Subject.of("Hephaestus/shops/smith.yml"));
        assertNull(Insights.Subject.of("Spellbook/spells/readme.txt"));
    }

    @Test
    void fillsInAllSharedParts() {
        Stream.of(InsightQueries.LISTS, InsightQueries.QUEST, InsightQueries.EVENT, InsightQueries.ENEMY, InsightQueries.SKILL, InsightQueries.CHANGE).flatMap(queries -> queries.entrySet().stream())
                .forEach(query -> assertFalse(query.getValue().contains("{"), query.getKey()));
        assertTrue(InsightQueries.LISTS.get("disciplines").contains("f.time > now() - $1"));
        assertTrue(InsightQueries.CHANGE.get("skills").contains("h.server = $5"));
    }

    @Test
    void answersOnlyKnownNames() {
        assertTrue(Insights.knows("skill"));
        assertTrue(Insights.knows("change"));
        assertFalse(Insights.knows("stages"));
    }

    @Test
    void hidesNamesFromEveryoneButAdmins() {
        assertEquals("[{\"id\":\"a\",\"players\":[{\"powers\":\"x\"}]}]", Insights.withoutNames("[{\"id\":\"a\",\"players\":[{\"name\":\"Somebody\",\"powers\":\"x\"}]}]"));
        assertEquals("{\"names\":[]}", Insights.withoutNames("{\"names\":[],\"group\":[\"Somebody\"]}"));
    }
}
