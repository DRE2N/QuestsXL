package de.erethon.questsxl.livingworld.incident;

import de.erethon.questsxl.location.NamedLocation;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

public final class IncidentValidation {
    private IncidentValidation() {}

    public static void validate(YamlConfiguration yaml, List<NamedLocation> locations, BiConsumer<String, String> issue) {
        IncidentCatalog catalog = IncidentCatalog.read(yaml);
        catalog.errors().forEach(error -> issue.accept("", error));
        Set<String> known = locations.stream().map(NamedLocation::lookupKey).collect(Collectors.toSet());
        catalog.siteTags().keySet().stream().filter(key -> !known.contains(key)).sorted()
                .forEach(key -> issue.accept("sites", "Missing named location '" + key + "'."));
        var sites = catalog.sites(locations);
        for (var recipe : catalog.recipes().values()) {
            var result = IncidentSelector.select(recipe, sites, 0, null, ignored -> true, ignored -> true, false);
            if (recipe.automatic() && result.sites().isEmpty() && !result.searchLimited()) {
                issue.accept("recipes." + recipe.id() + ".slots", "No compatible layout for automatic incident.");
            }
        }
    }
}
