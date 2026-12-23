package de.erethon.questsxl.content;

import org.bukkit.configuration.ConfigurationSection;

import java.util.Collection;
import java.util.List;
import java.util.Map;

public record ComponentNode(String type, String path, ContentSource source, ConfigurationSection configuration,
                            Map<String, String> parameters) {
    public ComponentNode {
        parameters = Map.copyOf(parameters);
    }

    public String parameter(String key) {
        if (configuration != null && configuration.contains(key)) return configuration.getString(key);
        return parameters.get(key);
    }

    public boolean hasParameter(String key) {
        if ((configuration != null && configuration.contains(key)) || parameters.containsKey(key)) return true;
        return key.equals("location") && hasFlatCoordinates();
    }

    public boolean hasMeaningfulParameter(String key) {
        Object value = configuration != null && configuration.contains(key)
                ? configuration.get(key)
                : parameters.get(key);
        if (value == null) return false;
        if (value instanceof String text) return !text.isBlank();
        if (value instanceof Collection<?> collection) return !collection.isEmpty();
        if (value instanceof Map<?, ?> map) return !map.isEmpty();
        return true;
    }

    public List<String> parameterValues(String key) {
        Object value = configuration != null && configuration.contains(key)
                ? configuration.get(key)
                : parameters.get(key);
        if (value instanceof Collection<?> collection) {
            return collection.stream().filter(java.util.Objects::nonNull).map(String::valueOf)
                    .map(String::trim).filter(entry -> !entry.isEmpty()).toList();
        }
        if (value == null) return List.of();
        return java.util.Arrays.stream(String.valueOf(value).split(","))
                .map(String::trim).filter(entry -> !entry.isEmpty()).toList();
    }

    public boolean hasFlatCoordinates() {
        if (configuration != null && configuration.contains("x") && configuration.contains("y")
                && configuration.contains("z")) return true;
        return parameters.containsKey("x") && parameters.containsKey("y") && parameters.containsKey("z");
    }

    public boolean hasLocationCoordinates(String key) {
        if (configuration != null) {
            ConfigurationSection location = configuration.getConfigurationSection(key);
            if (location != null) {
                String reference = location.getString("ref", "");
                // IncidentValidation resolves these slots against the selected site before execution.
                return !reference.isBlank()
                        || (source.kind() == ContentKind.INCIDENTS && !location.getString("incidentSite", "").isBlank())
                        || (location.contains("x") && location.contains("y") && location.contains("z"));
            }
        }
        return hasFlatCoordinates();
    }
}
