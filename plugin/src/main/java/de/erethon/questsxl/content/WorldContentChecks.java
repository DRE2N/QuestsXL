package de.erethon.questsxl.content;

import de.erethon.questsxl.livingworld.EventBudget;
import de.erethon.questsxl.livingworld.EventParticipationProfile;
import de.erethon.questsxl.livingworld.EventSelector;
import de.erethon.questsxl.livingworld.EventVariants;
import de.erethon.questsxl.livingworld.chain.EventChain;
import de.erethon.questsxl.livingworld.incident.IncidentPatterns;
import de.erethon.questsxl.livingworld.incident.IncidentValidation;
import de.erethon.questsxl.location.NamedLocation;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class WorldContentChecks {
    private WorldContentChecks() {}

    /** Replaces the recipes that follow a pattern by what the pattern makes of them. */
    static void expandPatterns(List<CompiledContent> documents, List<CompiledContent> definitions, List<ContentDiagnostic> diagnostics) {
        IncidentPatterns patterns = IncidentPatterns.NONE;
        for (CompiledContent content : definitions) {
            patterns = IncidentPatterns.read(content.document());
            for (String problem : patterns.problems()) diagnostics.add(ContentDiagnostic.error("QXL-PATTERN", problem, content.source(), "patterns"));
        }
        for (CompiledContent content : documents) {
            var recipes = content.source().kind() == ContentKind.INCIDENTS ? content.document().getConfigurationSection("recipes") : null;
            if (recipes == null) continue;
            for (String id : List.copyOf(recipes.getKeys(false))) {
                var use = recipes.getConfigurationSection(id);
                if (use == null || !use.contains("pattern")) continue;
                try {
                    Map<String, Object> expanded = patterns.expand(use);
                    recipes.set(id, null);
                    QxlDocuments.populate(recipes.createSection(id), expanded);
                } catch (IllegalArgumentException exception) {
                    recipes.set(id, null);
                    diagnostics.add(ContentDiagnostic.error("QXL-PATTERN-USE", exception.getMessage(), content.source(), "recipes." + id));
                }
            }
        }
    }

    static void validate(List<CompiledContent> documents, List<ContentDiagnostic> diagnostics,
                         List<ContentReference> references) {
        Set<String> events = new HashSet<>();
        Set<String> chainMembers = new HashSet<>();
        Set<String> profiles = new HashSet<>();
        List<NamedLocation> locations = new ArrayList<>();
        for (CompiledContent content : documents) {
            switch (content.source().kind()) {
                case EVENT -> events.add(content.source().id());
                case NAMED_LOCATION -> readSites(content, locations);
                case PARTICIPATION_PROFILES -> readProfiles(content, profiles, diagnostics);
                default -> {}
            }
        }
        Set<String> selectable = new HashSet<>();
        for (CompiledContent content : documents) {
            if (content.source().kind() == ContentKind.EVENT) {
                selectable.add(content.source().id().toLowerCase(Locale.ROOT));
                var variants = content.document().getConfigurationSection(EventVariants.VARIANTS);
                if (variants != null) variants.getKeys(false).forEach(id -> selectable.add((content.source().id() + "_" + id).toLowerCase(Locale.ROOT)));
            }
            var recipes = content.source().kind() == ContentKind.INCIDENTS ? content.document().getConfigurationSection("recipes") : null;
            if (recipes != null) recipes.getKeys(false).forEach(id -> selectable.add(id.toLowerCase(Locale.ROOT)));
        }
        for (CompiledContent content : documents) {
            if (content.source().kind() != ContentKind.MACRO) validateSelectors(content, content.document(), "", selectable, diagnostics);
        }
        for (CompiledContent content : documents) {
            switch (content.source().kind()) {
                case EVENT_CHAINS -> validateChains(content, events, chainMembers, diagnostics, references);
                case INCIDENTS -> IncidentValidation.validate(content.document(), locations, (path, message) ->
                        diagnostics.add(ContentDiagnostic.error("QXL-INCIDENT", message, content.source(), path)));
                case EVENT -> {
                    validateEvent(content, content.document(), "", profiles, diagnostics);
                    validateCoordinates(content, content.document(), "", true, diagnostics);
                }
                case QUEST -> {
                    if (content.source().id().equalsIgnoreCase("periodicQuests")) {
                        validatePeriodicQuests(content, references, diagnostics);
                    } else {
                        validateCoordinates(content, content.document(), "", false, diagnostics);
                    }
                }
                case INTERACTION -> validateCoordinates(content, content.document(), "", false, diagnostics);
                default -> {}
            }
            if (content.source().kind() == ContentKind.INCIDENTS) {
                ConfigurationSection recipes = content.document().getConfigurationSection("recipes");
                if (recipes == null) continue;
                for (String id : recipes.getKeys(false)) {
                    var event = recipes.getConfigurationSection(id + ".event");
                    if (event != null) {
                        validateEvent(content, event, "recipes." + id + ".event.", profiles, diagnostics);
                        validateCoordinates(content, event, "recipes." + id + ".event.", true, diagnostics);
                    }
                }
            }
        }
    }

    private static void validatePeriodicQuests(CompiledContent content, List<ContentReference> references,
                                               List<ContentDiagnostic> diagnostics) {
        ConfigurationSection doc = content.document();
        for (String period : List.of("daily", "weekly")) {
            ConfigurationSection section = doc.getConfigurationSection(period);
            if (section == null) continue;
            List<String> pool = section.getStringList("questPool");
            for (int index = 0; index < pool.size(); index++) {
                String questId = pool.get(index).trim();
                if (!questId.isEmpty()) {
                    references.add(new ContentReference(ContentKind.QUEST, questId, content.source().path(),
                            period + ".questPool[" + index + "]", true));
                }
            }
        }
        for (String problem : de.erethon.questsxl.quest.ChronicleSettings.validate(doc.getConfigurationSection("chronicle"))) {
            diagnostics.add(ContentDiagnostic.error("QXL-CHRONICLE", problem, content.source(), "chronicle"));
        }
    }

    private static void validateCoordinates(CompiledContent content, ConfigurationSection root, String basePath,
                                            boolean isEvent, List<ContentDiagnostic> diagnostics) {
        double[] startCoords = isEvent ? readFiniteCoords(root.getConfigurationSection("startLocation")) : null;
        double range = isEvent ? root.getDouble("range", 64.0) : 0.0;
        scanCoordinateSections(content, root, basePath, startCoords, range, diagnostics);
    }

    private static void scanCoordinateSections(CompiledContent content, Object node, String path,
                                               double[] startCoords, double range, List<ContentDiagnostic> diagnostics) {
        if (node instanceof ConfigurationSection section) {
            double[] coords = readFiniteCoords(section);
            if (coords != null) {
                checkCoordinateSanity(content, path, coords[0], coords[1], coords[2], startCoords, range, diagnostics);
            }
            for (String key : section.getKeys(false)) {
                scanCoordinateSections(content, section.get(key), path.isEmpty() ? key : path + "." + key,
                        startCoords, range, diagnostics);
            }
        } else if (node instanceof Map<?, ?> map) {
            double[] coords = readFiniteCoords(map);
            if (coords != null) {
                checkCoordinateSanity(content, path, coords[0], coords[1], coords[2], startCoords, range, diagnostics);
            }
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey());
                scanCoordinateSections(content, entry.getValue(), path.isEmpty() ? key : path + "." + key,
                        startCoords, range, diagnostics);
            }
        } else if (node instanceof List<?> list) {
            for (int index = 0; index < list.size(); index++) {
                scanCoordinateSections(content, list.get(index), path + "[" + index + "]",
                        startCoords, range, diagnostics);
            }
        }
    }

    private static void checkCoordinateSanity(CompiledContent content, String path, double x, double y, double z,
                                              double[] startCoords, double range, List<ContentDiagnostic> diagnostics) {
        // Legacy discoveries use (3000, 1000, 3000) and similar multiples of 1000.
        if ((x == z && y == 1000.0 && x % 1000 == 0) || Math.abs(x) == 9999.0 || Math.abs(z) == 9999.0) {
            diagnostics.add(ContentDiagnostic.error("QXL-PLACEHOLDER-COORDINATES",
                    "Placeholder coordinates (" + x + ", " + y + ", " + z + ") must be replaced with a real location or {ref: ...}.",
                    content.source(), path));
            return;
        }
        // Erethon overworld dimension type in erethon-biomes: min_y -64, height 1088.
        if (y < -64.0 || y >= 1024.0) {
            diagnostics.add(ContentDiagnostic.error("QXL-INVALID-COORDINATES",
                    "Y coordinate " + y + " is outside Erethon bounds [-64, 1024).",
                    content.source(), path));
            return;
        }
        if (startCoords != null && !path.endsWith("startLocation")) {
            double maxDistance = Math.max(range * 4.0, 256.0);
            double distance = Math.hypot(x - startCoords[0], z - startCoords[2]);
            if (distance > maxDistance) {
                diagnostics.add(ContentDiagnostic.warning("QXL-LOCATION-OUT-OF-RANGE",
                        "Location (" + x + ", " + y + ", " + z + ") is " + Math.round(distance)
                                + "m from event startLocation (threshold " + Math.round(maxDistance) + "m).",
                        content.source(), path));
            }
        }
    }

    private static double[] readFiniteCoords(ConfigurationSection section) {
        if (section == null || !section.contains("x") || !section.contains("y") || !section.contains("z")) return null;
        return parseCoords(section.get("x"), section.get("y"), section.get("z"));
    }

    private static double[] readFiniteCoords(Map<?, ?> map) {
        if (map == null || !map.containsKey("x") || !map.containsKey("y") || !map.containsKey("z")) return null;
        return parseCoords(map.get("x"), map.get("y"), map.get("z"));
    }

    private static double[] parseCoords(Object rawX, Object rawY, Object rawZ) {
        if (!(rawX instanceof Number nx) || !(rawY instanceof Number ny) || !(rawZ instanceof Number nz)) return null;
        double x = nx.doubleValue(), y = ny.doubleValue(), z = nz.doubleValue();
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return null;
        return new double[]{x, y, z};
    }

    private static void validateChains(CompiledContent content, Set<String> events, Set<String> membership,
                                       List<ContentDiagnostic> diagnostics, List<ContentReference> references) {
        for (String id : content.document().getKeys(false)) {
            try {
                var section = content.document().getConfigurationSection(id);
                if (section == null) throw new IllegalArgumentException("Expected a chain mapping.");
                EventChain chain = EventChain.read(id, section, events);
                if (chain.steps().keySet().stream().anyMatch(membership::contains)) {
                    throw new IllegalArgumentException("An event already belongs to a different chain.");
                }
                for (String step : chain.steps().keySet()) {
                    membership.add(step);
                    references.add(new ContentReference(ContentKind.EVENT, step, content.source().path(), id + ".steps." + step, true));
                }
            } catch (IllegalArgumentException exception) {
                diagnostics.add(ContentDiagnostic.error("QXL-EVENT-CHAIN", exception.getMessage(), content.source(), id));
            }
        }
    }

    private static void readProfiles(CompiledContent content, Set<String> profiles, List<ContentDiagnostic> diagnostics) {
        for (String id : content.document().getKeys(false)) {
            try {
                var section = content.document().getConfigurationSection(id);
                if (section == null) throw new IllegalArgumentException("Expected a profile mapping.");
                EventParticipationProfile.read(section);
                profiles.add(id);
            } catch (IllegalArgumentException exception) {
                diagnostics.add(ContentDiagnostic.error("QXL-PARTICIPATION-PROFILE", exception.getMessage(), content.source(), id));
            }
        }
    }

    private static void readSites(CompiledContent content, List<NamedLocation> sites) {
        for (Map<?, ?> location : content.document().getMapList("locations")) {
            if (location.get("id") instanceof String id && location.get("world") instanceof String world
                    && location.get("x") instanceof Number x && location.get("y") instanceof Number y
                    && location.get("z") instanceof Number z) {
                try {
                    sites.add(new NamedLocation(id, world, x.doubleValue(), y.doubleValue(), z.doubleValue(), 0, 0, "", "", 0));
                } catch (IllegalArgumentException ignored) {
                    // An invalid coordinate cannot be used to validate a placement.
                }
            }
        }
    }

    private static void validateEvent(CompiledContent content, ConfigurationSection event, String path,
                                      Set<String> profiles, List<ContentDiagnostic> diagnostics) {
        validateRewardBudget(content, event, path, diagnostics);
        try {
            EventSelector.Purpose.byName(event.getString("purpose"));
        } catch (IllegalArgumentException exception) {
            diagnostics.add(ContentDiagnostic.error("QXL-EVENT-PURPOSE", exception.getMessage(), content.source(), path + "purpose"));
        }
        String profile = event.getString("participationProfile");
        if (profile != null && !profiles.contains(profile)) {
            diagnostics.add(ContentDiagnostic.error("QXL-PARTICIPATION-PROFILE", "Unknown participation profile '" + profile + "'.",
                    content.source(), path + "participationProfile"));
        }
        var stages = event.getConfigurationSection("stages");
        if (stages == null) return;
        for (String id : stages.getKeys(false)) {
            var stage = stages.getConfigurationSection(id);
            if (stage != null && stage.getBoolean("validateSpawnBudget")) {
                validateBudget(content, stage, path + "stages." + id, diagnostics);
            }
        }
    }

    private static void validateRewardBudget(CompiledContent content, ConfigurationSection event, String path, List<ContentDiagnostic> diagnostics) {
        if (!event.contains(EventBudget.KEY)) return;
        try {
            var section = event.getConfigurationSection(EventBudget.KEY);
            if (section == null) throw new IllegalArgumentException("Expected a budget mapping.");
            EventBudget budget = EventBudget.read(section);
            var tiers = event.getConfigurationSection("rewards");
            for (String tier : tiers == null ? Set.<String>of() : tiers.getKeys(false)) {
                var actions = tiers.getConfigurationSection(tier);
                for (String key : actions == null ? Set.<String>of() : actions.getKeys(false)) {
                    String type = actions.getString(key + ".type", key);
                    boolean money = type.equals("give_currency") && budget.herone() > 0 && EventBudget.CURRENCY.equals(actions.getString(key + ".currency", EventBudget.CURRENCY));
                    if (type.equals("give_experience") && budget.size() != null || money) {
                        diagnostics.add(ContentDiagnostic.warning("QXL-REWARD-OVERLAP", "This is paid on top of the budget, which already gives "
                                + (money ? "money." : "experience."), content.source(), path + "rewards." + tier + "." + key));
                    }
                }
            }
        } catch (IllegalArgumentException exception) {
            diagnostics.add(ContentDiagnostic.error("QXL-REWARD-BUDGET", exception.getMessage(), content.source(), path + EventBudget.KEY));
        }
    }

    /** Names that a selection leaves out have to exist, or the author believes that something is left out. */
    private static void validateSelectors(CompiledContent content, ConfigurationSection section, String path, Set<String> known, List<ContentDiagnostic> diagnostics) {
        if ("complete_event".equals(section.getString("type"))) {
            try {
                String select = section.getString("select", "");
                if (!select.isBlank()) EventSelector.Kind.byName(select);
            } catch (IllegalArgumentException exception) {
                diagnostics.add(ContentDiagnostic.error("QXL-EVENT-SELECTOR", exception.getMessage(), content.source(), path + ".select"));
            }
            for (String id : names(section.get("exclude"))) {
                if (!known.contains(id.toLowerCase(Locale.ROOT))) diagnostics.add(ContentDiagnostic.error("QXL-EVENT-SELECTOR",
                        "There is no event or incident '" + id + "' to leave out.", content.source(), path + ".exclude"));
            }
        }
        for (String key : section.getKeys(false)) {
            var child = section.getConfigurationSection(key);
            if (child != null) validateSelectors(content, child, path.isEmpty() ? key : path + "." + key, known, diagnostics);
        }
    }

    private static List<String> names(Object value) {
        List<?> entries = value instanceof List<?> list ? list : value instanceof String text ? List.of(text.split(",")) : List.of();
        return entries.stream().map(entry -> String.valueOf(entry).trim()).filter(name -> !name.isEmpty()).toList();
    }

    private static void validateBudget(CompiledContent content, ConfigurationSection stage, String path,
                                       List<ContentDiagnostic> diagnostics) {
        Map<String, Long> spawns = new HashMap<>();
        var actions = stage.getConfigurationSection("onStart");
        if (actions != null) {
            for (String key : actions.getKeys(false)) {
                var action = actions.getConfigurationSection(key);
                if (action == null || !"spawn_mob".equals(action.getString("type"))) continue;
                String mob = action.getString("mob", "");
                spawns.merge(mob.toLowerCase(Locale.ROOT), Math.max(0L, action.getLong("amount", 1)), Long::sum);
            }
        }
        var objectives = stage.getConfigurationSection("objectives");
        if (objectives == null) return;
        for (String key : objectives.getKeys(false)) {
            var objective = objectives.getConfigurationSection(key);
            if (objective == null || !"kill_mob".equals(objective.getString("type"))
                    || objective.getBoolean("ambient") || objective.getBoolean("optional")) continue;
            Set<String> mobs = new HashSet<>(objective.getStringList("mobs"));
            for (String field : List.of("mobs", "mob")) {
                if (objective.isString(field)) mobs.addAll(List.of(objective.getString(field).split(",")));
            }
            long maximum = mobs.stream().map(mob -> mob.trim().toLowerCase(Locale.ROOT)).distinct()
                    .mapToLong(mob -> spawns.getOrDefault(mob, 0L)).sum();
            int goal = objective.getInt("goal", 1);
            if (goal > maximum) {
                diagnostics.add(ContentDiagnostic.error("QXL-SPAWN-BUDGET", "Kill goal " + goal
                        + " exceeds " + maximum + " matching direct stage spawns.", content.source(), path + ".objectives." + key + ".goal"));
            }
        }
    }
}
