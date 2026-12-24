package de.erethon.questsxl.simulation;

import de.erethon.questsxl.livingworld.EventParticipationProfile;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Plays a script through without a world, in several scenarios, and says where it goes wrong. */
public final class ScriptSimulator {

    private ScriptSimulator() {}

    /** @param document the event with all templates expanded and its components in the keyed form */
    public static SimulationReport event(String id, ConfigurationSection document, EventParticipationProfile profile, int players) {
        return simulate(id, document, profile, true, Scenario.event(players));
    }

    /** @param document the quest with all templates expanded and its components in the keyed form */
    public static SimulationReport quest(String id, ConfigurationSection document) {
        return simulate(id, document, EventParticipationProfile.NONE, false, Scenario.QUEST);
    }

    private static SimulationReport simulate(String id, ConfigurationSection document, EventParticipationProfile profile,
                                             boolean event, List<Scenario> scenarios) {
        Script script = Script.read(id, document, event);
        List<SimulatedRun> runs = new ArrayList<>();
        Set<String> assumed = new TreeSet<>(), ran = new TreeSet<>();
        for (Scenario scenario : scenarios) {
            if (scenario.losing() && !script.hasMobsToProtect()) continue;
            ScriptRun run = new ScriptRun(script, scenario, profile);
            runs.add(run.simulate());
            assumed.addAll(run.assumed());
            ran.addAll(run.ran());
        }
        List<String> neverRan = new ArrayList<>();
        for (ScriptNode step : script.steps()) {
            // Steps come before the ones inside of them, and those can't run on their own.
            if (ran.contains(step.path()) || step.path().matches("(.*\\.)?(conditions|startConditions)\\..*")
                    || neverRan.stream().anyMatch(outer -> step.path().startsWith(outer + "."))) continue;
            neverRan.add(step.path());
        }
        return new SimulationReport(runs, findings(runs, event), List.copyOf(assumed), neverRan);
    }

    private static List<SimulationReport.Finding> findings(Collection<SimulatedRun> runs, boolean event) {
        List<SimulationReport.Finding> findings = new ArrayList<>();
        String noun = event ? "event" : "quest";
        for (SimulatedRun run : runs) {
            String scenario = run.scenario().id(), stage = "stages." + run.stage();
            run.entries().stream().filter(entry -> entry.kind() == SimulatedRun.Kind.ERROR)
                    .map(entry -> new SimulationReport.Finding(scenario, entry.path(), entry.detail(), "")).distinct().limit(5).forEach(findings::add);
            if (run.scenario().losing()) {
                if (run.outcome() != SimulatedRun.Outcome.FAILED && run.guardedSpawned() > 0 && run.guardedLost() == run.guardedSpawned()) {
                    findings.add(new SimulationReport.Finding(scenario, stage, "The event does not fail, although all " + run.guardedSpawned()
                            + " mobs that need protection died.", "Compare the limit with the number of mobs that are spawned."));
                }
                continue;
            }
            if (!run.scenario().active()) continue;
            switch (run.outcome()) {
                case STUCK, RUNNING -> run.waiting().stream().filter(open -> !open.reason().isEmpty()).forEach(open -> findings.add(
                        new SimulationReport.Finding(scenario, open.path(), "The " + noun + " gets stuck here"
                                + (open.goal() > 0 ? " at " + open.progress() + " of " + open.goal() : "") + ". " + open.reason(), "")));
                // A single player may well be too slow.
                case FAILED -> {
                    if (run.scenario().players() > 1) findings.add(new SimulationReport.Finding(scenario, run.endedBy(),
                            "The event fails here, although the players do everything right.", "Look at the last steps of this run."));
                }
                case NOT_STARTED -> {
                    if (run.scenario().players() > 1 || !event) findings.add(new SimulationReport.Finding(scenario, run.endedBy(),
                            "The " + noun + " does not start, because this is not met.", ""));
                }
                case COMPLETED -> { }
            }
        }
        // The same problem usually shows up in more than one scenario.
        Set<String> seen = new HashSet<>();
        return findings.stream().filter(finding -> seen.add(finding.path() + "|" + finding.message())).toList();
    }
}
