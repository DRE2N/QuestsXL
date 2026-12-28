package de.erethon.hermes;

import de.erethon.questsxl.livingworld.incident.IncidentPatterns;
import de.erethon.questsxl.simulation.Journeys;
import de.erethon.questsxl.simulation.SimulatedRun;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** What recipes that follow a pattern look like, and what another version would change in them. */
final class PatternTools {

    /** @param error null if it could be filled in */
    record Expanded(String yaml, String error) {}

    record Changed(String recipe, Expanded before, Expanded after, boolean same) {}

    /** @param seconds how long a group needs, -1 if it does not finish
     *  @param broken  what the event promises but does not keep, empty if nothing */
    record Result(long seconds, List<String> broken, String error) {}

    record Replay(String example, Result before, Result after, boolean same) {}

    private final IncidentPatterns patterns;

    PatternTools(String patternsYaml) {
        patterns = IncidentPatterns.read(parse(patternsYaml));
    }

    IncidentPatterns patterns() {
        return patterns;
    }

    Expanded expand(String use) {
        try {
            return new Expanded(IncidentPatterns.configuration(patterns.expand(parse(use))).saveToString(), null);
        } catch (RuntimeException exception) {
            return new Expanded("", exception.getMessage());
        }
    }

    /** @param uses the recipes by their id */
    List<Changed> compare(Map<String, String> uses, int version) {
        List<Changed> result = new ArrayList<>();
        uses.forEach((id, use) -> {
            YamlConfiguration next = parse(use);
            next.set("version", version);
            Expanded before = expand(use), after = expand(next.saveToString());
            result.add(new Changed(id, before, after, before.equals(after)));
        });
        return result;
    }

    /** Plays the examples of a version, and then the same ones with another version. */
    List<Replay> replay(String pattern, int from, int to, EventDraft.Context context) {
        IncidentPatterns.Pattern known = patterns.patterns().get(pattern);
        if (known == null || !known.versions().containsKey(from)) throw new IllegalArgumentException("There is no such version.");
        List<Replay> result = new ArrayList<>();
        known.versions().get(from).examples().forEach((name, values) -> {
            Result before = play(pattern, from, values, context), after = play(pattern, to, values, context);
            result.add(new Replay(name, before, after, Objects.equals(before, after)));
        });
        return result;
    }

    private Result play(String pattern, int version, Object values, EventDraft.Context context) {
        try {
            Map<String, Object> use = new LinkedHashMap<>();
            use.put("pattern", pattern);
            use.put("version", version);
            use.put("values", values);
            YamlConfiguration incidents = new YamlConfiguration();
            incidents.set("version", 1);
            incidents.createSection("recipes.example", use);
            Journeys journeys = EventDraft.read(HermesContentType.INCIDENTS, "incidents.yml", incidents.saveToString(), "example", 5, 3, context).journeys(3);
            SimulatedRun group = journeys.get("group").run();
            return new Result(group != null && group.outcome() == SimulatedRun.Outcome.COMPLETED ? Math.round(group.seconds()) : -1,
                    journeys.journeys().stream().filter(journey -> journey.state() == Journeys.State.BROKEN).map(Journeys.Journey::message).toList(), null);
        } catch (RuntimeException exception) {
            return new Result(-1, List.of(), exception.getMessage());
        }
    }

    static YamlConfiguration parse(String yaml) {
        YamlConfiguration document = new YamlConfiguration();
        try {
            document.loadFromString(yaml);
        } catch (InvalidConfigurationException exception) {
            throw new IllegalArgumentException("The YAML has an error. Fix it first.", exception);
        }
        return document;
    }
}
