package de.erethon.questsxl.livingworld.worldpoints;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldPointsTest {

    private static final String VALID = """
            titles:
              - {from: 0, name: {en: Newcomer, de: Neuling}}
              - {from: 5, name: {en: Wanderer, de: Wanderer}}
            watchtowers:
              north: {name: {en: North, de: Nord}, world: Erethon, position: "1, 80, 2"}
            courses:
              cliffs:
                name: {en: Cliffs, de: Klippen}
                type: flight
                world: Erethon
                radius: 4
                goodSeconds: 10
                maxSeconds: 20
                gates: ["0, 0, 0", "20, 0, 0", "40, 0, 0"]
            """;

    private static YamlConfiguration yaml(String text) {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.loadFromString(text);
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
        return yaml;
    }

    private static CourseRun run() {
        return new CourseRun(WorldPointsConfig.load(yaml(VALID)).courses().get("cliffs"), new Vector());
    }

    @Test
    void readsValidFile() {
        assertEquals(List.of(), WorldPointsConfig.validate(yaml(VALID)));
        WorldPointsConfig config = WorldPointsConfig.load(yaml(VALID));
        assertEquals(1, config.openWatchtowers().size());
        assertEquals(500, config.watchtowers().get("north").panorama());
        assertEquals("Newcomer", config.title(4).name().en());
        assertEquals("Wanderer", config.title(5).name().en());
        assertNull(config.nextTitle(5));
    }

    @Test
    void emptyFileIsValid() {
        assertEquals(List.of(), WorldPointsConfig.validate(yaml("watchtowers: {}\ncourses: {}\n")));
        assertEquals(List.of(), WorldPointsConfig.validate(yaml("")));
    }

    @Test
    void brokenEntryDoesNotHideOthers() {
        String text = VALID.replace("goodSeconds: 10", "goodSeconds: 30");
        assertEquals(1, WorldPointsConfig.validate(yaml(text)).size());
        WorldPointsConfig config = WorldPointsConfig.load(yaml(text));
        assertTrue(config.courses().isEmpty());
        assertEquals(1, config.watchtowers().size());
    }

    @Test
    void draftCourseMayLackGates() {
        String text = VALID.replace("type: flight", "type: flight\n    enabled: false").replace(", \"20, 0, 0\", \"40, 0, 0\"", "");
        assertEquals(List.of(), WorldPointsConfig.validate(yaml(text)));
    }

    @Test
    void clockStartsOutsideTheFirstGateAndCountsFastPasses() {
        CourseRun run = run();
        for (int i = 0; i < 100; i++) run.tick(new Vector(1, 0, 0), true);
        assertEquals(0, run.millis());
        assertEquals(CourseRun.Step.RUNNING, run.tick(new Vector(8, 0, 0), true));
        assertEquals(50, run.millis());
        // Jumps right past the gate at 20 within one tick.
        assertEquals(CourseRun.Step.RUNNING, run.tick(new Vector(15, 0, 0), true));
        assertEquals(CourseRun.Step.GATE, run.tick(new Vector(25, 0, 0), true));
        assertEquals(CourseRun.Step.RUNNING, run.tick(new Vector(35, 0, 0), true));
        assertEquals(CourseRun.Step.FINISHED, run.tick(new Vector(45, 0, 0), true));
        assertEquals(250, run.millis());
    }

    @Test
    void endsWhenTeleportedLandedOrTooSlow() {
        assertEquals(CourseRun.Step.LOST, run().tick(new Vector(40, 0, 0), true));
        CourseRun landed = run();
        CourseRun.Step step = CourseRun.Step.RUNNING;
        for (int i = 0; i < 41; i++) step = landed.tick(new Vector(8, 0, 0), false);
        assertEquals(CourseRun.Step.LOST, step);
        CourseRun slow = run();
        for (int i = 0; i < 401; i++) step = slow.tick(new Vector(8, 0, 0), true);
        assertEquals(CourseRun.Step.OUT_OF_TIME, step);
    }
}
