package de.erethon.hermes;

import de.erethon.questsxl.livingworld.EventParticipationProfile;
import de.erethon.questsxl.simulation.SimulatedRun;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ScriptSimulationTest {
    private static final String DEFENSE = """
            onFinish: ['message: Won']
            stages:
              - id: 0
                objectives:
                  - key: defense
                    type: timed_defense
                    attackers: [bandit]
                    approaches: [east, west]
                    defenders: [villager]
                    defensePoints: [square]
                    seed: -42
            """;

    @Test
    void simulatesTheWavesOfASeed() {
        ScriptSimulation simulation = run(DEFENSE, null);
        var plan = simulation.defenses().getFirst().plan();
        assertEquals(-42, plan.seed());
        assertEquals("stages.0.objectives.defense", simulation.defenses().getFirst().path());
        SimulatedRun alone = simulation.report().runs().get(1);
        assertEquals(SimulatedRun.Outcome.COMPLETED, alone.outcome());
        assertEquals(plan.killGoal(), alone.participants().getFirst().participation());
        assertEquals(List.of(), simulation.report().findings());
        assertEquals(123, run(DEFENSE, 123).defenses().getFirst().plan().seed());
    }

    @Test
    void explainsWhatCannotBeSimulated() {
        assertThrows(IllegalArgumentException.class, () -> run("stages: [", null));
        assertThrows(IllegalArgumentException.class, () -> run("range: 5", null));
    }

    private static ScriptSimulation run(String yaml, Integer seed) {
        return ScriptSimulation.run(HermesContentType.EVENTS, "folder/test.yml", yaml, 3, seed, Map.of(), id -> EventParticipationProfile.NONE);
    }
}
