package de.erethon.hermes;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class HermesBalanceService {

    private static final Set<String> NON_BALANCE_LEAVES = Set.of(
            "version", "dataversion", "weight", "priority", "modelid", "custommodeldata"
    );
    private static final List<String> BALANCE_TERMS = List.of(
            "damage", "health", "heal", "cooldown", "duration", "range", "radius", "speed",
            "chance", "stacks", "energy", "cost", "multiplier", "advantage", "resistance",
            "armor", "regen", "interval", "delay", "threshold", "knockback", "velocity", "xp"
    );

    private final HermesContentService contentService;
    private final BalanceSchemaService schemaService;

    public HermesBalanceService(Hermes plugin, HermesContentService contentService, BalanceSchemaService schemaService) {
        this.contentService = contentService;
        this.schemaService = schemaService;
        ensureDefaultProfileFile(plugin);
    }

    HermesBalanceService(HermesContentService contentService, BalanceSchemaService schemaService) {
        this.contentService = contentService;
        this.schemaService = schemaService;
    }

    List<Map<String, Object>> extractForTest(Map<String, Object> schema, String type, String path, String yaml)
            throws Exception {
        YamlConfiguration configuration = new YamlConfiguration();
        configuration.loadFromString(yaml);
        List<Map<String, Object>> rows = new ArrayList<>();
        extract(schema, type, path, configuration, rows, new ArrayList<>());
        applyDerivedMetrics(rows, defaultProfiles().getFirst());
        return rows;
    }

    public Map<String, Object> catalog() {
        Map<String, Object> schemas = schemaService.catalog();
        Map<String, Object> result = new LinkedHashMap<>(schemas);
        result.put("profiles", profiles());
        result.put("contentTypes", schemaService.contentSchemas());
        return result;
    }

    public Map<String, Object> snapshot(String profileId) {
        return snapshot(profileId, Map.of());
    }

    Map<String, Object> profile(String profileId) {
        return selectProfile(profiles(), profileId);
    }

    List<Map<String, Object>> extractFile(Map<String, Object> schema, String type, String path, String yaml,
                                          List<Map<String, Object>> warnings) {
        YamlConfiguration configuration = new YamlConfiguration();
        try {
            configuration.loadFromString(yaml);
        } catch (Exception exception) {
            warnings.add(warning(type + "/" + path, "Invalid YAML: " + message(exception)));
            return List.of();
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        extract(schema, type, path, configuration, rows, warnings);
        rows.sort(Comparator.comparing(row -> String.valueOf(row.get("field"))));
        return rows;
    }

    void applyPageMetrics(List<Map<String, Object>> rows, Map<String, Object> profile) {
        applyDerivedMetrics(rows, profile);
    }

    public Map<String, Object> preview(String profileId, List<Map<String, String>> items) {
        Map<String, String> overlays = new HashMap<>();
        for (Map<String, String> item : items) {
            String type = item.getOrDefault("type", "");
            String path = item.getOrDefault("path", "");
            overlays.put(key(type, path), item.getOrDefault("yaml", ""));
        }
        Map<String, Object> before = snapshot(profileId, Map.of());
        Map<String, Object> after = snapshot(profileId, overlays);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> beforeRows = (List<Map<String, Object>>) before.getOrDefault("rows", List.of());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> afterRows = (List<Map<String, Object>>) after.getOrDefault("rows", List.of());
        Map<String, Double> oldValues = new HashMap<>();
        beforeRows.forEach(row -> oldValues.put(String.valueOf(row.get("id")), number(row.get("value"), 0)));
        List<Map<String, Object>> changes = afterRows.stream()
                .filter(row -> oldValues.containsKey(String.valueOf(row.get("id"))))
                .filter(row -> Double.compare(oldValues.get(String.valueOf(row.get("id"))),
                        number(row.get("value"), 0)) != 0)
                .map(row -> {
                    Map<String, Object> change = new LinkedHashMap<>(row);
                    double previous = oldValues.get(String.valueOf(row.get("id")));
                    double value = number(row.get("value"), 0);
                    change.put("previousValue", previous);
                    change.put("delta", value - previous);
                    change.put("deltaPercent", previous == 0 ? null : ((value - previous) / Math.abs(previous)) * 100.0);
                    return change;
                })
                .toList();
        return Map.of(
                "profile", after.get("profile"),
                "before", beforeRows,
                "after", afterRows,
                "changes", changes,
                "warnings", after.getOrDefault("warnings", List.of())
        );
    }

    private Map<String, Object> snapshot(String requestedProfile, Map<String, String> overlays) {
        List<Map<String, Object>> profileList = profiles();
        Map<String, Object> profile = selectProfile(profileList, requestedProfile);
        List<Map<String, Object>> rows = new ArrayList<>();
        List<Map<String, Object>> warnings = new ArrayList<>();

        for (Map<String, Object> contentSchema : schemaService.contentSchemas()) {
            String typeId = String.valueOf(contentSchema.getOrDefault("id", ""));
            HermesContentType type;
            try {
                type = HermesContentType.byId(typeId);
            } catch (IllegalArgumentException exception) {
                warnings.add(warning(typeId, "Unknown Hermes content type in balance schema."));
                continue;
            }
            try {
                for (Map<String, Object> item : contentService.listItems(type)) {
                    String path = String.valueOf(item.getOrDefault("path", ""));
                    String yaml = overlays.get(key(typeId, path));
                    if (yaml == null) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> read = contentService.read(type, path);
                        yaml = String.valueOf(read.getOrDefault("yaml", ""));
                    }
                    if (yaml.isBlank()) {
                        continue;
                    }
                    YamlConfiguration configuration = new YamlConfiguration();
                    try {
                        configuration.loadFromString(yaml);
                    } catch (Exception exception) {
                        warnings.add(warning(typeId + "/" + path, "Invalid YAML: " + message(exception)));
                        continue;
                    }
                    extract(contentSchema, typeId, path, configuration, rows, warnings);
                }
            } catch (Exception exception) {
                warnings.add(warning(typeId, "Could not build balance snapshot: " + message(exception)));
            }
        }

        applyDerivedMetrics(rows, profile);
        rows.sort(Comparator
                .comparing((Map<String, Object> row) -> String.valueOf(row.get("plugin")))
                .thenComparing(row -> String.valueOf(row.get("type")))
                .thenComparing(row -> String.valueOf(row.get("path")))
                .thenComparing(row -> String.valueOf(row.get("field"))));
        return Map.of(
                "profile", profile,
                "rows", rows,
                "warnings", warnings,
                "generatedAt", System.currentTimeMillis()
        );
    }

    private void extract(Map<String, Object> schema, String type, String path, YamlConfiguration configuration,
                         List<Map<String, Object>> rows, List<Map<String, Object>> warnings) {
        String plugin = String.valueOf(schema.getOrDefault("plugin", "Unknown"));
        String kind = String.valueOf(schema.getOrDefault("kind", type));
        List<String> extractors = stringList(schema.get("extractors"));
        if (extractors.contains("spellbook")) {
            extractSpellbook(plugin, type, kind, path, configuration, rows);
        }
        if (extractors.contains("aether")) {
            extractAether(plugin, type, kind, path, configuration, rows);
        }
        if (extractors.contains("numeric")) {
            extractNumeric(plugin, type, kind, path, configuration, rows, Set.of());
        }
        if (extractors.contains("hephaestusItem")) {
            extractHephaestusItem(plugin, type, kind, path, configuration, rows, warnings);
        }
    }

    private void extractSpellbook(String plugin, String type, String kind, String path,
                                  YamlConfiguration configuration, List<Map<String, Object>> rows) {
        ConfigurationSection coefficients = configuration.getConfigurationSection("coefficients");
        if (coefficients != null) {
            for (String side : List.of("players", "entities")) {
                ConfigurationSection sideSection = coefficients.getConfigurationSection(side);
                if (sideSection != null) {
                    extractCoefficientSection(plugin, type, kind, path, side, sideSection,
                            new ArrayList<>(List.of("coefficients", side)), rows);
                }
            }
            for (String key : coefficients.getKeys(false)) {
                if ("players".equals(key) || "entities".equals(key)) {
                    continue;
                }
                Object value = coefficients.get(key);
                if (value instanceof Number number) {
                    Map<String, Object> row = row(plugin, type, kind, path,
                            List.of("coefficients", key), shortName(key), "scaling",
                            "coefficient", number.doubleValue(), true);
                    row.put("side", "both");
                    row.put("metric", "default");
                    row.put("attribute", key);
                    row.put("modeled", true);
                    rows.add(row);
                }
            }
        }
        extractNumeric(plugin, type, kind, path, configuration, rows, Set.of("coefficients"));
    }

    private void extractCoefficientSection(String plugin, String type, String kind, String path, String side,
                                           ConfigurationSection section, List<Object> yamlPath,
                                           List<Map<String, Object>> rows) {
        for (String key : section.getKeys(false)) {
            Object value = section.get(key);
            List<Object> childPath = append(yamlPath, key);
            if (value instanceof Number number) {
                String attribute = key;
                String metric = yamlPath.size() > 2 ? String.valueOf(yamlPath.get(yamlPath.size() - 1)) : "default";
                Map<String, Object> row = row(plugin, type, kind, path, childPath,
                        metric + " / " + shortName(attribute), category(metric), "coefficient",
                        number.doubleValue(), true);
                row.put("side", side);
                row.put("metric", metric);
                row.put("attribute", attribute);
                row.put("modeled", true);
                rows.add(row);
            } else if (value instanceof ConfigurationSection child) {
                extractCoefficientSection(plugin, type, kind, path, side, child, childPath, rows);
            }
        }
    }

    private void extractAether(String plugin, String type, String kind, String path,
                               YamlConfiguration configuration, List<Map<String, Object>> rows) {
        extractNumeric(plugin, type, kind, path, configuration, rows, Set.of());
        extractEncodedLists(plugin, type, kind, path, configuration, "", rows);
    }

    private void extractEncodedLists(String plugin, String type, String kind, String path,
                                     ConfigurationSection section, String prefix, List<Map<String, Object>> rows) {
        for (String key : section.getKeys(false)) {
            Object value = section.get(key);
            String child = prefix.isBlank() ? key : prefix + "." + key;
            if (value instanceof ConfigurationSection nested) {
                extractEncodedLists(plugin, type, kind, path, nested, child, rows);
                continue;
            }
            if (!(value instanceof List<?> list) || (!child.startsWith("ai.") && !child.startsWith("spells."))) {
                continue;
            }
            for (int index = 0; index < list.size(); index++) {
                Object raw = list.get(index);
                if (!(raw instanceof String encoded) || !encoded.contains(";")) {
                    continue;
                }
                String[] tokens = encoded.split(";", -1);
                String command = command(tokens);
                for (int tokenIndex = 0; tokenIndex < tokens.length; tokenIndex++) {
                    Double numeric = parseNumber(tokens[tokenIndex]);
                    if (numeric == null || tokenIndex == 0 || (tokenIndex == 1 && !isNumber(tokens[0]))) {
                        continue;
                    }
                    List<Object> editPath = new ArrayList<>(pathParts(child));
                    editPath.add(index);
                    Map<String, Object> row = row(plugin, type, kind, path, editPath,
                            command + " arg " + tokenIndex, category(command), unit(command),
                            numeric, true);
                    row.put("field", child + "[" + index + "]." + tokenIndex);
                    row.put("modeled", false);
                    row.put("edit", Map.of(
                            "kind", "semicolon",
                            "path", pathParts(child),
                            "index", index,
                            "token", tokenIndex
                    ));
                    rows.add(row);
                }
            }
        }
    }

    private void extractNumeric(String plugin, String type, String kind, String path,
                                YamlConfiguration configuration, List<Map<String, Object>> rows,
                                Set<String> excludedRoots) {
        for (Map.Entry<String, Object> entry : configuration.getValues(true).entrySet()) {
            String field = entry.getKey();
            String attribute = attributeFromPath(configuration, field);
            if (!(entry.getValue() instanceof Number number) || excludedRoots.stream().anyMatch(field::startsWith)
                    || (!isBalanceField(field) && !isBalanceField(attribute))) {
                continue;
            }
            String leaf = leaf(field);
            Map<String, Object> row = row(plugin, type, kind, path, pathParts(field),
                    humanize(leaf), category(field), unit(field), number.doubleValue(), true);
            row.put("level", levelFromPath(field));
            row.put("attribute", attribute);
            row.put("modeled", isModeledField(field));
            rows.add(row);
        }
    }

    private void extractHephaestusItem(String plugin, String type, String kind, String path,
                                       YamlConfiguration configuration, List<Map<String, Object>> rows,
                                       List<Map<String, Object>> warnings) {
        String tags = String.join(" ", configuration.getStringList("tags")).toLowerCase(Locale.ROOT);
        String category = String.valueOf(configuration.get("category.en", configuration.get("category.de", "")))
                .toLowerCase(Locale.ROOT);
        String patch = configuration.getString("patch", "");
        boolean combatTagged = tags.contains("equipment") || tags.contains("weapon") || tags.contains("armor")
                || category.contains("weapon") || category.contains("armor") || category.contains("waffe")
                || category.contains("rüstung") || patch.contains("\"minecraft:food\"")
                || patch.contains("\"minecraft:attribute_modifiers\"");
        if (!combatTagged) {
            return;
        }
        String vanilla = configuration.getString("vanilla", "");
        JsonObject patchObject = parseJsonObject(patch);
        JsonObject vanillaObject = parseJsonObject(vanilla);
        JsonElement modifiers = component(patchObject, "minecraft:attribute_modifiers");
        boolean editable = modifiers != null;
        if (modifiers == null) {
            modifiers = component(vanillaObject, "minecraft:attribute_modifiers");
        }
        if (modifiers != null && modifiers.isJsonArray()) {
            JsonArray array = modifiers.getAsJsonArray();
            for (int index = 0; index < array.size(); index++) {
                if (!array.get(index).isJsonObject()) {
                    continue;
                }
                JsonObject modifier = array.get(index).getAsJsonObject();
                if (!modifier.has("amount") || !modifier.get("amount").isJsonPrimitive()) {
                    continue;
                }
                String attribute = modifier.has("type") ? modifier.get("type").getAsString() : "attribute";
                Map<String, Object> row = row(plugin, type, kind, path, List.of("patch"),
                        shortName(attribute), category(attribute), "points",
                        modifier.get("amount").getAsDouble(), editable);
                row.put("attribute", attribute);
                row.put("modeled", true);
                row.put("field", "attribute_modifiers[" + index + "].amount");
                if (editable) {
                    row.put("edit", Map.of(
                            "kind", "json",
                            "path", List.of("patch"),
                            "jsonPath", List.of("minecraft:attribute_modifiers", index, "amount")
                    ));
                } else {
                    row.put("note", "Inherited from the vanilla/base item snapshot; add a patch override to edit.");
                }
                rows.add(row);
            }
        }
        extractFoodComponent(plugin, type, kind, path, patchObject, rows);
        if (rows.stream().noneMatch(row -> type.equals(row.get("type")) && path.equals(row.get("path")))
                && (tags.contains("equipment") || tags.contains("weapon") || tags.contains("armor"))) {
            warnings.add(warning(type + "/" + path, "Combat-tagged item has no numeric balance fields."));
        }
    }

    private void extractFoodComponent(String plugin, String type, String kind, String path,
                                      JsonObject patch, List<Map<String, Object>> rows) {
        JsonElement foodElement = component(patch, "minecraft:food");
        if (foodElement == null || !foodElement.isJsonObject()) {
            return;
        }
        JsonObject food = foodElement.getAsJsonObject();
        for (String field : List.of("nutrition", "saturation")) {
            if (!food.has(field) || !food.get(field).isJsonPrimitive()) {
                continue;
            }
            Map<String, Object> row = row(plugin, type, kind, path, List.of("patch"),
                    humanize(field), "support", "points", food.get(field).getAsDouble(), true);
            row.put("field", "food." + field);
            row.put("modeled", true);
            row.put("edit", Map.of(
                    "kind", "json",
                    "path", List.of("patch"),
                    "jsonPath", List.of("minecraft:food", field)
            ));
            rows.add(row);
        }
    }

    private void applyDerivedMetrics(List<Map<String, Object>> rows, Map<String, Object> profile) {
        Map<String, Double> cooldowns = new HashMap<>();
        for (Map<String, Object> row : rows) {
            if (String.valueOf(row.get("field")).toLowerCase(Locale.ROOT).endsWith("cooldown")) {
                double cooldown = number(row.get("value"), 0);
                cooldowns.put(key(String.valueOf(row.get("type")), String.valueOf(row.get("path"))),
                        "seconds".equals(row.get("unit")) ? cooldown : cooldown / 20.0);
            }
        }
        for (Map<String, Object> row : rows) {
            Map<String, Object> derived = new LinkedHashMap<>();
            double value = number(row.get("value"), 0);
            String attribute = String.valueOf(row.getOrDefault("attribute", ""));
            String metric = String.valueOf(row.getOrDefault("metric", row.get("field"))).toLowerCase(Locale.ROOT);
            if ("coefficient".equals(row.get("unit"))) {
                String profileSide = "players".equals(row.get("side")) ? "pvp" : "pve";
                Map<String, Double> attributes = profileAttributes(profile, profileSide);
                double base = attributes.getOrDefault(attribute, attributes.getOrDefault(shortName(attribute), 0.0));
                double output = base * value;
                derived.put("profileAttribute", base);
                derived.put("output", output);
                double cooldown = cooldowns.getOrDefault(key(String.valueOf(row.get("type")),
                        String.valueOf(row.get("path"))), 0.0);
                if (cooldown > 0 && (metric.contains("damage") || metric.contains("heal"))) {
                    derived.put("perSecond", output / cooldown);
                }
            } else if (attribute.contains("max_health") || String.valueOf(row.get("field")).contains("max_health")) {
                derived.put("durability", value);
            } else if (metric.contains("damage") || attribute.contains("advantage")) {
                derived.put("pressure", value);
            } else if (String.valueOf(row.get("kind")).equals("item")
                    || String.valueOf(row.get("kind")).equals("upgrade")) {
                derived.put("equipmentContribution", value);
            }
            row.put("derived", derived);
            String field = String.valueOf(row.get("field")).toLowerCase(Locale.ROOT);
            boolean expectedRangeOutlier = (field.contains("chance") && (value < 0 || value > 100))
                    || ((field.contains("cooldown") || field.contains("duration") || field.contains("range")
                    || field.contains("health")) && value < 0);
            row.put("outlier", expectedRangeOutlier);
        }
        markCohortOutliers(rows);
    }

    private static void markCohortOutliers(List<Map<String, Object>> rows) {
        Map<String, List<Map<String, Object>>> cohorts = new HashMap<>();
        for (Map<String, Object> row : rows) {
            String cohort = row.get("type") + ":" + row.get("kind") + ":" + leaf(String.valueOf(row.get("field")))
                    + ":" + row.getOrDefault("side", "both") + ":" + row.getOrDefault("level", "");
            cohorts.computeIfAbsent(cohort, ignored -> new ArrayList<>()).add(row);
        }
        for (List<Map<String, Object>> cohort : cohorts.values()) {
            if (cohort.size() < 3) {
                continue;
            }
            double average = cohort.stream().mapToDouble(row -> Math.abs(number(row.get("value"), 0))).average().orElse(0);
            if (average == 0) {
                continue;
            }
            for (Map<String, Object> row : cohort) {
                double magnitude = Math.abs(number(row.get("value"), 0));
                if (magnitude > average * 2.0 || (magnitude > 0 && magnitude < average * 0.5)) {
                    row.put("outlier", true);
                }
            }
        }
    }

    private List<Map<String, Object>> profiles() {
        File file = HermesContentType.BALANCE_PROFILES.root();
        if (!file.exists()) {
            return defaultProfiles();
        }
        YamlConfiguration configuration = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection profiles = configuration.getConfigurationSection("profiles");
        if (profiles == null) {
            return defaultProfiles();
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (String id : profiles.getKeys(false)) {
            ConfigurationSection section = profiles.getConfigurationSection(id);
            if (section == null) {
                continue;
            }
            Map<String, Object> profile = new LinkedHashMap<>();
            profile.put("id", id);
            profile.put("label", section.getString("label", humanize(id)));
            profile.put("level", section.getInt("level", 1));
            profile.put("pvp", sectionToMap(section.getConfigurationSection("pvp")));
            profile.put("pve", sectionToMap(section.getConfigurationSection("pve")));
            result.add(profile);
        }
        return result.isEmpty() ? defaultProfiles() : result;
    }

    private static Map<String, Object> selectProfile(List<Map<String, Object>> profiles, String requested) {
        if (requested != null && !requested.isBlank()) {
            for (Map<String, Object> profile : profiles) {
                if (requested.equalsIgnoreCase(String.valueOf(profile.get("id")))) {
                    return profile;
                }
            }
        }
        return profiles.getFirst();
    }

    private static List<Map<String, Object>> defaultProfiles() {
        return List.of(profile("level_1", 1, 37, 10, 398), profile("level_5", 5, 89, 20, 930), profile("level_10", 10, 254, 30, 2217),
                profile("level_15", 15, 357, 40, 3222), profile("level_20", 20, 739, 50, 5452));
    }

    private static Map<String, Object> profile(String id, int level, double attack, double healing, double health) {
        Map<String, Object> attributes = Map.of(
                "minecraft:advantage_physical", attack,
                "minecraft:advantage_magical", attack,
                "minecraft:stat_healingpower", healing,
                "minecraft:stat_healing_power", healing,
                "minecraft:max_health", health
        );
        return Map.of(
                "id", id,
                "label", "Level " + level,
                "level", level,
                "pvp", Map.of("caster", Map.of("attributes", attributes), "target", Map.of("attributes", attributes)),
                "pve", Map.of("caster", Map.of("attributes", attributes), "target", Map.of("attributes", attributes))
        );
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Double> profileAttributes(Map<String, Object> profile, String side) {
        Map<String, Double> result = new HashMap<>();
        Object rawSide = profile.get(side);
        if (!(rawSide instanceof Map<?, ?> sideMap)) {
            return result;
        }
        Object rawCaster = sideMap.get("caster");
        if (!(rawCaster instanceof Map<?, ?> caster)) {
            return result;
        }
        Object rawAttributes = caster.get("attributes");
        if (!(rawAttributes instanceof Map<?, ?> attributes)) {
            return result;
        }
        attributes.forEach((key, value) -> {
            if (value instanceof Number number) {
                result.put(String.valueOf(key), number.doubleValue());
            }
        });
        return result;
    }

    private static Map<String, Object> sectionToMap(ConfigurationSection section) {
        if (section == null) {
            return Map.of();
        }
        Map<String, Object> result = new LinkedHashMap<>();
        for (String key : section.getKeys(false)) {
            Object value = section.get(key);
            result.put(key, value instanceof ConfigurationSection nested ? sectionToMap(nested) : value);
        }
        return result;
    }

    private static Map<String, Object> row(String plugin, String type, String kind, String path,
                                           List<Object> editPath, String label, String category, String unit,
                                           double value, boolean editable) {
        String field = editPath.stream().map(String::valueOf).reduce((left, right) -> left + "." + right).orElse("");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", type + ":" + path + ":" + field);
        result.put("plugin", plugin);
        result.put("type", type);
        result.put("kind", kind);
        result.put("path", path);
        result.put("group", group(path));
        result.put("field", field);
        result.put("label", label);
        result.put("category", category);
        // Skills count their cooldown in seconds, everything else in ticks.
        result.put("unit", kind.equals("spell") && field.equals("cooldown") ? "seconds" : unit);
        result.put("value", value);
        result.put("editable", editable);
        if (editable) {
            result.put("edit", Map.of("kind", "yaml", "path", editPath));
        }
        return result;
    }

    private static boolean isBalanceField(String field) {
        String normalized = field.toLowerCase(Locale.ROOT);
        String leaf = leaf(normalized);
        if (NON_BALANCE_LEAVES.contains(leaf)) {
            return false;
        }
        return BALANCE_TERMS.stream().anyMatch(normalized::contains);
    }

    private static boolean isModeledField(String field) {
        String normalized = field.toLowerCase(Locale.ROOT);
        return normalized.contains("damage") || normalized.contains("health") || normalized.contains("heal")
                || normalized.contains("cooldown") || normalized.contains("advantage")
                || normalized.contains("resistance") || normalized.contains("armor");
    }

    private static String attributeFromPath(YamlConfiguration configuration, String field) {
        String parent = field.contains(".") ? field.substring(0, field.lastIndexOf('.')) : "";
        String configured = parent.isBlank() ? "" : configuration.getString(parent + ".id", "");
        return configured.isBlank() ? leaf(field) : configured;
    }

    private static Integer levelFromPath(String field) {
        String[] parts = field.split("\\.");
        if (parts.length > 1 && "leveling".equals(parts[0])) {
            try {
                return Integer.parseInt(parts[1]);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static JsonObject parseJsonObject(String value) {
        try {
            JsonElement element = JsonParser.parseString(value == null || value.isBlank() ? "{}" : value);
            return element.isJsonObject() ? element.getAsJsonObject() : new JsonObject();
        } catch (Exception ignored) {
            return new JsonObject();
        }
    }

    private static JsonElement component(JsonObject object, String key) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return null;
        }
        return object.get(key);
    }

    private static List<String> stringList(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().map(String::valueOf).toList();
    }

    private static List<Object> pathParts(String path) {
        List<Object> result = new ArrayList<>();
        for (String part : path.split("\\.")) {
            result.add(part);
        }
        return result;
    }

    private static List<Object> append(List<Object> values, Object value) {
        List<Object> result = new ArrayList<>(values);
        result.add(value);
        return result;
    }

    private static String key(String type, String path) {
        return type.toLowerCase(Locale.ROOT) + ":" + path.replace('\\', '/').toLowerCase(Locale.ROOT);
    }

    private static String leaf(String path) {
        int separator = path.lastIndexOf('.');
        return separator < 0 ? path : path.substring(separator + 1);
    }

    private static String group(String path) {
        String normalized = path.replace('\\', '/');
        int slash = normalized.indexOf('/');
        return slash < 0 ? "root" : normalized.substring(0, slash);
    }

    private static String shortName(String value) {
        int colon = value.indexOf(':');
        return colon < 0 ? value : value.substring(colon + 1);
    }

    private static String humanize(String value) {
        return value.replace('_', ' ').replace('-', ' ');
    }

    private static String category(String value) {
        String normalized = value.toLowerCase(Locale.ROOT);
        if (normalized.contains("damage") || normalized.contains("advantage") || normalized.contains("attack")) return "offense";
        if (normalized.contains("health") || normalized.contains("armor") || normalized.contains("resistance")) return "durability";
        if (normalized.contains("heal") || normalized.contains("regen")) return "support";
        if (normalized.contains("cooldown") || normalized.contains("chance") || normalized.contains("interval")) return "cadence";
        if (normalized.contains("speed") || normalized.contains("velocity")) return "mobility";
        if (normalized.contains("range") || normalized.contains("radius")) return "range";
        if (normalized.contains("energy") || normalized.contains("cost")) return "resource";
        return "mechanic";
    }

    private static String unit(String value) {
        String normalized = value.toLowerCase(Locale.ROOT);
        if (normalized.contains("cooldown") || normalized.contains("duration") || normalized.contains("interval")
                || normalized.contains("delay")) return "ticks";
        if (normalized.contains("chance") || normalized.contains("percent") || normalized.contains("threshold")) return "percent";
        if (normalized.contains("range") || normalized.contains("radius")) return "blocks";
        if (normalized.contains("multiplier")) return "multiplier";
        return "points";
    }

    private static String command(String[] tokens) {
        if (tokens.length == 0) {
            return "encoded value";
        }
        return isNumber(tokens[0]) && tokens.length > 1 ? tokens[1] : tokens[0];
    }

    private static boolean isNumber(String value) {
        return parseNumber(value) != null;
    }

    private static Double parseNumber(String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static double number(Object value, double fallback) {
        return value instanceof Number number ? number.doubleValue() : fallback;
    }

    private static Map<String, Object> warning(String source, String message) {
        return Map.of("source", source, "message", message);
    }

    private static String message(Throwable throwable) {
        return throwable.getMessage() == null ? throwable.toString() : throwable.getMessage();
    }

    private static void ensureDefaultProfileFile(Hermes plugin) {
        File file = HermesContentType.BALANCE_PROFILES.root();
        if (file.exists()) {
            return;
        }
        try (InputStream stream = plugin.getResource("default-balance.yml")) {
            if (stream == null) {
                return;
            }
            Files.createDirectories(file.toPath().getParent());
            Files.copy(stream, file.toPath());
        } catch (IOException exception) {
            plugin.getLogger().warning("Could not create plugins/docs/balance.yml: " + message(exception));
        }
    }
}
