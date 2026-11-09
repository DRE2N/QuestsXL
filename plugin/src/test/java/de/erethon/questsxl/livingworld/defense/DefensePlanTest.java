package de.erethon.questsxl.livingworld.defense;

import de.erethon.questsxl.location.NamedLocation;
import org.bukkit.configuration.MemoryConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class DefensePlanTest {
    @Test
    void aSeedReproducesTheWavePlanAndTheGoalMatchesItsSpawns() {
        var definition = DefensePlan.read(defense());
        var plan = definition.plan(-901);

        assertEquals(plan, definition.plan(-901));
        assertEquals(3, plan.defenders().size());
        assertEquals(List.of(5, 20, 35, 50), plan.waves().stream().map(DefensePlan.Wave::atSeconds).toList());
        assertEquals(plan.waves().stream().mapToInt(wave -> wave.attackers().size()).sum(), plan.killGoal());
        assertTrue(plan.killGoal() >= definition.minimumKills());
        assertTrue(plan.killGoal() <= definition.maximumKills());
        assertTrue(plan.waves().getLast().atSeconds() < plan.deadlineSeconds());
    }

    @Test
    void differentSeedsVaryTheRosterApproachAndDifficultyWithinAuthoredBounds() {
        var definition = DefensePlan.read(defense());
        var plans = IntStream.range(0, 40).mapToObj(definition::plan).toList();

        assertTrue(plans.stream().map(DefensePlan::killGoal).distinct().count() > 1);
        assertTrue(plans.stream().flatMap(plan -> plan.waves().stream())
                .map(wave -> wave.attackers().getFirst().point()).distinct().count() > 1);
        for (var plan : plans) {
            for (var wave : plan.waves()) {
                assertTrue(wave.attackers().size() >= 3 && wave.attackers().size() <= 5);
                for (var spawn : wave.attackers()) {
                    assertTrue(Set.of("bandit", "raider").contains(spawn.mob()));
                    assertTrue(Set.of("north", "south").contains(spawn.point()));
                    assertTrue(spawn.level() >= 5 && spawn.level() <= 6);
                }
            }
        }
    }

    @Test
    void invalidTimingOrAnUnboundedBudgetIsRejectedAtTheField() {
        var input = defense();
        input.set("deadlineSeconds", 50);
        assertEquals("deadlineSeconds", assertThrows(DefensePlan.InvalidDefinition.class,
                () -> DefensePlan.read(input)).field());
        input.set("deadlineSeconds", 90);
        input.set("maxPerWave", 24);
        input.set("waves", 8);
        assertEquals("maxPerWave", assertThrows(DefensePlan.InvalidDefinition.class,
                () -> DefensePlan.read(input)).field());
    }

    @Test
    void protectsTheDerivedGoalAndRejectsSitesOutsideTheEvent() {
        var input = defense();
        input.set("goal", 1000);
        assertEquals("goal", assertThrows(DefensePlan.InvalidDefinition.class,
                () -> DefensePlan.read(input)).field());
        input.set("goal", null);
        var definition = DefensePlan.read(input);
        assertEquals("approaches", assertThrows(DefensePlan.InvalidDefinition.class, () ->
                definition.validateSite(point("center", "Erethon", 0), 64, id -> point(id, "Erethon", 65))).field());
        assertEquals("approaches", assertThrows(DefensePlan.InvalidDefinition.class, () ->
                definition.validateSite(point("center", "Erethon", 0), 64, id -> point(id, "Elsewhere", 0))).field());
        assertDoesNotThrow(() -> definition.validateSite(point("center", "Erethon", 0), 64,
                id -> point(id, "Erethon", 32)));
    }

    private static MemoryConfiguration defense() {
        var input = new MemoryConfiguration();
        input.set("attackers", List.of("bandit", "raider"));
        input.set("approaches", List.of("north", "south"));
        input.set("defenders", List.of("villager"));
        input.set("defensePoints", List.of("square"));
        return input;
    }

    private static NamedLocation point(String id, String world, double x) {
        return new NamedLocation(id, world, x, 64, 0, 0, 0, "", "", 0);
    }
}
