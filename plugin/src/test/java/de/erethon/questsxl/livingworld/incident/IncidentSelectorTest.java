package de.erethon.questsxl.livingworld.incident;

import de.erethon.questsxl.location.NamedLocation;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IncidentSelectorTest {

    @Test
    void bindsDistinctSitesDeterministicallyAndMaterializesLocations() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                slots:
                  center: {tags: [road]}
                  escort: {tags: [cover]}
                  courier: {tags: [shelter]}
                event:
                  range: 48
                  stages:
                    0:
                      objectives:
                        location:
                          location:
                            incidentSite: courier
                """);
        IncidentRecipe recipe = IncidentRecipe.read("courier", yaml);
        var road = site("ford", "Erethon", 0, "road");
        var cave = site("cave", "Erethon", 20, "cover", "shelter");
        var trees = site("trees", "Erethon", 12, "cover");
        var distant = site("other-world", "Other", 12, "shelter");

        var first = IncidentSelector.select(recipe, List.of(trees, cave, road, distant), 76L, "ford",
                ignored -> true, ignored -> true, true);
        var second = IncidentSelector.select(recipe, List.of(distant, road, cave, trees), 76L, "ford",
                ignored -> true, ignored -> true, true);
        assertEquals(first.sites(), second.sites());
        assertEquals("trees", first.sites().get("escort").id());
        assertEquals("cave", first.sites().get("courier").id());

        var bound = recipe.bind(first.sites());
        assertEquals("Erethon", bound.getString("startLocation.world"));
        assertEquals(20.0, bound.getDouble("stages.0.objectives.location.location.x"));
        assertFalse(bound.contains("stages.0.objectives.location.location.incidentSite"));

        var blocked = IncidentSelector.select(recipe, List.of(trees, cave, road, distant), 76L, "ford",
                ignored -> true, site -> !site.id().equals("trees"), true);
        assertTrue(blocked.sites().isEmpty());
        assertEquals("Matching slots need more distinct sites", blocked.rejected().getFirst().reason());
    }

    private static IncidentSelector.Site site(String id, String world, double x, String... tags) {
        return new IncidentSelector.Site(new NamedLocation(id, world, x, 65, 0, 0, 0, "", "", 0),
                Set.of(tags));
    }
}
