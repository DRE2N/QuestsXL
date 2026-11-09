package de.erethon.hermes;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Static preview of literal stage-start spawns. Dynamic DSL paths remain live-only. */
final class ScriptedWavePreview {
    private static final int MAX_ROWS = 120;
    private static final int MAX_ACTIONS = 1000;

    private ScriptedWavePreview() {}

    static List<Stage> stages(ConfigurationSection event) {
        var stages = event.getConfigurationSection("stages");
        if (stages == null) return List.of();
        List<Stage> result = new ArrayList<>();
        boolean first = true;
        for (String key : stages.getKeys(false)) {
            var stage = stages.getConfigurationSection(key);
            if (stage == null) continue;
            List<Node> objectives = nodes(stage.get("objectives"));
            var timeline = new Timeline();
            if (first) timeline.read(event.get("onStart"), 0, 0);
            first = false;
            timeline.read(stage.get("onStart"), 0, 0);
            timeline.spawns.sort(Comparator.comparingLong(Spawn::atTicks));
            Integer timer = objectives.stream().filter(node -> node.type.equals("timer"))
                    .map(node -> number(node.value("time"), 60)).filter(time -> time != null && time > 0)
                    .min(Integer::compareTo).orElse(null);
            List<Goal> goals = new ArrayList<>();
            for (Node objective : objectives) {
                if (!objective.type.equals("kill_mob") || Boolean.parseBoolean(text(objective.value("optional")))) continue;
                Integer target = number(objective.value("goal"), 1);
                if (target == null || target < 1) continue;
                Object rawMobs = objective.value("mobs");
                if (rawMobs == null) rawMobs = objective.value("mob");
                List<String> mobs = rawMobs instanceof List<?> list ? list.stream().map(String::valueOf).toList()
                        : Arrays.stream(text(rawMobs).split(",")).map(String::trim).filter(id -> !id.isEmpty()).toList();
                if (mobs.isEmpty()) continue;
                long scheduled = timeline.spawns.stream()
                        .filter(spawn -> mobs.stream().anyMatch(id -> id.equalsIgnoreCase(spawn.mob())))
                        .filter(spawn -> timer == null || spawn.atTicks() < timer * 20L)
                        .mapToLong(Spawn::count).sum();
                goals.add(new Goal(mobs, target, scheduled));
            }
            if (!timeline.spawns.isEmpty() || !goals.isEmpty()) {
                result.add(new Stage(key, List.copyOf(timeline.spawns), goals, timer, timeline.limited));
            }
        }
        return List.copyOf(result);
    }

    private static final class Timeline {
        private final List<Spawn> spawns = new ArrayList<>();
        private int visited;
        private boolean limited;

        void read(Object actions, long at, int depth) {
            if (depth > 12 || visited >= MAX_ACTIONS) {
                limited = true;
                return;
            }
            for (Node node : nodes(actions)) {
                if (++visited > MAX_ACTIONS || spawns.size() >= MAX_ROWS) {
                    limited = true;
                    return;
                }
                // Conditional branches may spawn a different set of mobs on the server.
                if (node.value("conditions") != null) {
                    limited = true;
                    continue;
                }
                long finishAt = at;
                switch (node.type) {
                    case "spawn_mob" -> {
                        String id = text(node.value("mob"));
                        if (id.isEmpty()) id = text(node.value("id"));
                        Integer count = number(node.value("amount"), 1);
                        if (!id.isEmpty() && count != null && count > 0) spawns.add(new Spawn(at, id, count));
                        else limited = true;
                    }
                    case "repeat" -> {
                        Integer count = number(node.value("repetitions"), 1);
                        Integer delay = number(node.value("delay"), 0);
                        if (count == null || count < 0 || count > MAX_ROWS || delay == null || delay < 0) {
                            limited = true;
                            continue;
                        }
                        long interval = Math.max(1L, delay);
                        for (int i = 0; i < count && visited < MAX_ACTIONS && spawns.size() < MAX_ROWS; i++) {
                            read(node.value("actions"), at + delay + i * interval, depth + 1);
                        }
                        finishAt = at + delay + count * interval;
                    }
                    case "delay" -> {
                        Integer delay = number(node.value("duration"), 0);
                        if (delay == null || delay < 0) {
                            limited = true;
                            continue;
                        }
                        finishAt = at + delay * 20L;
                        read(node.value("actions"), finishAt, depth + 1);
                    }
                    default -> {
                        if (node.type.startsWith("call_") || node.value("actions") != null
                                || node.type.equals("spawner") || node.type.equals("stage")) limited = true;
                    }
                }
                if (node.value("runAfter") != null) read(node.value("runAfter"), finishAt, depth + 1);
            }
        }
    }

    private static List<Node> nodes(Object raw) {
        List<Node> result = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object entry : list) {
                if (entry instanceof String line) {
                    String[] parts = line.split(":", 2);
                    result.add(new Node(parts[0].trim(), parts.length == 2 ? parameters(parts[1]) : Map.of()));
                } else {
                    result.addAll(nodes(entry));
                }
            }
        } else if (raw instanceof ConfigurationSection section) {
            result.addAll(nodes(section.getValues(false)));
        } else if (raw instanceof Map<?, ?> map) {
            for (var entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey());
                Object value = entry.getValue();
                if (value instanceof List<?>) {
                    result.addAll(nodes(value));
                } else {
                    Map<?, ?> fields = value instanceof ConfigurationSection section ? section.getValues(false)
                            : value instanceof Map<?, ?> values ? values : value instanceof String line ? parameters(line) : Map.of();
                    result.add(new Node(fields.containsKey("type") ? text(fields.get("type")) : key, fields));
                }
            }
        }
        return result;
    }

    private static Map<String, String> parameters(String raw) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String parameter : raw.split(";")) {
            String[] pair = parameter.split("=", 2);
            if (pair.length == 2) result.put(pair[0].trim(), pair[1].trim());
        }
        return result;
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static Integer number(Object value, int fallback) {
        if (value == null) return fallback;
        try {
            return Integer.valueOf(text(value));
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private record Node(String type, Map<?, ?> fields) {
        Object value(String key) {
            return fields.get(key);
        }
    }

    record Spawn(long atTicks, String mob, int count) {}
    record Goal(List<String> mobs, int target, long listedSpawns) {}
    record Stage(String id, List<Spawn> spawns, List<Goal> goals, Integer timerSeconds, boolean partial) {}
}
