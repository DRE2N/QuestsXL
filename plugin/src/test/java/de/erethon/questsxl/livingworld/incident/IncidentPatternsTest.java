package de.erethon.questsxl.livingworld.incident;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IncidentPatternsTest {
    private final IncidentPatterns patterns = IncidentPatterns.read(YamlConfiguration.loadConfiguration(
            new InputStreamReader(getClass().getResourceAsStream("/incidentPatterns.yml"), StandardCharsets.UTF_8)));

    @Test
    void everyShippedExampleBecomesARecipe() {
        assertEquals(List.of(), patterns.problems());
    }

    @Test
    void overridesChangeASingleStepOfTheChosenVersion() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                recipes:
                  road:
                    pattern: restore_route
                    version: 1
                    values: {contested: false}
                    overrides:
                      event:
                        stages:
                          "0":
                            objectives:
                              near_done: {holdTime: 9}
                """);
        IncidentCatalog catalog = IncidentCatalog.read(yaml, patterns);
        assertEquals(List.of(), catalog.errors());
        var objectives = IncidentPatterns.configuration(patterns.expand(yaml.getConfigurationSection("recipes.road")))
                .getConfigurationSection("event.stages.0.objectives");
        assertEquals(9, objectives.getInt("near_done.holdTime"));
        assertEquals("marker_broken", objectives.getString("near_done.scenery"));
        assertEquals(6, objectives.getInt("far_done.holdTime"));
        assertNull(objectives.get("looters_dead"));
        assertThrows(IllegalArgumentException.class, () -> patterns.expand("restore_route", 1, Map.of("contsted", true), Map.of()));
    }
}
