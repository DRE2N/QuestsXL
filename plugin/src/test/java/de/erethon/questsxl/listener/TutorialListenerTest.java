package de.erethon.questsxl.listener;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TutorialListenerTest {

    @Test
    void islandIsFarFromTheMapAndTheLobby() {
        assertTrue(TutorialListener.isInside("Erethon", 60000, 60000));
        assertFalse(TutorialListener.isInside("Erethon", 653, -2082));
        assertFalse(TutorialListener.isInside("Erethon", 99902, 100097));
        assertFalse(TutorialListener.isInside("Other", 60000, 60000));
    }

    @Test
    void fallsReturnToTheLastPlatform() {
        assertEquals(60000.5, TutorialListener.checkpointZ(59980));
        assertEquals(60000.5, TutorialListener.checkpointZ(60010));
        assertEquals(60016.5, TutorialListener.checkpointZ(60038));
        assertEquals(60043.5, TutorialListener.checkpointZ(60070));
        assertEquals(60077.5, TutorialListener.checkpointZ(60200));
    }

    @Test
    void movingTheAnchorMovesTheIsland() {
        try {
            TutorialListener.setAnchor("Erethon", -70000.5, 120, 30000.5);
            assertTrue(TutorialListener.isInside("Erethon", -70000, 30050));
            assertFalse(TutorialListener.isInside("Erethon", 60000, 60000));
            assertEquals(30016.5, TutorialListener.checkpointZ(30038));
        } finally {
            TutorialListener.setAnchor(null, 0, 0, 0);
        }
    }
}
