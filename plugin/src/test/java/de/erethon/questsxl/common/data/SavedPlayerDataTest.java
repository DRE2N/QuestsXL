package de.erethon.questsxl.common.data;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SavedPlayerDataTest {

    @Test
    void newCharactersWriteEverything() {
        SavedPlayerData.Changes changes = new SavedPlayerData().changes(Map.of("coins", 0), "{}");
        assertEquals(Map.of("coins", 0), changes.scores());
        assertEquals("{}", changes.exploration());
    }

    @Test
    void onlyChangesAreWritten() {
        SavedPlayerData saved = new SavedPlayerData();
        saved.set(Map.of("coins", 1, "honour", 2), "{a}");
        assertTrue(saved.changes(Map.of("coins", 1, "honour", 2), "{a}").isEmpty());

        SavedPlayerData.Changes changes = saved.changes(Map.of("coins", 1, "honour", 3, "new", 4), "{a}");
        assertEquals(Map.of("honour", 3, "new", 4), changes.scores());
        assertNull(changes.exploration());

        changes = saved.changes(Map.of("coins", 1, "honour", 2), "{b}");
        assertTrue(changes.scores().isEmpty());
        assertEquals("{b}", changes.exploration());
    }

    @Test
    void failedWritesAreTriedAgain() {
        SavedPlayerData saved = new SavedPlayerData();
        saved.changes(Map.of("coins", 1), "{a}");
        assertEquals(Map.of("coins", 1), saved.changes(Map.of("coins", 1), "{a}").scores());
    }

    @Test
    void missingDiscoveriesDoNotHideTheSavedOnes() {
        SavedPlayerData saved = new SavedPlayerData();
        saved.set(Map.of(), "{a}");
        assertNull(saved.changes(Map.of(), null).exploration());
        saved.set(Map.of(), null);
        assertNull(saved.changes(Map.of(), "{a}").exploration());
    }
}
