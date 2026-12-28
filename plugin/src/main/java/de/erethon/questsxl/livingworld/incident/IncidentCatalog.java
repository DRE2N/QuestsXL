package de.erethon.questsxl.livingworld.incident;

import de.erethon.questsxl.location.NamedLocation;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

record IncidentCatalog(Map<String, IncidentRecipe> recipes, Map<String, Set<String>> siteTags,
                       List<SiteGroup> groups, List<String> errors) {

    static final IncidentCatalog EMPTY = new IncidentCatalog(Map.of(), Map.of(), List.of(), List.of());

    static IncidentCatalog load(File file) {
        if (!file.isFile()) {
            return EMPTY;
        }

        IncidentPatterns patterns = IncidentPatterns.load(new File(file.getParentFile(), IncidentPatterns.FILE));
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (IOException | InvalidConfigurationException exception) {
            return new IncidentCatalog(Map.of(), Map.of(), List.of(), List.of(exception.getMessage()));
        }

        return read(yaml, patterns);
    }

    static IncidentCatalog read(YamlConfiguration yaml) {
        return read(yaml, IncidentPatterns.NONE);
    }

    static IncidentCatalog read(YamlConfiguration yaml, IncidentPatterns patterns) {
        List<String> errors = new ArrayList<>(patterns.errors());
        Map<String, IncidentRecipe> recipes = new LinkedHashMap<>();
        ConfigurationSection definitions = yaml.getConfigurationSection("recipes");
        if (definitions != null) {
            for (String id : definitions.getKeys(false)) {
                try {
                    ConfigurationSection definition = definitions.getConfigurationSection(id);
                    if (definition == null) {
                        throw new IllegalArgumentException("Expected a recipe mapping.");
                    }
                    recipes.put(id, IncidentRecipe.read(id, patterns.resolve(definition)));
                } catch (IllegalArgumentException exception) {
                    errors.add("Recipe " + id + " — " + exception.getMessage());
                }
            }
        } else if (yaml.contains("recipes")) {
            errors.add("recipes must be a mapping.");
        }

        Map<String, Set<String>> siteTags = new LinkedHashMap<>();
        List<SiteGroup> groups = new ArrayList<>();
        readRows(yaml, "sites", "ref", errors, (ref, tags) ->
                siteTags.computeIfAbsent(NamedLocation.lookupKey(ref), ignored -> new LinkedHashSet<>()).addAll(tags));
        readRows(yaml, "siteGroups", "prefix", errors, (prefix, tags) ->
                groups.add(new SiteGroup(NamedLocation.lookupKey(prefix), tags)));
        return new IncidentCatalog(Map.copyOf(recipes), Map.copyOf(siteTags), List.copyOf(groups), List.copyOf(errors));
    }

    List<IncidentSelector.Site> sites(List<NamedLocation> locations) {
        List<IncidentSelector.Site> result = new ArrayList<>();
        for (NamedLocation location : locations) {
            String key = location.lookupKey();
            Set<String> tags = new LinkedHashSet<>(siteTags.getOrDefault(key, Set.of()));
            String[] captured = key.split("\\.", 3);
            if (captured.length == 3 && captured[0].equals("incident")) tags.add(captured[1]);
            for (SiteGroup group : groups) {
                if (key.startsWith(group.prefix())) {
                    tags.addAll(group.tags());
                }
            }
            if (!tags.isEmpty()) {
                result.add(new IncidentSelector.Site(location, Set.copyOf(tags)));
            }
        }
        return List.copyOf(result);
    }

    private static void readRows(YamlConfiguration yaml, String key, String selector, List<String> errors,
                                 java.util.function.BiConsumer<String, Set<String>> accept) {
        if (!yaml.contains(key)) {
            return;
        }
        List<?> rows = yaml.getList(key);
        if (rows == null) {
            errors.add(key + " must be a list.");
            return;
        }
        for (int index = 0; index < rows.size(); index++) {
            try {
                if (!(rows.get(index) instanceof Map<?, ?> row)
                        || !(row.get(selector) instanceof String value)
                        || !(row.get("tags") instanceof List<?> tags)
                        || tags.isEmpty() || tags.stream().anyMatch(tag -> !(tag instanceof String))) {
                    throw new IllegalArgumentException("Expected " + selector + " and a nonempty list of tags.");
                }
                accept.accept(value.toLowerCase(Locale.ROOT),
                        IncidentRecipe.tags(tags.stream().map(String.class::cast).toList()));
            } catch (IllegalArgumentException exception) {
                errors.add(key + "[" + (index + 1) + "] — " + exception.getMessage());
            }
        }
    }

    private record SiteGroup(String prefix, Set<String> tags) {
    }
}
