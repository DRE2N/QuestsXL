package de.erethon.questsxl.livingworld.incident;

import de.erethon.questsxl.location.NamedLocation;
import de.erethon.questsxl.language.ComponentSyntax;
import de.erethon.questsxl.content.QxlDocuments;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

record IncidentRecipe(String id, boolean automatic, int activationRange, int durationSeconds, int cooldownSeconds,
                      int eventRange, Map<String, Slot> slots, Map<String, Object> event, @Nullable RegionalRules regional) {

    static final String CENTER = "center";
    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9_-]{0,47}");

    static IncidentRecipe read(String id, ConfigurationSection config) {
        requireKey(id);
        ConfigurationSection event = requiredSection(config, "event");
        if (event.contains("startLocation")) {
            throw new IllegalArgumentException("The center slot supplies startLocation.");
        }
        int range = bounded(event, "range", 32, 8, 128);
        ConfigurationSection slots = requiredSection(config, "slots");
        Map<String, Slot> parsed = new LinkedHashMap<>();
        for (String role : slots.getKeys(false)) {
            requireKey(role);
            ConfigurationSection slot = requiredSection(slots, role);
            Set<String> tags = tags(slot.getStringList("tags"));
            if (tags.isEmpty() && !slot.contains("at")) {
                throw new IllegalArgumentException("Slot '" + role + "' requires at least one tag.");
            }
            NamedLocation fixed = slot.contains("at") ? fixedPlace(id, role, requiredSection(slot, "at")) : null;
            int within = bounded(slot, "within", range, 1, range);
            int minimum = bounded(slot, "minDistance", 0, 0, within);
            parsed.put(role, new Slot(tags, minimum, within, fixed));
        }
        if (!parsed.containsKey(CENTER) || parsed.size() > 6) {
            throw new IllegalArgumentException("An incident needs a center slot and at most six slots total.");
        }
        Map<String, Object> template = copySection(event);
        Object stages = ComponentSyntax.normalize(template).get("stages");
        if (!(stages instanceof Map<?, ?> map) || map.isEmpty()) {
            throw new IllegalArgumentException("An incident needs at least one event stage.");
        }
        RegionalRules regional = config.contains("regional") ? RegionalRules.read(requiredSection(config, "regional")) : null;
        if (regional != null && config.getBoolean("automatic", false)) {
            throw new IllegalArgumentException("A recipe for regions cannot be automatic as well.");
        }
        long fixed = parsed.values().stream().filter(slot -> slot.at() != null).count();
        if (fixed > 0 && regional != null) throw new IllegalArgumentException("A recipe for regions cannot have fixed places, because the region picks them.");
        if (fixed > 0 && parsed.get(CENTER).at() == null) throw new IllegalArgumentException("Fixed places need a fixed center as well.");
        for (Slot slot : parsed.values()) {
            if (slot.at() != null && IncidentSelector.distanceSquared(parsed.get(CENTER).at(), slot.at()) > (double) range * range) {
                throw new IllegalArgumentException("The fixed place " + slot.at().id() + " is outside of the event range of " + range + " blocks.");
            }
        }
        validateSites(template, parsed.keySet(), regional != null);
        return new IncidentRecipe(id, config.getBoolean("automatic", false),
                bounded(config, "activationRange", range, 1, range),
                bounded(config, "durationSeconds", 300, 10, 1800),
                bounded(config, "cooldownSeconds", 180, 15, 3600),
                range, Map.copyOf(parsed), template, regional);
    }

    /** An event that has its own place. */
    static IncidentRecipe at(String id, int range) {
        return new IncidentRecipe(id, false, range, 1800, 15, range, Map.of(CENTER, new Slot(Set.of(), 0, range, null)), Map.of(), null);
    }

    YamlConfiguration bind(Map<String, NamedLocation> sites) {
        return bind(sites, Map.of());
    }

    YamlConfiguration bind(Map<String, NamedLocation> sites, Map<String, String> variables) {
        YamlConfiguration result = new YamlConfiguration();
        Map<String, Object> bound = bindSection(event, sites, variables);
        bound.put("startLocation", coordinates(sites.get(CENTER)));
        QxlDocuments.populate(result, bound);
        return result;
    }

    private static Map<String, Object> coordinates(NamedLocation site) {
        return Map.of("world", site.world(), "x", site.x(), "y", site.y(), "z", site.z(),
                "yaw", site.yaw(), "pitch", site.pitch());
    }

    private static Map<String, Object> bindSection(Map<?, ?> section, Map<String, NamedLocation> sites, Map<String, String> variables) {
        Map<String, Object> bound = new LinkedHashMap<>();
        for (var entry : section.entrySet()) {
            String key = entry.getKey().toString();
            if (!key.equals("incidentSite")) {
                bound.put(key, bindValue(entry.getValue(), sites, variables));
            }
        }
        if (section.get("incidentSite") instanceof String role) {
            bound.putAll(coordinates(sites.get(role)));
        }
        return bound;
    }

    private static Object bindValue(Object value, Map<String, NamedLocation> sites, Map<String, String> variables) {
        if (value instanceof Map<?, ?> map) {
            return bindSection(map, sites, variables);
        }
        if (value instanceof List<?> list) {
            return list.stream().map(element -> bindValue(element, sites, variables)).toList();
        }
        return value instanceof String text ? RegionalRules.fill(text, variables) : value;
    }

    private static void validateSites(Object value, Set<String> roles, boolean regional) {
        if (value instanceof Map<?, ?> map) {
            if (map.containsKey("incidentSite")) {
                Object role = map.get("incidentSite");
                if (!(role instanceof String name) || !roles.contains(name)) {
                    throw new IllegalArgumentException("Unknown incidentSite '" + role + "'.");
                }
                if (List.of("ref", "world", "w", "x", "y", "z", "d").stream().anyMatch(map::containsKey)) {
                    throw new IllegalArgumentException("incidentSite cannot be combined with coordinates or another location reference.");
                }
            }
            map.values().forEach(child -> validateSites(child, roles, regional));
        } else if (value instanceof List<?> list) {
            list.forEach(child -> validateSites(child, roles, regional));
        } else if (value instanceof String text) {
            RegionalRules.requireKnown(text, regional);
        }
    }

    private static Map<String, Object> copySection(ConfigurationSection section) {
        Map<String, Object> copy = new LinkedHashMap<>();
        section.getValues(false).forEach((key, value) -> copy.put(key, copyValue(value)));
        return copy;
    }

    private static Object copyValue(Object value) {
        if (value instanceof ConfigurationSection section) {
            return copySection(section);
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> copy = new LinkedHashMap<>();
            map.forEach((key, child) -> copy.put(key.toString(), copyValue(child)));
            return copy;
        }
        if (value instanceof List<?> list) {
            List<Object> copy = new ArrayList<>(list.size());
            list.forEach(child -> copy.add(copyValue(child)));
            return copy;
        }
        return value;
    }

    static Set<String> tags(List<String> values) {
        Set<String> tags = new LinkedHashSet<>();
        for (String value : values) {
            String tag = value.trim().toLowerCase(Locale.ROOT);
            requireKey(tag);
            tags.add(tag);
        }
        return Set.copyOf(tags);
    }

    private static void requireKey(String key) {
        if (!KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("Invalid incident identifier '" + key + "'.");
        }
    }

    static ConfigurationSection requiredSection(ConfigurationSection parent, String key) {
        ConfigurationSection section = parent.getConfigurationSection(key);
        if (section == null) {
            throw new IllegalArgumentException("Missing section '" + key + "'.");
        }
        return section;
    }

    static int bounded(ConfigurationSection section, String key, int fallback, int min, int max) {
        int value = section.getInt(key, fallback);
        if ((section.contains(key) && !section.isInt(key)) || value < min || value > max) {
            throw new IllegalArgumentException("'" + key + "' must be an integer between " + min + " and " + max + ".");
        }
        return value;
    }

    private static NamedLocation fixedPlace(String recipe, String role, ConfigurationSection at) {
        for (String axis : List.of("x", "y", "z")) {
            if (!(at.get(axis) instanceof Number)) throw new IllegalArgumentException("The fixed place of slot '" + role + "' needs " + axis + ".");
        }
        return new NamedLocation("fixed." + recipe + "." + role, at.getString("world", "Erethon"), at.getDouble("x"), at.getDouble("y"), at.getDouble("z"),
                (float) at.getDouble("yaw"), (float) at.getDouble("pitch"), "", "", 0);
    }

    /** @param at the only place it can be at, null if the tags decide */
    record Slot(Set<String> tags, int minimumDistance, int maximumDistance, NamedLocation at) {
    }
}
