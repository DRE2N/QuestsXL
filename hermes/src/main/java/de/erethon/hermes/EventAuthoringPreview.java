package de.erethon.hermes;

import de.erethon.questsxl.livingworld.defense.DefensePlan;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

final class EventAuthoringPreview {
    private EventAuthoringPreview() {}

    static Result preview(String yaml, Integer requestedSeed, Map<String, Object> validation) {
        return preview(yaml, requestedSeed, validation, Map.of());
    }

    static Result preview(String yaml, Integer requestedSeed, Map<String, Object> validation, Map<String, Object> templates) {
        YamlConfiguration event = new YamlConfiguration();
        try {
            event.loadFromString(yaml);
        } catch (InvalidConfigurationException exception) {
            return new Result(validation, List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        }

        try {
            de.erethon.questsxl.content.QxlDocuments.prepare(event, templates);
        } catch (IllegalArgumentException ignored) {
            // Show the compiler diagnostics even if the preview cannot expand the draft.
        }
        List<Defense> defenses = new ArrayList<>();
        List<Transition> transitions = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        scan(event, "", null, requestedSeed, defenses, transitions);
        List<RewardTier> rewards = rewards(event);
        List<String> outcomes = List.of("Success", "Failure");
        if (defenses.isEmpty()) {
            notes.add("Scripted estimates show literal stage-start spawns. Conditions, objective callbacks, and external spawners can change the live result.");
        }
        var stages = event.getConfigurationSection("stages");
        boolean onlyDefense = stages != null && stages.getKeys(false).size() == 1 && defenses.size() == 1
                && !yaml.contains("event_participation") && !yaml.contains("call_");
        if (onlyDefense) {
            Defense defense = defenses.getFirst();
            for (RewardTier reward : rewards) {
                if (reward.threshold() > defense.maximumKills()) {
                    notes.add("Reward tier " + reward.threshold() + " is above the maximum participation from this defense.");
                } else if (reward.threshold() > defense.plan().killGoal()) {
                    notes.add("Reward tier " + reward.threshold() + " cannot be reached with this seed by one player.");
                }
            }
        }
        return new Result(validation, defenses, ScriptedWavePreview.stages(event), rewards, outcomes, transitions, notes);
    }

    private static void scan(Object value, String path, String trigger, Integer seed,
                             List<Defense> defenses, List<Transition> transitions) {
        if (value instanceof ConfigurationSection section) {
            if ("timed_defense".equals(section.getString("type")) || "timed_defense".equals(section.getName())) {
                try {
                    var definition = DefensePlan.read(section);
                    int planSeed = seed != null ? seed : definition.seed() == null ? 0 : definition.seed();
                    defenses.add(new Defense(path, definition.minimumKills(), definition.maximumKills(),
                            definition.seed() != null, definition.plan(planSeed)));
                } catch (DefensePlan.InvalidDefinition ignored) {
                    // The content compiler returns the field-specific error.
                }
            }
            if (trigger != null && ("start_event".equals(section.getString("type")) || "start_event".equals(section.getName()))) {
                addTransition(trigger, section.getString("event"), path, transitions);
            }
            for (String key : section.getKeys(false)) {
                scan(section.get(key), path.isEmpty() ? key : path + "." + key, triggerFor(key, path, trigger),
                        seed, defenses, transitions);
            }
        } else if (value instanceof List<?> entries) {
            for (int i = 0; i < entries.size(); i++) {
                scan(entries.get(i), path + "[" + i + "]", trigger, seed, defenses, transitions);
            }
        } else if (value instanceof Map<?, ?> entries) {
            if (trigger != null && ("start_event".equals(entries.get("type")) || path.endsWith(".start_event"))
                    && entries.get("event") instanceof String target) {
                addTransition(trigger, target, path, transitions);
            }
            for (var entry : entries.entrySet()) {
                String key = String.valueOf(entry.getKey());
                scan(entry.getValue(), path + "." + key, triggerFor(key, path, trigger), seed, defenses, transitions);
            }
        } else if (trigger != null && value instanceof String line) {
            String body = line.startsWith("start_event:") ? line.substring("start_event:".length())
                    : path.endsWith(".start_event") ? line : "";
            for (String parameter : body.split(";")) {
                String[] pair = parameter.trim().split("=", 2);
                if (pair.length == 2 && pair[0].trim().equals("event")) addTransition(trigger, pair[1], path, transitions);
            }
        }
    }

    private static String triggerFor(String key, String parent, String fallback) {
        return switch (key) {
            case "onStart" -> parent.isEmpty() ? "Start" : "Stage start";
            case "onFinish" -> parent.isEmpty() ? "Success" : "Stage finish";
            case "onExpire" -> "Deadline";
            case "onFail" -> "Failure";
            default -> fallback;
        };
    }

    private static void addTransition(String trigger, String target, String path, List<Transition> transitions) {
        if (target != null && !target.isBlank()) transitions.add(new Transition(trigger, target.trim(), path));
    }

    private static List<RewardTier> rewards(ConfigurationSection event) {
        var section = event.getConfigurationSection("rewards");
        if (section == null) return List.of();
        List<RewardTier> rewards = new ArrayList<>();
        for (String key : section.getKeys(false)) {
            try {
                Object value = section.get(key);
                int actions = value instanceof ConfigurationSection group ? group.getKeys(false).size()
                        : value instanceof List<?> list ? list.size() : 0;
                rewards.add(new RewardTier(Integer.parseInt(key), actions));
            } catch (NumberFormatException ignored) {
                // Existing event validation is responsible for authored syntax.
            }
        }
        rewards.sort(Comparator.comparingInt(RewardTier::threshold));
        return rewards;
    }

    record Result(Map<String, Object> validation, List<Defense> defenses, List<ScriptedWavePreview.Stage> scriptedStages, List<RewardTier> rewards,
                  List<String> outcomes, List<Transition> transitions, List<String> notes) {}
    record Defense(String path, int minimumKills, int maximumKills, boolean fixedSeed, DefensePlan plan) {}
    record RewardTier(int threshold, int actions) {}
    record Transition(String trigger, String target, String path) {}
}
