package de.erethon.hermes;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class QuestProgressTest {
    private static final String LIVE = """
            stages:
              - id: 1
                objectives:
                  - 'kill_mob: mob=Bandit'
                  - 'location: x=1'
              - id: 2
                objectives:
                  - key: talk
                    type: entity_interact
            """;

    @Test
    void findsWhatIsGoneOrCalledDifferently() {
        String next = """
                stages:
                  - id: 1
                    objectives:
                      - key: '@1'
                        type: location
                      - key: wait_1
                        type: wait
                  - id: 3
                    objectives: []
                """;
        List<QuestProgress.Part> removed = QuestProgress.removed(LIVE, next, Map.of());
        assertEquals(List.of(new QuestProgress.Part("1", "@0", "kill_mob"), new QuestProgress.Part("2", null, null)), removed);

        var losses = QuestProgress.losses("a.yml", "a", removed, Map.of("1", 5, "1/@0", 3, "1/@1", 4, "2", 2, "2/talk", 2));
        assertEquals(List.of(new QuestProgress.Loss("a.yml", "a", "1", "@0", "kill_mob", 3), new QuestProgress.Loss("a.yml", "a", "2", null, null, 2)), losses);
        assertEquals(3, QuestProgress.losses("a.yml", "a", removed, Map.of("1/stages.1.objectives[0]", 3)).getFirst().characters());
    }

    @Test
    void idsWrittenOutByPositionLoseNothing() {
        String next = LIVE.replace("- 'kill_mob: mob=Bandit'", "- {key: '@0', type: kill_mob, mob: Bandit}").replace("- 'location: x=1'", "- {key: '@1', type: location, x: 1}");
        assertEquals(List.of(), QuestProgress.removed(LIVE, next, Map.of()));
    }
}
