package de.erethon.questsxl.livingworld.incident;

import de.erethon.questsxl.content.QxlDocuments;
import de.erethon.questsxl.language.ComponentSyntax;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;

/**
 * incidentPatterns.yml: stories that authors only have to fill in. A recipe names a pattern and its version, so that a
 * better version never changes what is already in the world. Versions stay in the file for as long as something uses them.
 */
public final class IncidentPatterns {

    public static final String FILE = "incidentPatterns.yml";
    public static final IncidentPatterns NONE = new IncidentPatterns(Map.of(), List.of());

    private static final java.util.regex.Pattern PLACEHOLDER = java.util.regex.Pattern.compile("\\[\\[\\s*([A-Za-z0-9_.]+)\\s*]]");
    private static final String WHEN = "$when";
    /** For a condition on something that is not a section itself. */
    private static final String VALUE = "$value";
    private static final Set<String> USE_KEYS = Set.of("pattern", "version", "values", "overrides");
    private static final Set<String> TYPES = Set.of("boolean", "choice", "number", "text", "translatable", "mob", "scenery", "route");

    /**
     * @param fallback  used if the parameter does not apply, or if there is no suggestion
     * @param suggested used if the parameter applies and the author sets nothing, null for the fallback
     * @param required whether the author has to choose if the parameter applies
     * @param when     the values of other parameters it applies to, empty for always
     * @param options  the values of a choice and what they are called
     */
    public record Parameter(String id, String type, String label, String help, Object fallback, Object suggested, boolean required, Map<String, Object> when,
                            Map<String, Object> options, int minimum, int maximum) {}

    /** @param examples complete sets of values by their name, to compare versions with */
    public record Version(int number, String changes, List<Parameter> parameters, Map<String, Object> examples, Map<String, Object> recipe) {}

    public record Pattern(String id, String name, String description, NavigableMap<Integer, Version> versions) {}

    private final Map<String, Pattern> patterns;
    private final List<String> errors;

    private IncidentPatterns(Map<String, Pattern> patterns, List<String> errors) {
        this.patterns = patterns;
        this.errors = errors;
    }

    public Map<String, Pattern> patterns() {
        return patterns;
    }

    public List<String> errors() {
        return errors;
    }

    static void saveDefault(File file, Plugin plugin) {
        if (!file.exists() && plugin.getResource(FILE) != null) plugin.saveResource(FILE, false);
    }

    static IncidentPatterns load(File file) {
        if (!file.isFile()) return NONE;
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (IOException | InvalidConfigurationException exception) {
            return new IncidentPatterns(Map.of(), List.of("Patterns — " + exception.getMessage()));
        }
        return read(yaml);
    }

    public static IncidentPatterns read(ConfigurationSection yaml) {
        Map<String, Pattern> patterns = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        ConfigurationSection definitions = yaml.getConfigurationSection("patterns");
        for (String id : definitions == null ? Set.<String>of() : definitions.getKeys(false)) {
            try {
                patterns.put(id, pattern(id, IncidentRecipe.requiredSection(definitions, id)));
            } catch (IllegalArgumentException exception) {
                errors.add("Pattern " + id + " — " + exception.getMessage());
            }
        }
        return new IncidentPatterns(java.util.Collections.unmodifiableMap(patterns), List.copyOf(errors));
    }

    /** @return what is wrong with the patterns themselves, also in their examples */
    public List<String> problems() {
        List<String> problems = new ArrayList<>(errors);
        for (Pattern pattern : patterns.values()) {
            for (Version version : pattern.versions().values()) {
                if (version.examples().isEmpty()) problems.add(pattern.id() + " version " + version.number() + " needs an example, so that later versions can be compared with it.");
                version.examples().forEach((name, values) -> {
                    try {
                        if (!(values instanceof Map<?, ?> map)) throw new IllegalArgumentException("Expected a mapping of values.");
                        IncidentRecipe.read("example", configuration(expand(pattern.id(), version.number(), map, Map.of())));
                    } catch (RuntimeException exception) {
                        problems.add(pattern.id() + " version " + version.number() + ", example '" + name + "': " + exception.getMessage());
                    }
                });
            }
        }
        return problems;
    }

