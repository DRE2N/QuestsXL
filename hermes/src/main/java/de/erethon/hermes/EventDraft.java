package de.erethon.hermes;

import de.erethon.questsxl.content.QxlDocuments;
import de.erethon.questsxl.livingworld.EventParticipationProfile;
import de.erethon.questsxl.livingworld.EventSelector;
import de.erethon.questsxl.livingworld.incident.IncidentDrafts;
import de.erethon.questsxl.livingworld.incident.RegionalRules;
import de.erethon.questsxl.simulation.Journeys;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.Map;
import java.util.function.Function;

/**
 * An event or an incident as it is in the editor, ready to be played through.
 *
 * @param document the event itself. For an incident with the places and enemies that a region could fill in
 * @param regional null if it is not made for the living regions
 */
record EventDraft(String id, YamlConfiguration document, EventParticipationProfile profile, Journeys.Setting setting, boolean incident, RegionalRules regional) {

    /** What the server knows and the draft needs. */
    interface Context {
        String patterns();

        Map<String, Object> templates();

        EventParticipationProfile profile(String id);

        /** @return the enemies of a region of this level, see {@link IncidentDrafts#variables} */
        Map<String, String> variables(int level, int players);
    }

    static EventDraft read(HermesContentType type, String path, String yaml, String recipe, int level, int players, Context context) {
        if (type == HermesContentType.EVENTS) {
            YamlConfiguration document = new YamlConfiguration();
            try {
                document.loadFromString(yaml);
            } catch (InvalidConfigurationException exception) {
                throw new IllegalArgumentException("The YAML has an error. Fix it first.", exception);
            }
            return of(path.substring(path.lastIndexOf('/') + 1).replaceFirst("\\.ya?ml$", ""), document, context, null, false);
        }
        if (type != HermesContentType.INCIDENTS) throw new IllegalArgumentException("Only events and incidents can be played through.");
        IncidentDrafts drafts = IncidentDrafts.read(yaml, context.patterns());
        RegionalRules regional = drafts.recipe(recipe).regional();
        return of(recipe, drafts.sample(recipe, regional == null ? Map.of() : context.variables(level, Math.max(players, regional.group().players()))), context, regional, true);
    }

    private static EventDraft of(String id, YamlConfiguration document, Context context, RegionalRules regional, boolean incident) {
        QxlDocuments.prepare(document, context.templates());
        return new EventDraft(id, document, context.profile(document.getString("participationProfile")),
                new Journeys.Setting(regional != null, regional != null && regional.group() == RegionalRules.Group.GROUP), incident, regional);
    }

    Journeys journeys(int players) {
        return Journeys.event(id, document, profile, players, setting);
    }

    EventSelector.Purpose purpose() {
        return EventSelector.Purpose.byName(document.getString("purpose"));
    }

    static Context live(String patterns, Function<Integer, Map<String, String>> enemies) {
        var quests = de.erethon.questsxl.QuestsXL.get();
        var registry = quests.getMacroRegistry();
        return new Context() {
            @Override
            public String patterns() {
                return patterns;
            }

            @Override
            public Map<String, Object> templates() {
                return registry == null ? Map.of() : registry.getTemplates();
            }

            @Override
            public EventParticipationProfile profile(String id) {
                return quests.getEventManager().participationProfile(id);
            }

            @Override
            public Map<String, String> variables(int level, int players) {
                Map<String, String> known = enemies.apply(level);
                return IncidentDrafts.variables(level, players, known.getOrDefault("enemy", "enemy"), known.getOrDefault("archer", "archer"),
                        known.getOrDefault("leader", "leader"), known.getOrDefault("friend", "friend"), known.getOrDefault("region", "Region"));
            }
        };
    }
}
