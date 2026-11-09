package de.erethon.questsxl.component.objective;

import org.bukkit.Location;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockInteractObjectiveTest {

    @Test
    void matchesTheSameBlockDespiteFractionalCoordinatesAndRotation() {
        Location referenced = new Location(null, 42.73, 65.99, -18.12, 137.0f, -24.0f);
        Location clicked = new Location(null, 42.0, 65.0, -19.0, 0.0f, 0.0f);

        assertTrue(BlockInteractObjective.sameBlock(referenced, clicked));
    }

    @Test
    void rejectsANeighboringBlock() {
        Location referenced = new Location(null, 42.73, 65.99, -18.12);
        Location clicked = new Location(null, 43.0, 65.0, -19.0);

        assertFalse(BlockInteractObjective.sameBlock(referenced, clicked));
    }
}
