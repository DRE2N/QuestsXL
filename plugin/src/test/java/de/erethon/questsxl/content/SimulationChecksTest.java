package de.erethon.questsxl.content;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SimulationChecksTest {

    @Test
    void reportsWhatOnlyShowsUpInARun() {
        assertEquals(List.of("QXL-SIMULATION stages.1.objectives.@0"), check("""
                stages:
                  - id: 0
                    onStart: ['spawn_mob: mob=Wolf; amount=4', 'spawn_mob: mob=Bear; amount=4']
                    objectives: ['kill_mob: mobs=Wolf,Bear; goal=4']
                  - id: 1
                    objectives: ['kill_mob: mobs=Wolf; goal=4']
                """));
    }

    @Test
    void leavesProblemsToTheChecksThatExplainThem() {
        assertEquals(List.of("QXL-KILL-GOAL-TOO-HIGH stages.0.objectives.@0.goal"), check("""
                stages:
                  - id: 0
                    onStart: ['spawn_mob: mob=Wolf; amount=4']
                    objectives: ['kill_mob: mobs=Wolf; goal=5']
                """));
    }

    @Test
    void playsQuests() {
        assertEquals(List.of("QXL-SIMULATION stages.0"), check(ContentKind.QUEST, "stages: [{id: 0}]"));
        assertEquals(List.of(), check(ContentKind.QUEST, "stages: [{id: 0, objectives: [{key: hunt, type: kill_mob, mobs: Wolf, goal: 5}]}]"));
    }

    @Test
    void decidesWhereOnlyOptionsEndTheStage() {
        String decision = "stages: [{id: 0, objectives: {decide: {type: impossible}, keep: {type: interact_mob, mob: Wolf, optional: true%s}}}, {id: 1, objectives: {rest: {type: wait, duration: 5}}}]";
        assertEquals(List.of(), check(ContentKind.QUEST, decision.formatted(", onComplete: {next: {type: stage, stage: 1}}")));
        assertEquals(List.of("QXL-SIMULATION stages.0.objectives.decide"), check(ContentKind.QUEST, decision.formatted("")));
    }

    private static List<String> check(String yaml) {
        return check(ContentKind.EVENT, yaml);
    }

    private static List<String> check(ContentKind kind, String yaml) {
        return new ContentCompiler(new ContentValidatorRegistry()).compile(List.of(
                        new ContentSource(kind, "test", "events/test.yml", yaml))).diagnostics().stream()
                .map(found -> found.code() + " " + found.path()).toList();
    }
}
