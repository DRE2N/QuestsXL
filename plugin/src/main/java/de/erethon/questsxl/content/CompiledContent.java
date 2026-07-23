package de.erethon.questsxl.content;

import org.bukkit.configuration.file.YamlConfiguration;

public record CompiledContent(ContentSource source, YamlConfiguration document) {
}
