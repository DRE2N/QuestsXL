package de.erethon.questsxl.livingworld.chain;

import org.bukkit.configuration.ConfigurationSection;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public record EventChain(String id, String entry, long transitionMillis, long cooldownMillis, long timeoutMillis,
                         Map<String, Step> steps) {
    public static final String RESET = "reset";

    public record Step(String success, String failure) {}

    public static EventChain read(String id, ConfigurationSection section, Set<String> events) {
        if (!id.matches("[a-zA-Z0-9_-]+")) throw new IllegalArgumentException("Invalid chain ID " + id);
        String entry = section.getString("entry", "");
        ConfigurationSection definitions = section.getConfigurationSection("steps");
        if (definitions == null) throw new IllegalArgumentException("Expected a steps mapping.");
        Map<String, Step> steps = new LinkedHashMap<>();
        for (String event : definitions.getKeys(false)) {
            if (event.equals(RESET) || !events.contains(event)) throw new IllegalArgumentException("Unknown chain event '" + event + "'.");
            ConfigurationSection step = definitions.getConfigurationSection(event);
            if (step == null) throw new IllegalArgumentException("Expected outcomes for " + event + ".");
            steps.put(event, new Step(step.getString("success", ""), step.getString("failure", "")));
        }
        if (!steps.containsKey(entry)) throw new IllegalArgumentException("Entry is not a chain step.");
        for (var step : steps.entrySet()) {
            validateTarget(steps, step.getKey(), step.getValue().success());
            validateTarget(steps, step.getKey(), step.getValue().failure());
        }
        Set<String> seen = new HashSet<>();
        Set<String> visiting = new HashSet<>();
        visit(entry, steps, visiting, seen);
        if (!seen.equals(steps.keySet())) {
            var unreachable = new java.util.LinkedHashSet<>(steps.keySet());
            unreachable.removeAll(seen);
            throw new IllegalArgumentException("Unreachable chain steps " + unreachable);
        }
        return new EventChain(id, entry, seconds(section, "transitionSeconds", 5, 0, 300),
                seconds(section, "cooldownSeconds", 300, 0, 86400),
                seconds(section, "timeoutSeconds", 600, 30, 7200), Map.copyOf(steps));
    }

    private static void validateTarget(Map<String, Step> steps, String event, String target) {
        if (!target.equals(RESET) && !steps.containsKey(target)) {
            throw new IllegalArgumentException("Unknown outcome '" + target + "' for " + event + ". Use a step ID or reset.");
        }
    }

    private static void visit(String event, Map<String, Step> steps, Set<String> visiting, Set<String> seen) {
        if (event.equals(RESET) || seen.contains(event)) return;
        if (!visiting.add(event)) throw new IllegalArgumentException("Chain cycle through " + event + ". Use reset to end the run.");
        Step step = steps.get(event);
        visit(step.success(), steps, visiting, seen);
        visit(step.failure(), steps, visiting, seen);
        visiting.remove(event);
        seen.add(event);
    }

    private static long seconds(ConfigurationSection section, String key, int fallback, int min, int max) {
        int value = section.getInt(key, fallback);
        if ((section.contains(key) && !section.isInt(key)) || value < min || value > max) {
            throw new IllegalArgumentException(key + " must be an integer between " + min + " and " + max + ".");
        }
        return value * 1000L;
    }
}