    private static Pattern pattern(String id, ConfigurationSection config) {
        ConfigurationSection numbers = IncidentRecipe.requiredSection(config, "versions");
        TreeMap<Integer, Version> versions = new TreeMap<>();
        for (String key : numbers.getKeys(false)) {
            if (!key.matches("[1-9]\\d{0,3}")) throw new IllegalArgumentException("Versions are numbers from 1 on, not '" + key + "'.");
            versions.put(Integer.parseInt(key), version(Integer.parseInt(key), IncidentRecipe.requiredSection(numbers, key)));
        }
        if (versions.isEmpty()) throw new IllegalArgumentException("It needs a version.");
        return new Pattern(id, config.getString("displayName", id), config.getString("description", ""), versions);
    }

    private static Version version(int number, ConfigurationSection config) {
        ConfigurationSection definitions = config.getConfigurationSection("parameters");
        List<Parameter> parameters = new ArrayList<>();
        for (String id : definitions == null ? Set.<String>of() : definitions.getKeys(false)) {
            ConfigurationSection parameter = IncidentRecipe.requiredSection(definitions, id);
            String type = parameter.getString("type", "text");
            if (!TYPES.contains(type)) throw new IllegalArgumentException("Parameter " + id + " has the unknown type '" + type + "'.");
            parameters.add(new Parameter(id, type, parameter.getString("label", id), parameter.getString("help", ""), QxlDocuments.raw(parameter, "default"), QxlDocuments.raw(parameter, "suggested"),
                    parameter.getBoolean("required"), QxlDocuments.tree(parameter.getConfigurationSection("when")), QxlDocuments.tree(parameter.getConfigurationSection("options")),
                    parameter.getInt("min", 0), parameter.getInt("max", Integer.MAX_VALUE)));
        }
        return new Version(number, config.getString("changes", ""), List.copyOf(parameters), QxlDocuments.tree(config.getConfigurationSection("examples")),
                QxlDocuments.tree(IncidentRecipe.requiredSection(config, "recipe")));
    }

    // Filling in

    /** @return the recipe itself, or what the pattern makes of it */
    ConfigurationSection resolve(ConfigurationSection definition) {
        return definition.contains("pattern") ? configuration(expand(definition)) : definition;
    }

    /** @param use a recipe that names a pattern */
    public Map<String, Object> expand(ConfigurationSection use) {
        for (String key : use.getKeys(false)) {
            if (!USE_KEYS.contains(key)) throw new IllegalArgumentException("'" + key + "' belongs under overrides, because this recipe follows a pattern.");
        }
        if (!use.isInt("version")) throw new IllegalArgumentException("A recipe that follows a pattern needs its version.");
        return expand(use.getString("pattern"), use.getInt("version"), QxlDocuments.tree(use.getConfigurationSection("values")),
                QxlDocuments.tree(use.getConfigurationSection("overrides")));
    }

    public Map<String, Object> expand(String id, int number, Map<?, ?> values, Map<?, ?> overrides) {
        Pattern pattern = patterns.get(id);
        if (pattern == null) throw new IllegalArgumentException("There is no pattern '" + id + "'.");
        Version version = pattern.versions().get(number);
        if (version == null) throw new IllegalArgumentException("The pattern '" + id + "' has no version " + number + ".");
        Map<String, Object> filled = values(version, values);
        Map<String, Object> recipe = new LinkedHashMap<>();
        ((Map<?, ?>) fill(version.recipe(), filled)).forEach((key, value) -> recipe.put(String.valueOf(key), value));
        if (overrides.isEmpty()) return recipe;
        // Lists of steps become maps by their key, so that an override can change a single one.
        Map<String, Object> merged = ComponentSyntax.normalize(recipe);
        merge(merged, ComponentSyntax.normalize(overrides));
        return merged;
    }

