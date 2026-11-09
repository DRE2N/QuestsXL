package de.erethon.hermes;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class BalanceResourceContractTest {

    @Test
    void bundledSchemasUseTheSupportedContract() throws Exception {
        for (String plugin : List.of("spellbook", "aether", "hecate", "hephaestus")) {
            try (var stream = getClass().getResourceAsStream("/balance-schemas/" + plugin + ".json")) {
                assertNotNull(stream, plugin);
                JsonObject schema = JsonParser.parseReader(
                        new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
                assertEquals(BalanceSchemaService.SUPPORTED_SCHEMA_VERSION,
                        schema.get("schemaVersion").getAsInt(), plugin);
                assertFalse(schema.getAsJsonArray("contentTypes").isEmpty(), plugin);
            }
        }
    }

    @Test
    void defaultProfilesContainBothTargetModes() throws Exception {
        try (var stream = getClass().getResourceAsStream("/default-balance.yml")) {
            assertNotNull(stream);
            String yaml = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            YamlConfiguration configuration = new YamlConfiguration();
            configuration.loadFromString(yaml);
            assertEquals(1, configuration.getInt("version"));
            assertFalse(configuration.getConfigurationSection("profiles").getKeys(false).isEmpty());
            for (String id : configuration.getConfigurationSection("profiles").getKeys(false)) {
                assertNotNull(configuration.getConfigurationSection("profiles." + id + ".pvp.caster.attributes"));
                assertNotNull(configuration.getConfigurationSection("profiles." + id + ".pve.caster.attributes"));
            }
        }
    }
}
