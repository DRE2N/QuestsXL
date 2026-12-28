package de.erethon.hermes;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class RouteFinderTest {
    /** Flat ground with a cliff at x = 10. */
    private final RouteFinder finder = new RouteFinder((x, z) -> x < 10 ? 64 : 70);

    @Test
    void staysAwayFromCliffs() {
        var routes = finder.suggest(0, 0);
        assertFalse(routes.isEmpty());
        routes.forEach(route -> assertFalse(route.end().x() >= 10 || route.far().x() >= 10, route.toString()));
    }

    @Test
    void namesTheBlockedPart() {
        var blocked = finder.check(Map.of("center", new RouteFinder.Point(0, 64, 0), "near", new RouteFinder.Point(-8, 64, 0), "far", new RouteFinder.Point(20, 70, 0)));
        assertEquals(1, blocked.size());
        assertEquals("far", blocked.getFirst().to());
        assertEquals(10, blocked.getFirst().at().x());
    }
}