    /** @return the value of every parameter, checked and with the defaults */
    static Map<String, Object> values(Version version, Map<?, ?> given) {
        Map<String, Object> result = new LinkedHashMap<>();
        Set<String> known = version.parameters().stream().map(Parameter::id).collect(java.util.stream.Collectors.toSet());
        given.keySet().stream().map(String::valueOf).filter(key -> !known.contains(key)).findFirst().ifPresent(key -> {
            throw new IllegalArgumentException("The pattern has no setting '" + key + "' in this version.");
        });
        for (Parameter parameter : version.parameters()) {
            boolean applies = matches(parameter.when(), result);
            Object value = applies ? given.get(parameter.id()) : null;
            if (value == null || value.equals("")) {
                if (applies && parameter.required()) throw new IllegalArgumentException("'" + parameter.label() + "' is missing.");
                value = applies && parameter.suggested() != null ? parameter.suggested() : parameter.fallback();
            } else check(parameter, value);
            result.put(parameter.id(), value == null ? "" : value);
        }
        return result;
    }

    private static void check(Parameter parameter, Object value) {
        boolean fits = switch (parameter.type()) {
            case "boolean" -> value instanceof Boolean;
            case "number" -> value instanceof Integer number && number >= parameter.minimum() && number <= parameter.maximum();
            case "choice" -> parameter.options().containsKey(String.valueOf(value));
            case "route" -> value instanceof Map<?, ?>;
            default -> value instanceof String;
        };
        if (!fits) throw new IllegalArgumentException("'" + parameter.label() + "' cannot be " + value + ".");
    }

    private static boolean matches(Map<?, ?> wanted, Map<String, Object> values) {
        return wanted.entrySet().stream().allMatch(entry -> {
            String value = String.valueOf(values.get(String.valueOf(entry.getKey())));
            return entry.getValue() instanceof List<?> list ? list.stream().map(String::valueOf).anyMatch(value::equals) : value.equals(String.valueOf(entry.getValue()));
        });
    }

    private static boolean isWanted(Object value, Map<String, Object> values) {
        return !(value instanceof Map<?, ?> map) || !(map.get(WHEN) instanceof Map<?, ?> wanted) || matches(wanted, values);
    }

    private static Object fill(Object value, Map<String, Object> values) {
        if (value instanceof Map<?, ?> map) {
            if (map.containsKey(VALUE)) return fill(map.get(VALUE), values);
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((key, child) -> {
                if (!key.equals(WHEN) && isWanted(child, values)) result.put(String.valueOf(key), fill(child, values));
            });
            return result;
        }
        if (value instanceof List<?> list) return list.stream().filter(child -> isWanted(child, values)).map(child -> fill(child, values)).toList();
        if (!(value instanceof String text)) return value;
        Matcher whole = PLACEHOLDER.matcher(text.strip());
        if (whole.matches()) return find(whole.group(1), values);
        return PLACEHOLDER.matcher(text).replaceAll(found -> Matcher.quoteReplacement(String.valueOf(find(found.group(1), values))));
    }

    private static Object find(String path, Map<String, Object> values) {
        Object value = values;
        for (String part : path.split("\\.")) {
            value = value instanceof Map<?, ?> map ? map.get(part) : null;
        }
        if (value == null) throw new IllegalArgumentException(path.contains(".") ? "'" + path.replace(".", ": ") + "' is not on the map yet." : "The pattern uses '" + path + "', which is not one of its settings.");
        return value;
    }

    @SuppressWarnings("unchecked")
    private static void merge(Map<String, Object> target, Map<?, ?> changes) {
        changes.forEach((key, value) -> {
            String name = String.valueOf(key);
            if (value instanceof Map<?, ?> map && target.get(name) instanceof Map<?, ?> existing) {
                Map<String, Object> copy = new LinkedHashMap<>((Map<String, Object>) existing);
                merge(copy, map);
                target.put(name, copy);
            } else target.put(name, value);
        });
    }

    public static YamlConfiguration configuration(Map<?, ?> values) {
        YamlConfiguration result = new YamlConfiguration();
        QxlDocuments.populate(result, values);
        return result;
    }
}
