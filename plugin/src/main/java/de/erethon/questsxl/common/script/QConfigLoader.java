package de.erethon.questsxl.common.script;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.QComponent;
import de.erethon.questsxl.common.QRegistry;
import de.erethon.questsxl.content.QxlDocuments;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.language.ComponentSyntax;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public final class QConfigLoader {
    private QConfigLoader() {}

    public static Set<? extends QComponent> load(QComponent parent, String slot, ConfigurationSection section,
                                                  QRegistry<?> registry, String source) {
        if (!section.contains(slot)) return Set.of();
        String origin = source == null || source.isBlank() ? "unknown" : source;
        Set<QComponent> loaded = new LinkedHashSet<>();
        Map<String, Object> entries;
        try {
            entries = ComponentSyntax.slot(QxlDocuments.raw(section, slot), slot);
        } catch (IllegalArgumentException exception) {
            report(slot, origin, exception);
            return loaded;
        }
        for (var entry : entries.entrySet()) {
            String key = entry.getKey();
            String path = slot + (key.startsWith("@") ? key : "." + key);
            path = path.replaceAll("@(\\d+)", "[$1]");
            try {
                if (!(entry.getValue() instanceof Map<?, ?> body)) {
                    throw new IllegalArgumentException("Unexpanded component " + key);
                }
                String type = String.valueOf(body.get("type"));
                if (!registry.isValid(type)) throw new IllegalArgumentException("Unknown component type " + type);
                ConfigurationSection config = new MemoryConfiguration().createSection(key);
                QxlDocuments.populate(config, body);
                QComponent component = registry.get(type);
                component.setParent(parent);
                component.setComponentPath(path);
                component.load(new QConfigurationSection(config, origin));
                loaded.add(component);
            } catch (RuntimeException exception) {
                report(path, origin, exception);
            }
        }
        return loaded;
    }

    private static void report(String path, String source, RuntimeException exception) {
        QuestsXL.get().addRuntimeError(new FriendlyError(path, "Failed to load " + path,
                exception.getMessage(), source + " · " + path).addStacktrace(exception.getStackTrace()));
    }
}
