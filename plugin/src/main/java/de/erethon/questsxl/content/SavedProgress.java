package de.erethon.questsxl.content;

import de.erethon.questsxl.QuestsXL;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** What characters would lose if parts of a quest were removed or got another id. */
public final class SavedProgress {

    private SavedProgress() {
    }

    /**
     * Completes on a thread of the database, so the main thread may wait for it.
     *
     * @return how many characters are in a stage, by {@code stageId}, and how many have progress in an objective, by
     * {@code stageId/objectiveId}. An objective without a key has its position as id, such as {@code 1/@0}
     */
    public static CompletableFuture<Map<String, Integer>> of(String questId) {
        var database = QuestsXL.get().getDatabaseManager();
        return database.read(() -> {
            Map<String, Integer> result = new LinkedHashMap<>();
            database.getPlayerDao().countStages(questId).forEach(part -> result.put(String.valueOf(part.stage()), part.characters()));
            database.getPlayerDao().countObjectives(questId).forEach(part ->
                    result.merge(part.stage() + "/" + plainId(part.stage(), part.objective()), part.characters(), Integer::sum));
            return result;
        });
    }

    private static String plainId(int stage, String saved) {
        String id = saved.startsWith("stages." + stage + ".") ? saved.substring(("stages." + stage + ".").length()) : saved;
        if (id.matches("objectives\\[\\d+]")) return "@" + id.substring("objectives[".length(), id.length() - 1);
        return id.startsWith("objectives.") ? id.substring("objectives.".length()) : id;
    }
}
