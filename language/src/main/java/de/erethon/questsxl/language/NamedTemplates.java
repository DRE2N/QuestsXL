package de.erethon.questsxl.language;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public final class NamedTemplates {
    private static final Pattern ARGUMENT = Pattern.compile("\\$\\{([A-Za-z_][A-Za-z_0-9]*)}");
    private static final Pattern NAME = Pattern.compile("[A-Za-z_][A-Za-z_0-9-]*");
    private static final Pattern PARAMETER = Pattern.compile("[A-Za-z_][A-Za-z_0-9]*");
    private static final List<String> TYPES = List.of("number", "boolean", "location", "list",
            "text", "mob", "item", "event", "quest", "namedLocation");
    private static final int MAX_EXPANSIONS = 256;

    private NamedTemplates() {}

    public static Map<String, Object> expand(Map<String, Object> document, Map<String, Object> global) {
        Map<String, Object> templates = new LinkedHashMap<>(global);
        templates.putAll(map(document.get("templates")));
        Map<String, Object> body = new LinkedHashMap<>(document);
        body.remove("templates");
        return new Expander(templates).visit(body, "", new ArrayDeque<>());
    }

    /** Checks declarations even when no document calls them. */
    public static List<LanguageException> validateDefinitions(Object raw) {
        if (raw == null) return List.of();
        if (!(raw instanceof Map<?, ?> definitions)) {
            return List.of(new LanguageException("templates", "Expected a mapping of templates."));
        }
        List<LanguageException> problems = new ArrayList<>();
        definitions.forEach((id, definition) -> {
            try {
                validateDefinition(String.valueOf(id), definition);
            } catch (LanguageException exception) {
                problems.add(exception);
            }
        });
        return problems;
    }

    private static void validateDefinition(String id, Object raw) {
        String path = "templates." + id;
        if (!NAME.matcher(id).matches() || !(raw instanceof Map<?, ?>)) {
            throw new LanguageException(path, "Expected a template with a valid ID and a mapping body.");
        }
        Map<String, Object> definition = map(raw);
        if (!List.of("action", "condition", "objective").contains(String.valueOf(definition.getOrDefault("kind", "action")))) {
            throw new LanguageException(path + ".kind", "Choose action, condition, or objective.");
        }
        Object parameters = definition.get("parameters");
        if (definition.containsKey("parameters") && !(parameters instanceof Map<?, ?>)) {
            throw new LanguageException(path + ".parameters", "Expected a mapping of parameter declarations.");
        }
        Map<String, Object> samples = new LinkedHashMap<>();
        map(parameters).forEach((name, spec) -> {
            String fieldPath = path + ".parameters." + name;
            Map<String, Object> field = map(spec);
            String type = String.valueOf(field.getOrDefault("type", spec));
            if (!PARAMETER.matcher(name).matches() || !TYPES.contains(type)) {
                throw new LanguageException(fieldPath, "Expected a valid parameter name and a supported type.");
            }
            if (field.containsKey("default") && !matchesType(type, field.get("default"))) {
                throw new LanguageException(fieldPath + ".default", "Default value requires " + type + ".");
            }
            // Use the declared shape to catch structured values interpolated into text.
            samples.put(name, switch (type) {
                case "list" -> List.of();
                case "location" -> Map.of();
                default -> "sample";
            });
        });
        Object steps = definition.get("steps");
        String stepsPath = path + ".steps";
        Object sampleSteps = substitute(steps, samples, stepsPath);
        ComponentSyntax.slot(sampleSteps, stepsPath);
    }

    private static final class Expander {
        private final Map<String, Object> templates;
        private int count;

        Expander(Map<String, Object> templates) {
            this.templates = templates;
        }

        Map<String, Object> visit(Map<String, Object> input, String path, Deque<String> stack) {
            Map<String, Object> output = new LinkedHashMap<>();
            for (var entry : input.entrySet()) {
                String key = entry.getKey();
                String child = path.isEmpty() ? key : path + "." + key;
                Object value = entry.getValue();
                if (ComponentSyntax.SLOTS.contains(key) && value instanceof Map<?, ?> steps) {
                    output.put(key, expandSteps(steps, child, category(key), stack));
                } else if (key.equals("rewards") && value instanceof Map<?, ?> tiers) {
                    Map<String, Object> rewards = new LinkedHashMap<>();
                    tiers.forEach((tier, actions) -> rewards.put(String.valueOf(tier),
                            expandSteps(map(actions), child + "." + tier, "action", stack)));
                    output.put(key, rewards);
                } else if (value instanceof Map<?, ?> nested) {
                    output.put(key, visit(map(nested), child, stack));
                } else if (value instanceof List<?> list) {
                    List<Object> entries = new ArrayList<>();
                    for (Object element : list) {
                        entries.add(element instanceof Map<?, ?> nested ? visit(map(nested), child, stack) : element);
                    }
                    output.put(key, entries);
                } else {
                    output.put(key, value);
                }
            }
            return output;
        }

        private Map<String, Object> expandSteps(Map<?, ?> steps, String path, String expected, Deque<String> stack) {
            Map<String, Object> output = new LinkedHashMap<>();
            for (var entry : steps.entrySet()) {
                String key = String.valueOf(entry.getKey());
                String child = path + "." + key;
                Object value = entry.getValue();
                Map<String, Object> body = map(value);
                if (!"use_template".equals(body.get("type"))) {
                    ComponentSyntax.insert(output, key, value instanceof Map<?, ?> ? visit(body, child, stack) : value, child);
                    continue;
                }
                String name = String.valueOf(body.get("template"));
                Map<String, Object> template = map(templates.get(name));
                if (template.isEmpty()) throw new LanguageException(child, "Unknown template '" + name + "'.");
                if (stack.contains(name)) throw new LanguageException(child, "Template cycle " + stack + " -> " + name);
                if (++count > MAX_EXPANSIONS || stack.size() >= 16) {
                    throw new LanguageException(child, "Template expansion limit exceeded.");
                }
                if (!expected.equals(template.getOrDefault("kind", "action"))) {
                    throw new LanguageException(child, "Template '" + name + "' cannot be used in a " + expected + " slot.");
                }
                if (body.containsKey("arguments") && !(body.get("arguments") instanceof Map<?, ?>)) {
                    throw new LanguageException(child + ".arguments", "Expected a mapping of named arguments.");
                }
                Map<String, Object> values = arguments(template, map(body.get("arguments")), child);
                stack.addLast(name);
                var expanded = expandSteps(ComponentSyntax.slot(substitute(template.get("steps"), values, child), child), child, expected, stack);
                stack.removeLast();
                expanded.forEach((id, step) -> ComponentSyntax.insert(output, key + "--" + id, step, child));
            }
            return output;
        }
    }

    private static String category(String slot) {
        return switch (slot) {
            case "conditions", "startConditions" -> "condition";
            case "objectives" -> "objective";
            default -> "action";
        };
    }

    private static Map<String, Object> arguments(Map<String, Object> template, Map<String, Object> supplied, String path) {
        Map<String, Object> declared = map(template.get("parameters"));
        Map<String, Object> resolved = new LinkedHashMap<>();
        for (String key : supplied.keySet()) {
            if (!declared.containsKey(key)) throw new LanguageException(path, "Unknown template argument '" + key + "'.");
        }
        for (var parameter : declared.entrySet()) {
            String key = parameter.getKey();
            Map<String, Object> field = map(parameter.getValue());
            Object type = field.getOrDefault("type", parameter.getValue());
            Object value = supplied.getOrDefault(key, field.get("default"));
            if (!matchesType(String.valueOf(type), value)) {
                throw new LanguageException(path + ".arguments." + key, "Template argument '" + key + "' requires " + type + ".");
            }
            resolved.put(key, value);
        }
        return resolved;
    }

    private static boolean matchesType(String type, Object value) {
        return switch (type) {
            case "number" -> value instanceof Number number && Double.isFinite(number.doubleValue());
            case "boolean" -> value instanceof Boolean;
            case "location" -> value instanceof Map<?, ?>;
            case "list" -> value instanceof List<?>;
            case "text" -> value instanceof String;
            case "mob", "item", "event", "quest", "namedLocation" -> value instanceof String id && !id.isBlank();
            default -> false;
        };
    }

    private static Object substitute(Object node, Map<String, Object> values, String path) {
        if (node instanceof String text) {
            var match = ARGUMENT.matcher(text);
            if (match.matches()) return value(values, match.group(1), path);
            return match.replaceAll(result -> {
                Object replacement = value(values, result.group(1), path);
                if (replacement instanceof List<?> || replacement instanceof Map<?, ?>) {
                    throw new LanguageException(path, "Structured template values require a standalone placeholder.");
                }
                return java.util.regex.Matcher.quoteReplacement(String.valueOf(replacement));
            });
        }
        if (node instanceof List<?> list) {
            List<Object> result = new ArrayList<>();
            for (int index = 0; index < list.size(); index++) {
                Object element = list.get(index);
                Object key = element instanceof Map<?, ?> entry ? entry.get("key") : null;
                result.add(substitute(element, values, key instanceof String ? path + "." + key : path + "[" + index + "]"));
            }
            return result;
        }
        if (node instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((key, value) -> result.put(String.valueOf(key), substitute(value, values, path + "." + key)));
            return result;
        }
        return node;
    }

    private static Object value(Map<String, Object> values, String key, String path) {
        if (!values.containsKey(key)) throw new LanguageException(path, "Unknown template placeholder '${" + key + "}'.");
        return values.get(key);
    }

    private static Map<String, Object> map(Object raw) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (raw instanceof Map<?, ?> source) source.forEach((key, value) -> result.put(String.valueOf(key), value));
        return result;
    }
}
