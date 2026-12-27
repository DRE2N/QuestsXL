package de.erethon.questsxl.livingworld.incident;

import de.erethon.questsxl.location.NamedLocation;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegionalRulesTest {

    private static final String RECIPE = """
            regional:
              task: hunt
              side: foreign
              minThreat: 1
              group: group
              themes: [bandits]
            slots:
              center: {tags: [road]}
              camp: {tags: [spot], minDistance: 4, within: 20}
            event:
              displayName: "en={{theme_en}} near {{region}}; de={{theme_de}} bei {{region}}"
              range: 48
              stages:
                0:
                  onStart:
                    spawn_mob:
                      mob: "{{enemy}}"
                      level: "{{level}}"
                      health: "{{leader_health}}"
                      amount: 3
                      location: {incidentSite: camp}
            """;

    private static YamlConfiguration yaml(String text) throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        return yaml;
    }

    @Test
    void fillsVariablesAndKeepsNumbersNumbers() throws Exception {
        IncidentRecipe recipe = IncidentRecipe.read("raid", yaml(RECIPE));
        var center = new NamedLocation("site", "Erethon", 0, 65, 0, 0, 0, "", "", 0);
        var camp = new NamedLocation("site.1", "Erethon", 10, 65, 0, 0, 0, "", "", 0);
        var bound = recipe.bind(Map.of("center", center, "camp", camp),
                Map.of("enemy", "Bandit_Axe", "level", "7", "leader_health", "1.5", "region", "Dorf $1", "theme_en", "Bandits", "theme_de", "Banditen"));
        assertEquals("en=Bandits near Dorf $1; de=Banditen bei Dorf $1", bound.getString("displayName"));
        assertEquals("Bandit_Axe", bound.getString("stages.0.onStart.spawn_mob.mob"));
        assertEquals(7, bound.getInt("stages.0.onStart.spawn_mob.level"));
        assertEquals(1.5, bound.getDouble("stages.0.onStart.spawn_mob.health"));
        assertEquals(10.0, bound.getDouble("stages.0.onStart.spawn_mob.location.x"));
    }

    @Test
    void fitsOnlyTheRightRegionsAndPlayers() throws Exception {
        RegionalRules rules = IncidentRecipe.read("raid", yaml(RECIPE)).regional();
        assertTrue(rules.fits(1, true, "Bandits", false));
        assertFalse(rules.fits(0, true, "bandits", false));
        assertFalse(rules.fits(1, false, "bandits", false));
        assertFalse(rules.fits(1, true, "orcs", false));
        assertEquals(3, rules.group().players());
        assertEquals(Set.of("bandits"), rules.themes());
    }

    @Test
    void reportsMistakes() {
        List.of(RECIPE.replace("{{enemy}}", "{{enmy}}"), RECIPE.replace("task: hunt", "task: dance"), RECIPE.replace("minThreat: 1", "minThreat: 5"),
                        RECIPE.replace("  side: foreign", "  sied: foreign"), RECIPE.substring(RECIPE.indexOf("slots:")), "automatic: true\n" + RECIPE)
                .forEach(text -> assertThrows(IllegalArgumentException.class, () -> IncidentRecipe.read("raid", yaml(text)), text));
    }
}
