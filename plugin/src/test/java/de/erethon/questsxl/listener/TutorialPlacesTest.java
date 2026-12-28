package de.erethon.questsxl.listener;

import de.erethon.questsxl.location.NamedLocation;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TutorialPlacesTest {

    private final Map<String, NamedLocation> locations = new HashMap<>();

    private TutorialPlaces places() {
        set("start", 60000.5, 101, 60000.5);
        set("checkpoint_1", 60000.5, 101, 60016.5);
        set("checkpoint_2", 60000.5, 101, 60043.5);
        set("checkpoint_3", 60000.5, 101, 60077.5);
        set("fight_corner_1", 60029, 129, 59985);
        set("fight_corner_2", 59970, 85, 60070);
        return read();
    }

    private TutorialPlaces read() {
        return TutorialPlaces.read(id -> Optional.ofNullable(locations.get(id)));
    }

    private void set(String name, double x, double y, double z) {
        String id = "tutorial." + name;
        locations.put(id, new NamedLocation(id, "Erethon", x, y, z, 0, 0, "", "", 0));
    }

    @Test
    void placesNextToTheTutorialAreLeftAlone() {
        TutorialPlaces places = places();
        assertTrue(places.isProtected("Erethon", 60000, 100, 60030));
        assertFalse(places.isProtected("Erethon", 60000, 40, 60000));
        assertFalse(places.isProtected("Erethon", 60100, 100, 60000));
        assertTrue(places.isNearby("Erethon", 60040, 60, 60000));
        assertFalse(places.isNearby("Erethon", 60000, 10, 60000));
        assertFalse(places.isNearby("Other", 60000, 101, 60000));
    }

    @Test
    void nothingBetweenHalfMovedPlacesIsAffected() {
        places();
        set("start", 0, 101, 0);
        set("fight_corner_1", 0, 85, 0);
        TutorialPlaces places = read();
        assertNull(places.fight());
        assertFalse(places.isNearby("Erethon", 30000, 101, 30000));
        assertFalse(places.isProtected("Erethon", 30000, 101, 30000));
    }

    @Test
    void fallsNeverSkipPartOfTheWay() {
        TutorialPlaces places = places();
        assertEquals("tutorial.start", places.checkpoint(60000, 59980).id());
        assertEquals("tutorial.checkpoint_1", places.checkpoint(60004, 60042).id());
        assertEquals("tutorial.checkpoint_2", places.checkpoint(60000.5, 60043.5).id());
        assertEquals("tutorial.checkpoint_3", places.checkpoint(60000, 60200).id());
        assertFalse(places.isFallen(60000, 90, 60030));
        assertTrue(places.isFallen(60000, 84, 60030));
    }

    @Test
    void theWayMayTurnAndDescend() {
        places();
        set("checkpoint_3", 60080.5, 61, 60043.5);
        TutorialPlaces places = read();
        assertEquals("tutorial.checkpoint_2", places.checkpoint(60060, 60045).id());
        assertFalse(places.isFallen(60060, 60, 60045));
    }

    @Test
    void fightAreaIncludesBothCornerBlocks() {
        TutorialPlaces places = places();
        assertEquals(new org.bukkit.util.BoundingBox(59970, 85, 59985, 60030, 130, 60071), places.fight());
        assertTrue(places.isInFight(60000, 60067));
        assertFalse(places.isInFight(60000, 60069));
    }

    @Test
    void worksWithoutTheOptionalPlaces() {
        assertNull(read());
        set("start", 0, 64, 0);
        assertNull(read().fight());
        assertEquals("tutorial.start", read().checkpoint(50, 50).id());
    }
}
