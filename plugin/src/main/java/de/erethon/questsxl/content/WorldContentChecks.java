package de.erethon.questsxl.content;

import de.erethon.questsxl.livingworld.EventParticipationProfile;
import de.erethon.questsxl.livingworld.chain.EventChain;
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
        for (CompiledContent content : documents) {
            switch (content.source().kind()) {
                case EVENT_CHAINS -> validateChains(content, events, chainMembers, diagnostics, references);
                case INCIDENTS -> IncidentValidation.validate(content.document(), locations, (path, message) ->
                        diagnostics.add(ContentDiagnostic.error("QXL-INCIDENT", message, content.source(), path)));
                case EVENT -> validateEvent(content, content.document(), "", profiles, diagnostics);
                default -> {}
            }
            if (content.source().kind() == ContentKind.INCIDENTS) {
                ConfigurationSection recipes = content.document().getConfigurationSection("recipes");
                if (recipes == null) continue;
                for (String id : recipes.getKeys(false)) {
                    var event = recipes.getConfigurationSection(id + ".event");
                    if (event != null) validateEvent(content, event, "recipes." + id + ".event.", profiles, diagnostics);
                }
            }
        }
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
