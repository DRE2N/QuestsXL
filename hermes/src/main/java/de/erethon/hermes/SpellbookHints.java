package de.erethon.hermes;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** What the values of spells, traits and effects change in game, as the plugin that runs them describes it. */
public final class SpellbookHints {

    public static final int SUPPORTED_SCHEMA_VERSION = 1;
    private static final String PROVIDER = "Hecate";
    private static final String RESOURCE_PATH = "META-INF/erethon/spellbook-hints.json";
    private static final Gson GSON = new Gson();

    private final Plugin hermes;
    private Plugin readFrom;
    private boolean read;
    private Map<String, Object> hints = Map.of();

    public SpellbookHints(Plugin hermes) {
        this.hermes = hermes;
    }

    /** @return the hints, or an empty map if the installed plugin has none. Read again once the plugin was reloaded. */
    public synchronized Map<String, Object> hints() {
        Plugin provider = Bukkit.getPluginManager().getPlugin(PROVIDER);
        if (!read || provider != readFrom) {
            hints = load(provider);
            readFrom = provider;
            read = true;
        }
        return hints;
    }

    private Map<String, Object> load(Plugin provider) {
        if (provider == null) {
            return Map.of();
        }
        try (InputStream stream = provider.getResource(RESOURCE_PATH)) {
            if (stream == null) {
                return Map.of();
            }
            JsonObject object = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            int version = object.has("schemaVersion") ? object.get("schemaVersion").getAsInt() : 0;
            if (version != SUPPORTED_SCHEMA_VERSION) {
                hermes.getLogger().warning("Ignoring the Spellbook hints of version " + version
                        + "; Hermes supports " + SUPPORTED_SCHEMA_VERSION + ".");
                return Map.of();
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> result = GSON.fromJson(object, LinkedHashMap.class);
            return result;
        } catch (Exception exception) {
            hermes.getLogger().warning("Could not load the Spellbook hints: " + exception);
            return Map.of();
        }
    }
}
