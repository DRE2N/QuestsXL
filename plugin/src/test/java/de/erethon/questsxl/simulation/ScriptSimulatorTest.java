package de.erethon.questsxl.simulation;

import de.erethon.questsxl.content.QxlDocuments;
import de.erethon.questsxl.livingworld.EventParticipationProfile;
import de.erethon.questsxl.simulation.SimulatedRun.Kind;
import de.erethon.questsxl.simulation.SimulatedRun.Outcome;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScriptSimulatorTest {

    private static final String DEFENSE = """
            onFail: ['message: Lost']
            rewards:
              "2": ['message: Thanks']
              "50": ['message: Hero']
            stages:
              - id: 0
                onStart:
                  - {key: villagers, type: spawn_mob, mob: Villager, amount: 3}
                  - {key: wolves, type: repeat, delay: 200, repetitions: 2, actions: ['spawn_mob: mob=Wolf; amount=3']}
                objectives:
                  - key: kill
                    type: kill_mob
                    mobs: wolf
                    goal: 6
                    onProgress: ['event_participation: amount=1']
                  - key: lost
                    type: kill_mob
                    mobs: Villager
                    optional: true
                    persistent: true
                    onProgress:
                      - {key: count, type: score, scope: event, score: lost, value: 1}
                      - {key: fail, type: stop_event, event: test, failed: true, conditions: ['event_score: score=lost; value=%d']}
            """;

    @Test
    void playsADefense() {
        SimulationReport report = event(DEFENSE.formatted(3));
        assertEquals(List.of(), report.findings());
        assertEquals(List.of(Outcome.COMPLETED, Outcome.COMPLETED, Outcome.FAILED, Outcome.STUCK), outcomes(report));

        SimulatedRun alone = report.runs().get(1);
        assertEquals(6, alone.participants().getFirst().participation());
        assertEquals(List.of(2), alone.participants().getFirst().tiers());
        SimulatedRun losing = report.runs().get(2);
        assertEquals("stages.0.objectives.lost.onProgress.fail", losing.endedBy());
        assertEquals(3, losing.guardedLost());
        assertTrue(count(losing, "onFail.@0") == 1, "The failure steps run");
    }

    @Test
    void noticesADefenseThatCannotBeLost() {
        assertEquals(List.of("losing stages.0"), findings(event(DEFENSE.formatted(4))));
    }

    @Test
    void noticesMissingMobs() {
        SimulationReport report = event("""
                stages:
                  - id: 0
                    onStart: ['spawn_mob: mob=Wolf; amount=2']
                    objectives: ['kill_mob: mobs=Wolf; goal=3']
                """);
        assertEquals(List.of("together stages.0.objectives.@0"), findings(report));
        assertTrue(report.findings().getFirst().message().contains("at 2 of 3"), report.findings().getFirst().message());
    }

    @Test
    void followsJumpsAndStopsTheTasksOfAStage() {
        SimulatedRun run = event("""
                stages:
                  - id: 0
                    onStart:
                      - {key: later, type: delay, duration: 5, actions: ['message: Too late']}
                      - {key: jump, type: delay, duration: 2, actions: ['stage: stage=2']}
                    objectives: ['impossible']
                  - id: 1
                    onStart: ['message: Skipped']
                  - id: 2
                    onStart: ['message: There']
                """).runs().getFirst();
        assertEquals(Outcome.COMPLETED, run.outcome());
        assertEquals(List.of("stages.0", "stages.2"), run.entries().stream().filter(entry -> entry.kind() == Kind.STAGE).map(SimulatedRun.Entry::path).toList());
        assertEquals(0, count(run, "stages.0.onStart.later.actions.@0"));
    }

    @Test
    void waitsForTheConditionsOfTheNextStage() {
        String event = """
                onUpdate: ['score: score=ready; scope=event; value=1']
                stages:
                  - id: 0
                    onStart: ['message: Hi']
                  - id: 1
                    conditions: ['event_score: score=%s; value=3']
                    onStart: ['message: Go']
                """;
        SimulatedRun run = event(event.formatted("ready")).runs().getFirst();
        assertEquals(Outcome.COMPLETED, run.outcome());
        assertEquals(15, run.seconds(), "Events update every five seconds");
        assertEquals("The conditions of stage 1 are not met.", event(event.formatted("other")).runs().getFirst().waiting().getFirst().reason());
    }

    @Test
    void failsWhenTheTimeIsUp() {
        SimulationReport report = event("""
                stages:
                  - id: 0
                    objectives:
                      - {key: deadline, type: timer, time: 30, onExpire: ['message: Too slow'], onComplete: ['message: In time']}
                      - {key: talk, type: interact_mob, mob: Bob, goal: 2}
                """);
        assertEquals(List.of(Outcome.COMPLETED, Outcome.COMPLETED, Outcome.FAILED), outcomes(report));
        assertEquals(1, count(report.runs().getFirst(), "stages.0.objectives.deadline.onComplete.@0"));
        assertEquals(30, report.runs().getLast().seconds());
        assertEquals("stages.0.objectives.deadline", report.runs().getLast().endedBy());
        assertEquals(List.of("stages.0.objectives.talk"), report.assumed());
    }

    @Test
    void reportsStepsThatComeTooLate() {
        assertEquals(List.of("together stages.0.onFinish.@0", "together onFinish.late"), findings(event("""
                onFinish: [{key: late, type: delay, duration: 3, actions: ['message: Bye']}]
                stages:
                  - id: 0
                    onStart: ['message: Hi']
                    onFinish: ['event_participation: amount=5']
                """)));
    }

    @Test
    void endsScriptsThatGoInCircles() {
        SimulationReport report = event("""
                stages:
                  - id: 0
                    onStart: ['stage: stage=1']
                  - id: 1
                    onStart: ['stage: stage=0']
                """);
        assertEquals(Outcome.RUNNING, report.runs().getFirst().outcome());
        assertEquals("These steps start each other over and over.", report.findings().getFirst().message());
    }

    @Test
    void givesOnlyTheHighestTierIfAskedTo() {
        SimulatedRun run = event("""
                giveAllRewards: false
                rewards: {"1": ['message: a'], "3": ['message: b']}
                stages:
                  - id: 0
                    objectives: [{key: talk, type: chat, goal: 4, scopeProgress: player, onProgress: ['event_participation: amount=1']}]
                """).runs().get(1);
        assertEquals(List.of(3), run.participants().getFirst().tiers());
    }

    @Test
    void namesStepsThatNeverRan() {
        SimulationReport report = event("""
                stages:
                  - id: 0
                    onStart:
                      - {key: never, type: message, message: Hi, conditions: ['event_score: score=nothing; value=1']}
                      - {key: rain, type: message, message: Hi, conditions: [{key: wet, type: rain}]}
                """);
        assertEquals(List.of("stages.0.onStart.never"), report.neverRan());
        assertEquals(List.of("stages.0.onStart.rain.conditions.wet"), report.assumed());
    }

    @Test
    void scalesSpawnsWithThePlayers() {
        SimulationReport report = event("""
                stages:
                  - id: 0
                    onStart: ['spawn_mob: mob=Wolf; amount=10; scale=amount']
                    objectives: ['kill_mob: mobs=Wolf; goal=3']
                """);
        assertEquals(List.of(Outcome.COMPLETED, Outcome.STUCK, Outcome.STUCK), outcomes(report));
    }

    private static SimulationReport event(String yaml) {
        YamlConfiguration document = new YamlConfiguration();
        try {
            document.loadFromString(yaml);
        } catch (InvalidConfigurationException exception) {
            throw new IllegalArgumentException(exception);
        }
        QxlDocuments.prepare(document, Map.of());
        return ScriptSimulator.event("test", document, EventParticipationProfile.NONE, 3);
    }

    private static List<Outcome> outcomes(SimulationReport report) {
        return report.runs().stream().map(SimulatedRun::outcome).toList();
    }

    private static List<String> findings(SimulationReport report) {
        return report.findings().stream().map(finding -> finding.scenario() + " " + finding.path()).toList();
    }

    private static long count(SimulatedRun run, String path) {
        return run.entries().stream().filter(entry -> entry.path().equals(path) && entry.kind() == Kind.STEP).count();
    }
}
