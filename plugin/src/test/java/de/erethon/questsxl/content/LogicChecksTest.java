package de.erethon.questsxl.content;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LogicChecksTest {

    @Test
    void acceptsAPlainEvent() {
        assertEquals(List.of(), check("""
                rewards:
                  "6": ['message: Thanks']
                stages:
                  - id: 0
                    onStart:
                      - {key: wolves, type: spawn_mob, mob: Wolf, amount: 6}
                    objectives:
                      - key: kill
                        type: kill_mob
                        mobs: wolf
                        goal: 6
                        onProgress: ['event_participation: amount=1']
                """));
    }

    @Test
    void countsMobsThatAreLeft() {
        String event = """
                stages:
                  - id: 0
                    onStart:
                      - key: waves
                        type: repeat
                        repetitions: 2
                        actions: ['spawn_mob: mob=Wolf; amount=3']
                    objectives: ['kill_mob: mobs=Wolf; goal=4']
                  - id: 1
                    objectives: ['kill_mob: mobs=Wolf; goal=%d']
                """;
        assertEquals(List.of(), check(event.formatted(2)));
        assertEquals(List.of("QXL-KILL-GOAL-TOO-HIGH stages.1.objectives.@0.goal"), check(event.formatted(3)));
    }

    @Test
    void doesNotAssumeWhichMobsDiedEarlier() {
        assertEquals(List.of(), check("""
                stages:
                  - id: 0
                    onStart: ['spawn_mob: mob=Wolf; amount=4', 'spawn_mob: mob=Bear; amount=4']
                    objectives: ['kill_mob: mobs=Wolf,Bear; goal=4']
                  - id: 1
                    objectives: ['kill_mob: mobs=Wolf; goal=4']
                """));
    }

    @Test
    void ignoresGoalsThatDependOnMoreThanTheScript() {
        assertEquals(List.of(), check("""
                stages:
                  - id: 0
                    onStart: ['spawner: spawner=den']
                    objectives: ['kill_mob: mobs=Wolf; goal=40']
                """));
        assertEquals(List.of(), check("""
                stages:
                  - id: 0
                    objectives: ['kill_mob: mobs=Wolf; goal=4; ambient=true']
                """));
    }

    @Test
    void findsKillTargetsThatNeverAppear() {
        assertEquals(List.of("QXL-KILL-TARGET-NOT-SPAWNED stages.0.objectives.@0.mobs"), check("""
                stages:
                  - id: 0
                    onStart: ['spawn_mob: mob=Wolf; amount=3']
                    objectives: ['kill_mob: mobs=Bear; goal=1']
                """));
    }

    @Test
    void warnsAboutGoalsOnlyLargeGroupsCanReach() {
        assertEquals(List.of("QXL-KILL-GOAL-NEEDS-PLAYERS stages.0.objectives.@0.goal"), check("""
                stages:
                  - id: 0
                    onStart: ['spawn_mob: mob=Wolf; amount=10; scale=amount']
                    objectives: ['kill_mob: mobs=Wolf; goal=8']
                """));
    }

    @Test
    void findsScoresInTheWrongScope() {
        String event = """
                stages:
                  - id: 0
                    objectives:
                      - key: wait
                        type: wait
                        duration: 5
                        onComplete:
                          - {key: count, type: score, score: lost%s}
                          - key: stop
                            type: stop_event
                            event: test
                            conditions: ['%s: score=lost; value=8']
                """;
        assertEquals(List.of("QXL-SCORE-SCOPE-MISMATCH stages.0.objectives.wait.onComplete.stop.conditions.@0.score"),
                check(event.formatted("", "global_score")));
        assertEquals(List.of(), check(event.formatted(", scope: event", "event_score")));
        assertEquals(List.of("QXL-SCORE-NOT-RESET stages.0.objectives.wait.onComplete.count.scope"),
                check(event.formatted(", scope: global", "global_score")));
        assertEquals(List.of(), check("onStart: ['score: score=lost; scope=global; operation=reset']\n"
                + event.formatted(", scope: global", "global_score")));
    }

    @Test
    void findsScoresNobodyWrites() {
        assertEquals(List.of("QXL-SCORE-NEVER-WRITTEN startConditions.@0.score"), check("""
                startConditions: ['global_score: score=dragon_slian']
                stages:
                  - id: 0
                    objectives: ['wait: duration=5']
                """));
    }

    @Test
    void findsStagesThatEndAtOnceOrNever() {
        assertEquals(List.of("QXL-STAGE-ENDS-AT-ONCE stages.0.objectives", "QXL-STAGE-NEVER-ENDS stages.1"), check("""
                stages:
                  - id: 0
                    objectives: ['timer: time=60']
                  - id: 1
                    description: later
                """));
    }

    @Test
    void findsDelaysThatAreDropped() {
        assertEquals(List.of("QXL-DELAY-DROPPED onFinish.late", "QXL-DELAY-DROPPED stages.0.onStart.early"), check("""
                onFinish:
                  - {key: late, type: delay, duration: 5, actions: ['message: Bye']}
                stages:
                  - id: 0
                    onStart:
                      - {key: early, type: delay, duration: 5, actions: ['message: Hi']}
                  - id: 1
                    onStart:
                      - {key: fine, type: delay, duration: 5, actions: ['message: Hi']}
                    objectives: ['wait: duration=10']
                """));
    }

    @Test
    void findsParametersInsideOtherParameters() {
        assertEquals(List.of("QXL-SWALLOWED-PARAMETER stages.0.onStart.clear.mobs"), check("""
                stages:
                  - id: 0
                    onStart:
                      - {key: clear, type: remove_mob, mobs: "Wolf,Bear; range=96"}
                      - {key: say, type: message, message: "en=Hi; de=Hallo"}
                    objectives: ['wait: duration=5']
                """));
    }

    @Test
    void findsRewardsOutOfReach() {
        String event = """
                %s
                rewards:
                  "5": ['message: Good']
                  "6": ['message: Great']
                stages:
                  - id: 0
                    objectives:
                      - key: search
                        type: location
                        goal: 5
                        onProgress: ['event_participation: amount=1']
                """;
        assertEquals(List.of("QXL-REWARD-OUT-OF-REACH rewards.6"), check(event.formatted("range: 32")));
        assertEquals(List.of(), check(event.formatted("participationProfile: standard")));
    }

    private static List<String> check(String yaml) {
        var result = new ContentCompiler(new ContentValidatorRegistry()).compile(List.of(
                new ContentSource(ContentKind.EVENT, "test", "events/test.yml", yaml)));
        assertEquals(List.of(), result.diagnostics().stream().filter(found -> found.severity() == DiagnosticSeverity.ERROR
                && !found.code().equals("QXL-UNKNOWN-PARTICIPATION-PROFILE") && !found.path().equals("participationProfile")).toList());
        return result.diagnostics().stream().filter(found -> found.severity() == DiagnosticSeverity.WARNING
                        && !found.code().equals("QXL-SIMULATION"))
                .map(found -> found.code() + " " + found.path()).toList();
    }
}
