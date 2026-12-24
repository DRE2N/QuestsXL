package de.erethon.questsxl.simulation;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static de.erethon.questsxl.language.ComponentSyntax.SLOTS;

/** An action, condition or objective of a script, with everything inside of it. */
record ScriptNode(String type, String path, ConfigurationSection values, Map<String, List<ScriptNode>> slots) {

    static List<ScriptNode> list(ConfigurationSection owner, String key, String ownerPath) {
        ConfigurationSection section = owner.getConfigurationSection(key);
        if (section == null) return List.of();
        List<ScriptNode> result = new ArrayList<>();
        for (String id : section.getKeys(false)) {
            ConfigurationSection values = section.getConfigurationSection(id);
            if (values == null) continue;
            String path = (ownerPath.isEmpty() ? "" : ownerPath + ".") + key + "." + id;
            Map<String, List<ScriptNode>> slots = new LinkedHashMap<>();
            for (String slot : values.getKeys(false)) {
                if (SLOTS.contains(slot)) slots.put(slot, list(values, slot, path));
            }
            result.add(new ScriptNode(values.getString("type", id).toLowerCase(Locale.ROOT), path, values, slots));
        }
        return result;
    }

    List<ScriptNode> slot(String name) {
        return slots.getOrDefault(name, List.of());
    }

    String text(String key) {
        return values.isConfigurationSection(key) ? "" : values.getString(key, "").trim();
    }

    boolean flag(String key) {
        return values.getBoolean(key);
    }

    /** @return the lower-case ids under the first of the keys that is set */
    Set<String> ids(String... keys) {
        for (String key : keys) {
            Object value = values.get(key);
            List<?> entries = value instanceof List<?> list ? list : value instanceof String text ? List.of(text.split(",")) : List.of();
            Set<String> ids = new java.util.LinkedHashSet<>();
            for (Object entry : entries) {
                String id = String.valueOf(entry).trim().toLowerCase(Locale.ROOT);
                if (!id.isEmpty()) ids.add(id);
            }
            if (!ids.isEmpty()) return ids;
        }
        return Set.of();
    }

    void collect(List<ScriptNode> result) {
        result.add(this);
        slots.values().forEach(nodes -> nodes.forEach(node -> node.collect(result)));
    }
}
