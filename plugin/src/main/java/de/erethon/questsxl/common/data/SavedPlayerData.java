package de.erethon.questsxl.common.data;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * What the database knows about the scores and discoveries of a character, so that only changes are written. Only used
 * by the ordered operations of the character, one at a time.
 */
public final class SavedPlayerData {

    private Map<String, Integer> scores = Map.of();
    private String exploration;

    /** @param exploration null if it stays as it is */
    record Changes(Map<String, Integer> scores, String exploration) {
        boolean isEmpty() {
            return scores.isEmpty() && exploration == null;
        }
    }

    Changes changes(Map<String, Integer> newScores, String newExploration) {
        Map<String, Integer> changed = new HashMap<>();
        newScores.forEach((score, value) -> {
            if (!value.equals(scores.get(score))) changed.put(score, value);
        });
        return new Changes(changed, Objects.equals(exploration, newExploration) ? null : newExploration);
    }

    /** Call this after the data has been written or read. */
    void set(Map<String, Integer> scores, String exploration) {
        this.scores = Map.copyOf(scores);
        if (exploration != null) this.exploration = exploration;
    }
}
