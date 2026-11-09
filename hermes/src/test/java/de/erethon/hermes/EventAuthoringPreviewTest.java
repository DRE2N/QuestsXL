package de.erethon.hermes;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EventAuthoringPreviewTest {
    @Test
    void showsScriptedWaveBudgetBeforeTheTimer() {
        String yaml = """
                stages:
                  0:
                    onStart:
                      wave:
                        type: repeat
                        delay: 100
                        repetitions: 3
                        actions:
                          - 'spawn_mob: id=bandit; amount=2'
                    objectives:
                      kill_mob:
                        mobs: [bandit]
                        goal: 6
                      timer:
                        time: 15
                """;
        var stage = EventAuthoringPreview.preview(yaml, null, Map.of("valid", true)).scriptedStages().getFirst();
        assertEquals(List.of(100L, 200L, 300L), stage.spawns().stream().map(ScriptedWavePreview.Spawn::atTicks).toList());
        assertEquals(4, stage.goals().getFirst().listedSpawns());
        assertEquals(6, stage.goals().getFirst().target());
    }

    @Test
    void previewsSeededWavesRewardReachabilityAndBothOutcomes() {
        String yaml = """
                onFinish:
                  next:
                    type: start_event
                    event: pursue
                onFail:
                  - "start_event: event=regroup"
                rewards:
                  1: ['message: message=Good work']
                  99: ['message: message=Impossible reward']
                stages:
                  0:
                    objectives:
                      defense:
                        type: timed_defense
                        attackers: [bandit]
                        approaches: [east, west]
                        defenders: [villager]
                        defensePoints: [square]
                        seed: -42
                """;

        var result = EventAuthoringPreview.preview(yaml, null, Map.of("valid", true));
        var plan = result.defenses().getFirst().plan();
        assertEquals(-42, plan.seed());
        assertEquals(List.of("pursue", "regroup"), result.transitions().stream()
                .map(EventAuthoringPreview.Transition::target).toList());
        assertEquals(List.of(1, 99), result.rewards().stream().map(EventAuthoringPreview.RewardTier::threshold).toList());
        assertTrue(result.notes().stream().anyMatch(note -> note.contains("maximum participation")));
        assertEquals(123, EventAuthoringPreview.preview(yaml, 123, Map.of("valid", true))
                .defenses().getFirst().plan().seed());
    }
}
