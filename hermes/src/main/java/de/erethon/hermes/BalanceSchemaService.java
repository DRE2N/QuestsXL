package de.erethon.hermes;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class BalanceSchemaService {

    public static final int SUPPORTED_SCHEMA_VERSION = 1;
    private static final List<String> RESOURCE_PATHS = List.of(
            "META-INF/erethon/balance-schema.json",
            "META-INF/erethon/balance-schema-spellbook.json"
    );
    private static final List<String> FALLBACK_SCHEMAS = List.of("Spellbook", "Aether", "Hecate", "Hephaestus");
    private static final Gson GSON = new Gson();

    private final Plugin hermes;

    public BalanceSchemaService(Plugin hermes) {
        this.hermes = hermes;
    }

    public Map<String, Object> catalog() {
        List<Map<String, Object>> schemas = new ArrayList<>();
        List<Map<String, Object>> warnings = new ArrayList<>();
        Set<String> loadedPlugins = new LinkedHashSet<>();

        for (Plugin plugin : Bukkit.getPluginManager().getPlugins()) {
            for (String resourcePath : RESOURCE_PATHS) {
                try (InputStream stream = plugin.getResource(resourcePath)) {
                    if (stream == null) {
                        continue;
                    }
                    Map<String, Object> schema = parse(stream, plugin.getName());
                    if (schema == null) {
                        continue;
                    }
                    String provider = pluginName(schema, plugin.getName()).toLowerCase();
                    if (loadedPlugins.add(provider)) {
                        schemas.add(schema);
                    }
                } catch (Exception exception) {
                    warnings.add(warning(plugin.getName(), "Could not load " + resourcePath + ": " + message(exception)));
                }
            }
        }

        for (String pluginName : FALLBACK_SCHEMAS) {
            if (loadedPlugins.contains(pluginName.toLowerCase())) {
                continue;
            }
            String fallbackPath = "balance-schemas/" + pluginName.toLowerCase() + ".json";
            try (InputStream stream = hermes.getResource(fallbackPath)) {
                if (stream == null) {
                    warnings.add(warning(pluginName, "No plugin-provided or Hermes fallback balance schema is available."));
                    continue;
                }
                Map<String, Object> schema = parse(stream, pluginName);
                if (schema != null) {
                    schemas.add(schema);
                    warnings.add(warning(pluginName, "Using the Hermes fallback schema because the installed plugin exposes no balance schema."));
                }
            } catch (Exception exception) {
                warnings.add(warning(pluginName, "Could not load fallback balance schema: " + message(exception)));
            }
        }

        return Map.of(
                "schemaVersion", SUPPORTED_SCHEMA_VERSION,
                "schemas", schemas,
                "warnings", warnings
        );
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> contentSchemas() {
        List<Map<String, Object>> result = new ArrayList<>();
        Object rawSchemas = catalog().get("schemas");
        if (!(rawSchemas instanceof List<?> schemas)) {
            return result;
        }
        for (Object rawSchema : schemas) {
            if (!(rawSchema instanceof Map<?, ?> schema)) {
                continue;
            }
            Object rawPlugin = schema.get("plugin");
            String plugin = rawPlugin == null ? "Unknown" : String.valueOf(rawPlugin);
            Object rawContentTypes = schema.get("contentTypes");
            if (!(rawContentTypes instanceof List<?> contentTypes)) {
                continue;
            }
            for (Object rawContentType : contentTypes) {
                if (!(rawContentType instanceof Map<?, ?> contentType)) {
                    continue;
                }
                Map<String, Object> normalized = new LinkedHashMap<>((Map<String, Object>) contentType);
                normalized.put("plugin", plugin);
                result.add(normalized);
            }
        }
        return result;
    }

    private Map<String, Object> parse(InputStream stream, String source) {
        JsonObject object = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        int version = object.has("schemaVersion") ? object.get("schemaVersion").getAsInt() : 0;
        if (version != SUPPORTED_SCHEMA_VERSION) {
            hermes.getLogger().warning("Ignoring " + source + " balance schema version " + version
                    + "; Hermes supports " + SUPPORTED_SCHEMA_VERSION + ".");
            return null;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> result = GSON.fromJson(object, LinkedHashMap.class);
        result.put("schemaVersion", version);
        return result;
    }

    private static String pluginName(Map<String, Object> schema, String fallback) {
        Object value = schema.get("plugin");
        return value == null ? fallback : String.valueOf(value);
    }

    private static Map<String, Object> warning(String source, String message) {
        return Map.of("source", source, "message", message);
    }

    private static String message(Throwable throwable) {
        return throwable.getMessage() == null ? throwable.toString() : throwable.getMessage();
    }
}
