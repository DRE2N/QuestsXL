package de.erethon.questsxl.content;

import de.erethon.questsxl.language.ComponentSyntax;
import de.erethon.questsxl.language.NamedTemplates;
import org.bukkit.configuration.ConfigurationSection;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Adapter between the language tree and Bukkit configuration consumers. */
public final class QxlDocuments {
    private QxlDocuments() {}

    public static boolean isYaml(String filename) {
        return filename.endsWith(".yml") || filename.endsWith(".yaml");
    }

    public static Map<String, Object> tree(ConfigurationSection section) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (section != null) section.getValues(false).forEach((key, value) -> result.put(key, value(value)));
        return result;
    }

    private static Object value(Object raw) {
        if (raw instanceof ConfigurationSection section) return tree(section);
        if (raw instanceof List<?> list) return list.stream().map(QxlDocuments::value).toList();
        return raw;
    }

    public static void prepare(ConfigurationSection document, Map<String, Object> templates) {
        replaceTree(document, NamedTemplates.expand(ComponentSyntax.normalize(tree(document)), templates));
    }

    static void replaceTree(ConfigurationSection document, Map<String, Object> tree) {
        for (String key : document.getKeys(false)) document.set(key, null);
        populate(document, tree);
    }

    public static void populate(ConfigurationSection section, Map<?, ?> values) {
        values.forEach((key, value) -> {
            String name = String.valueOf(key);
            if (value instanceof Map<?, ?> nested) populate(section.createSection(name), nested);
            else section.set(name, value);
        });
    }

    public static Object raw(ConfigurationSection section, String key) {
        return value(section.get(key));
    }
}
