package de.erethon.questsxl.common.script;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class QConfigurationSectionTest {

    @Test
    void stringArraysAcceptYamlListsScalarsAndCommaSeparatedValues() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                list:
                  - first
                  - second
                scalar: first
                compact: first, second
                """);
        QConfigurationSection config = new QConfigurationSection(yaml);

        assertArrayEquals(new String[]{"first", "second"}, config.getStringArray("list"));
        assertArrayEquals(new String[]{"first"}, config.getStringArray("scalar"));
        assertArrayEquals(new String[]{"first", "second"}, config.getStringArray("compact"));
    }
}
