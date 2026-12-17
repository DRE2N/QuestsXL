package de.erethon.questsxl.livingworld;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Expands one event file into several playable events. The base file is written once; every entry under
 * {@code variants} is a partial copy of the event whose maps are merged into the base and whose other values
 * replace it. {@code {{name}}} placeholders in any text are filled from the merged {@code variables} map.
 * A file without variants yields itself, with its placeholders filled.
 */
public final class EventVariants {

    public static final String VARIANTS = "variants";
    public static final String VARIABLES = "variables";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([A-Za-z0-9_.-]+)\\s*}}");
    private static final Pattern VARIANT_ID = Pattern.compile("[A-Za-z0-9_-]+");

    public record Variant(String id, YamlConfiguration configuration, Set<String> unresolved) {
    }

    private EventVariants() {
    }

    public static boolean hasVariants(ConfigurationSection configuration) {
        return configuration.isConfigurationSection(VARIANTS)
                && !configuration.getConfigurationSection(VARIANTS).getKeys(false).isEmpty();
    }

    public static List<Variant> expand(String baseId, ConfigurationSection configuration) {
        Map<String, Object> base = toMap(configuration);
        base.remove(VARIANTS);
        List<Variant> result = new ArrayList<>();
        if (!hasVariants(configuration)) {
            result.add(build(baseId, base));
            return result;
        }
        ConfigurationSection variants = configuration.getConfigurationSection(VARIANTS);
        for (String key : variants.getKeys(false)) {
            Map<String, Object> merged = deepCopy(base);
            if (variants.isConfigurationSection(key)) merge(merged, toMap(variants.getConfigurationSection(key)));
            result.add(build(baseId + "_" + key, merged));
        }
        return result;
    }

    public static List<String> validate(ConfigurationSection configuration) {
        List<String> problems = new ArrayList<>();
        if (configuration.contains(VARIANTS) && !configuration.isConfigurationSection(VARIANTS)) {
            problems.add("'variants' must map variant ids to overrides.");
            return problems;
        }
        if (configuration.contains(VARIABLES) && !configuration.isConfigurationSection(VARIABLES)) {
            problems.add("'variables' must map names to values.");
        }
        if (hasVariants(configuration)) {
            ConfigurationSection variants = configuration.getConfigurationSection(VARIANTS);
            for (String key : variants.getKeys(false)) {
                if (!VARIANT_ID.matcher(key).matches()) problems.add("Variant id '" + key + "' may only use letters, digits, '_' and '-'.");
                if (!variants.isConfigurationSection(key)) problems.add("Variant '" + key + "' must be a map of overrides.");
            }
        }
        for (Variant variant : expand("event", configuration)) {
            if (!variant.unresolved().isEmpty()) {
                problems.add((hasVariants(configuration) ? "Variant '" + variant.id().substring("event_".length()) + "'" : "Event")
                        + " uses undefined variables: " + String.join(", ", variant.unresolved()));
            }
        }
        return problems;
    }

    private static Variant build(String id, Map<String, Object> merged) {
        Map<String, String> variables = new LinkedHashMap<>();
        if (merged.get(VARIABLES) instanceof Map<?, ?> map) {
            map.forEach((key, value) -> variables.put(String.valueOf(key), value == null ? "" : String.valueOf(value)));
        }
        Set<String> unresolved = new LinkedHashSet<>();
        Object filled = substitute(merged, variables, unresolved);
        YamlConfiguration configuration = new YamlConfiguration();
        write(configuration, (Map<?, ?>) filled);
        return new Variant(id, configuration, unresolved);
    }

    private static Object substitute(Object value, Map<String, String> variables, Set<String> unresolved) {
        if (value instanceof String text) {
            Matcher matcher = PLACEHOLDER.matcher(text);
            StringBuilder out = new StringBuilder();
            while (matcher.find()) {
                String replacement = variables.get(matcher.group(1));
                if (replacement == null) {
                    unresolved.add(matcher.group(1));
                    replacement = matcher.group();
                }
                matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
            }
            matcher.appendTail(out);
            return out.toString();
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> copy = new LinkedHashMap<>();
            map.forEach((key, child) -> copy.put(String.valueOf(key),
                    VARIABLES.equals(key) ? child : substitute(child, variables, unresolved)));
            return copy;
        }
        if (value instanceof List<?> list) {
            List<Object> copy = new ArrayList<>(list.size());
            list.forEach(child -> copy.add(substitute(child, variables, unresolved)));
            return copy;
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    private static void merge(Map<String, Object> target, Map<String, Object> override) {
        override.forEach((key, value) -> {
            Object existing = target.get(key);
            if (existing instanceof Map<?, ?> existingMap && value instanceof Map<?, ?> valueMap) {
                merge((Map<String, Object>) existingMap, (Map<String, Object>) valueMap);
            } else {
                target.put(key, deepCopy(value));
            }
        });
    }

    private static Map<String, Object> toMap(ConfigurationSection section) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (String key : section.getKeys(false)) {
            Object value = section.get(key);
            map.put(key, value instanceof ConfigurationSection child ? toMap(child) : normalize(value));
        }
        return map;
    }

    private static Object normalize(Object value) {
        if (value instanceof ConfigurationSection section) return toMap(section);
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> copy = new LinkedHashMap<>();
            map.forEach((key, child) -> copy.put(String.valueOf(key), normalize(child)));
            return copy;
        }
        if (value instanceof List<?> list) {
            List<Object> copy = new ArrayList<>(list.size());
            list.forEach(child -> copy.add(normalize(child)));
            return copy;
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    private static <T> T deepCopy(T value) {
        return (T) normalize(value);
    }

    private static void write(ConfigurationSection target, Map<?, ?> values) {
        values.forEach((key, value) -> {
            String path = String.valueOf(key);
            if (value instanceof Map<?, ?> map) write(target.createSection(path), map);
            else target.set(path, value);
        });
    }
}
