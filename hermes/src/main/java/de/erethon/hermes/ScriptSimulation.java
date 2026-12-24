package de.erethon.hermes;

import de.erethon.questsxl.content.QxlDocuments;
import de.erethon.questsxl.livingworld.EventParticipationProfile;
import de.erethon.questsxl.livingworld.defense.DefensePlan;
import de.erethon.questsxl.simulation.ScriptSimulator;
import de.erethon.questsxl.simulation.SimulationReport;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Plays drafts through for the editor. */
record ScriptSimulation(SimulationReport report, List<Defense> defenses) {
    private static final int MOST_PLAYERS = 40;

    record Defense(String path, int minimumKills, int maximumKills, boolean fixedSeed, DefensePlan plan) {}

    static ScriptSimulation run(HermesContentType type, String path, String yaml, int players, Integer seed, Map<String, Object> templates,
                                Function<String, EventParticipationProfile> profiles) {
        if (type != HermesContentType.EVENTS && type != HermesContentType.QUESTS) {
            throw new IllegalArgumentException("Only events and quests can be simulated.");
        }
        YamlConfiguration document = new YamlConfiguration();
        try {
            document.loadFromString(yaml);
        } catch (InvalidConfigurationException exception) {
            throw new IllegalArgumentException("The YAML has an error. Fix it to simulate this script.", exception);
        }
        QxlDocuments.prepare(document, templates);
        List<Defense> defenses = new ArrayList<>();
        findDefenses(document, "", seed, defenses);
        String id = path.substring(path.lastIndexOf('/') + 1).replaceFirst("\\.ya?ml$", "");
        SimulationReport report = type == HermesContentType.QUESTS ? ScriptSimulator.quest(id, document)
                : ScriptSimulator.event(id, document, profiles.apply(document.getString("participationProfile")), Math.clamp(players, 1, MOST_PLAYERS));
        return new ScriptSimulation(report, defenses);
    }

    /** The given seed is also written to the document, so that the simulated run has the waves that are shown. */
    private static void findDefenses(ConfigurationSection section, String path, Integer seed, List<Defense> defenses) {
        if ("timed_defense".equals(section.getString("type"))) {
            try {
                var definition = DefensePlan.read(section);
                int used = seed != null ? seed : definition.seed() == null ? 0 : definition.seed();
                defenses.add(new Defense(path, definition.minimumKills(), definition.maximumKills(), definition.seed() != null, definition.plan(used)));
                section.set("seed", used);
            } catch (DefensePlan.InvalidDefinition ignored) {
                // The simulation reports it.
            }
        }
        for (String key : section.getKeys(false)) {
            ConfigurationSection child = section.getConfigurationSection(key);
            if (child != null) findDefenses(child, path.isEmpty() ? key : path + "." + key, seed, defenses);
        }
    }
}
