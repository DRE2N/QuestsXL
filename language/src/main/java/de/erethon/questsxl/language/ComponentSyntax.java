package de.erethon.questsxl.language;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Normalizes ordered authoring syntax into a stable keyed component tree. */
public final class ComponentSyntax {
    public static final Set<String> SLOTS = Set.of("actions", "conditions", "objectives", "onStart", "onFinish",
            "onUpdate", "startConditions", "onComplete", "onFail", "onSuccess", "onConditionFail",
            "onProgress", "onExpire", "runAfter", "completionRewards");
    private static final Pattern ARGUMENT = Pattern.compile("^\\s*([a-zA-Z_][a-zA-Z_0-9-]*)\\s*=\\s*(.*)$", Pattern.DOTALL);
    private static final Pattern LOCALE = Pattern.compile("[a-z]{2}(?:[-_][a-zA-Z]{2})?");
    private static final Set<String> TEXT_FIELDS = Set.of("message", "display", "displayText", "title", "subtitle", "text");

    private ComponentSyntax() {}

    public static Map<String, Object> normalize(Map<?, ?> source) {
        return normalizeMap(source, "");
    }

    private static Map<String, Object> normalizeMap(Map<?, ?> input, String path) {
        if (path.length() > 4096) throw new LanguageException(path, "Document nesting limit exceeded.");
        Map<String, Object> result = new LinkedHashMap<>();
        for (var entry : input.entrySet()) {
            String key = String.valueOf(entry.getKey());
            String child = path.isEmpty() ? key : path + "." + key;
            Object value = entry.getValue();
            if ((key.equals("templates") && path.isEmpty())
                    || (key.equals("arguments") && "use_template".equals(input.get("type")))) {
                result.put(key, value);
            } else if (key.equals("stages") && value instanceof List<?> entries) {
                result.put(key, stages(entries, child));
            } else if (SLOTS.contains(key) && (value instanceof List<?> || value instanceof Map<?, ?>)) {
                result.put(key, slot(value, child));
            } else if (key.equals("rewards") && value instanceof Map<?, ?> tiers) {
                Map<String, Object> rewards = new LinkedHashMap<>();
                tiers.forEach((tier, actions) -> rewards.put(String.valueOf(tier), slot(actions, child + "." + tier)));
                result.put(key, rewards);
            } else if (value instanceof Map<?, ?> map) {
                result.put(key, normalizeMap(map, child));
            } else if (value instanceof List<?> list) {
                List<Object> values = new ArrayList<>();
                for (int index = 0; index < list.size(); index++) {
                    Object element = list.get(index);
                    values.add(element instanceof Map<?, ?> map ? normalizeMap(map, child + "[" + index + "]") : element);
                }
                result.put(key, values);
            } else {
                result.put(key, value);
            }
        }
        return result;
    }

    private static Map<String, Object> stages(List<?> entries, String path) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Object entry : entries) {
            if (!(entry instanceof Map<?, ?> stage) || !(stage.get("id") instanceof Number id)
                    || id.doubleValue() != id.intValue()) {
                throw new LanguageException(path, "Each stage needs an integer id.");
            }
            Map<String, Object> body = new LinkedHashMap<>(normalizeMap(stage, path + "." + id.intValue()));
            body.remove("id");
            insert(result, String.valueOf(id.intValue()), body, path);
        }
        return result;
    }

    public static Map<String, Object> slot(Object input, String path) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (input instanceof Map<?, ?> map) {
            for (var entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey());
                if (entry.getValue() instanceof List<?> list) {
                    slot(list, path + "." + key).forEach((id, body) -> insert(result, key + id, body, path));
                } else if (key.startsWith("call_")) {
                    result.put(key, entry.getValue()); // Legacy macro expansion runs before activation.
                } else {
                    insert(result, key, component(key, entry.getValue(), path + "." + key), path);
                }
            }
        } else if (input instanceof List<?> list) {
            for (int index = 0; index < list.size(); index++) {
                Object entry = list.get(index);
                String nodePath = path + "[" + index + "]";
                if (entry instanceof String line) {
                    String[] parts = line.split(":", 2);
                    String type = parts[0].trim();
                    insert(result, "@" + index, component(type, parts.length > 1 ? parts[1] : "", nodePath), path);
                } else if (entry instanceof Map<?, ?> map && map.get("key") instanceof String key
                        && map.get("type") instanceof String type) {
                    Map<Object, Object> body = new LinkedHashMap<>(map);
                    body.remove("key");
                    insert(result, key, component(type, body, path + "." + key), path);
                } else if (entry instanceof Map<?, ?> map && map.size() == 1) {
                    var pair = map.entrySet().iterator().next();
                    insert(result, "@" + index, component(String.valueOf(pair.getKey()), pair.getValue(), nodePath), path);
                } else {
                    throw new LanguageException(nodePath, "Expected a component with key and type.");
                }
            }
        } else {
            throw new LanguageException(path, "Expected a component list or mapping.");
        }
        return result;
    }

    private static Map<String, Object> component(String type, Object value, String path) {
        Map<String, Object> body = new LinkedHashMap<>();
        if (type.isBlank()) throw new LanguageException(path, "A component type is required.");
        body.put("type", type);
        if (value instanceof Map<?, ?> map) body.putAll(normalizeMap(map, path));
        else if (value instanceof String text) body.putAll(compact(type, text));
        else if (value != null) body.put(type, value);
        return body;
    }

    public static Map<String, Object> compact(String type, String input) {
        Map<String, Object> values = new LinkedHashMap<>();
        var initial = ARGUMENT.matcher(input.trim());
        if (TEXT_FIELDS.contains(type) && initial.matches() && LOCALE.matcher(initial.group(1)).matches()) {
            values.put(type, input.trim());
            return values;
        }
        String current = null;
        for (String segment : input.trim().split(";", -1)) {
            var argument = ARGUMENT.matcher(segment);
            if (argument.matches() && !(current != null && TEXT_FIELDS.contains(current)
                    && LOCALE.matcher(argument.group(1)).matches())) {
                current = argument.group(1);
                values.put(current, scalar(argument.group(2).stripTrailing()));
            } else if (current != null && !segment.isBlank()) {
                values.put(current, values.get(current) + ";" + segment);
            } else if (current == null && !segment.isBlank()) {
                current = type;
                values.put(current, segment.trim());
            }
        }
        return values;
    }

    private static Object scalar(String value) {
        if (value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false")) return Boolean.valueOf(value);
        if (value.matches("-?(?:0|[1-9]\\d*)")) {
            try {
                long number = Long.parseLong(value);
                if (number >= Integer.MIN_VALUE && number <= Integer.MAX_VALUE) return (int) number;
                return number;
            } catch (NumberFormatException ignored) { return value; }
        }
        if (value.matches("-?(?:0|[1-9]\\d*)\\.\\d+")) {
            double number = Double.parseDouble(value);
            if (Double.isFinite(number)) return number;
        }
        return value;
    }

    static void insert(Map<String, Object> entries, String key, Object value, String path) {
        if (key.isBlank() || key.contains(".") || entries.containsKey(key)) {
            throw new LanguageException(path, "Duplicate or invalid key '" + key + "'.");
        }
        entries.put(key, value);
    }
}
