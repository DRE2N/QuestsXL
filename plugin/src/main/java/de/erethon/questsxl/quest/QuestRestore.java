package de.erethon.questsxl.quest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.QRegistries;
import de.erethon.questsxl.common.QStage;
import de.erethon.questsxl.component.action.PlaceSceneryAction;
import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.component.objective.ActiveObjective;
import de.erethon.questsxl.component.objective.QObjective;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.player.QPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Puts a character back to where they were in a quest: after the login, and when the quest was replaced by a new version. */
public final class QuestRestore {

    private static final Pattern POSITION = Pattern.compile("objectives\\[(\\d+)]$");

    /** The progress in one objective, as it is saved. */
    public record Progress(int stage, String id, String type, int progress, boolean completed, String data) {
    }

    private QuestRestore() {
    }

    public static String objectiveId(QObjective<?> objective, QStage stage) {
        return "stages." + stage.getId() + "." + objective.componentPath();
    }

    public static Progress capture(ActiveObjective active) {
        return new Progress(active.getStage().getId(), objectiveId(active.getObjective(), active.getStage()),
                QRegistries.OBJECTIVES.getId(active.getObjective().getClass()), active.getProgress(), active.isCompleted(), data(active));
    }

    /** The progress in the current stage of a quest. */
    public static List<Progress> capture(ActiveQuest quest) {
        return quest.getPlayer().getCurrentObjectives().stream().filter(active -> active.getStage() == quest.getCurrentStage())
                .map(QuestRestore::capture).toList();
    }

    private static String data(ActiveObjective active) {
        JsonObject json = new JsonObject();
        json.addProperty("schema_version", 2);
        json.addProperty("activation_id", active.getActivationId().toString());
        json.addProperty("component_path", active.getComponentPath());
        json.add("component_state", active.serializeRuntimeState());
        json.addProperty("created_at", System.currentTimeMillis());
        return json.toString();
    }

    /** Starts the objectives of the current stage with this progress. Without progress they begin anew. */
    public static void apply(ActiveQuest quest, List<Progress> saved) {
        if (quest.isStageLost()) return; // Another stage begins as soon as the player is ready
        QPlayer player = quest.getPlayer();
        QStage stage = quest.getCurrentStage();
        boolean changed = false;
        List<Progress> moved = new ArrayList<>();
        for (Progress progress : saved) {
            if (progress.stage() != stage.getId()) continue;
            QObjective<?> objective = find(stage, progress);
            if (objective == null) moved.add(progress);
            else restore(quest, objective, progress);
        }
        for (Progress progress : moved) {
            changed = true;
            QObjective<?> objective = findByPosition(stage, progress);
            if (objective != null && !player.hasObjective(objective)) {
                restore(quest, objective, progress);
                continue;
            }
            QuestsXL.log("Quest " + quest.getQuest().getName() + " has no objective " + progress.id() + " of type " + progress.type()
                    + " anymore. " + player.getName() + " had " + progress.progress() + (progress.completed() ? " (completed)." : "."));
            quest.markChanged();
        }
        if (!quest.hasCompletedStage()) changed |= startMissing(quest);
        if (changed) QuestsXL.get().getDatabaseManager().saveQuestStage(quest);
        if (quest.hasCompletedStage()) return;
        quest.getQuest().getStartActions().forEach(action -> restoreScenery(player, action));
        stage.getStartActions().forEach(action -> restoreScenery(player, action));
    }

    private static QObjective<?> find(QStage stage, Progress progress) {
        for (QObjective<?> objective : stage.getGoals()) {
            if (progress.id().equals(objectiveId(objective, stage)) && hasType(objective, progress)) return objective;
        }
        return null;
    }

    /** For progress from before the objective got its key. */
    private static QObjective<?> findByPosition(QStage stage, Progress progress) {
        Matcher position = POSITION.matcher(progress.id());
        if (!position.find()) return null;
        int index = Integer.parseInt(position.group(1));
        List<QObjective> objectives = List.copyOf(stage.getGoals());
        return index < objectives.size() && hasType(objectives.get(index), progress) ? objectives.get(index) : null;
    }

    private static boolean hasType(QObjective<?> objective, Progress progress) {
        return progress.type().equals(QRegistries.OBJECTIVES.getId(objective.getClass()));
    }

    private static void restore(ActiveQuest quest, QObjective<?> objective, Progress progress) {
        QPlayer player = quest.getPlayer();
        if (player.hasObjective(objective)) return;
        try {
            JsonObject data = parse(progress.data());
            UUID activation = data.has("activation_id") ? UUID.fromString(data.get("activation_id").getAsString()) : UUID.randomUUID();
            JsonObject state = data.has("component_state") && data.get("component_state").isJsonObject()
                    ? data.getAsJsonObject("component_state") : new JsonObject();
            ActiveObjective active = ActiveObjective.restoring(player, quest.getQuest(), quest.getCurrentStage(), objective, activation);
            active.setProgress(progress.progress());
            active.setCompleted(progress.completed());
            player.addObjective(active);
            if (quest.hasCompletedStage() || progress.completed() && !objective.isPersistent()) return;
            active.resume(state);
            QuestsXL.get().getObjectiveEventManager().register(active);
        } catch (RuntimeException exception) {
            QuestsXL.get().getLogger().log(Level.WARNING, "Could not restore " + progress.id() + " of quest " + quest.getQuest().getName()
                    + " for " + player.getName(), exception);
        }
    }

    private static boolean startMissing(ActiveQuest quest) {
        QPlayer player = quest.getPlayer();
        QStage stage = quest.getCurrentStage();
        if (!stage.isCurrent(player)) return false;
        boolean started = false;
        for (QObjective<?> objective : stage.getGoals()) {
            if (player.hasObjective(objective)) continue;
            ActiveObjective active = ActiveObjective.restoring(player, quest.getQuest(), stage, objective);
            player.addObjective(active);
            try {
                active.start();
                QuestsXL.get().getObjectiveEventManager().register(active);
                started = true;
            } catch (RuntimeException exception) {
                player.getCurrentObjectives().remove(active);
                QuestsXL.get().getObjectiveEventManager().unregister(active);
                QuestsXL.get().addRuntimeError(new FriendlyError("Quest: " + quest.getQuest().getName(), "Could not start objective " + objectiveId(objective, stage),
                        exception, ""));
            }
        }
        return started;
    }

    private static void restoreScenery(QPlayer player, QAction action) {
        if (!(action instanceof PlaceSceneryAction scenery)) return;
        try {
            scenery.restore(player);
        } catch (RuntimeException exception) {
            QuestsXL.get().getLogger().log(Level.WARNING, "Could not show the scenery of a quest again for " + player.getName(), exception);
        }
    }

    private static JsonObject parse(String data) {
        if (data == null || data.isBlank()) return new JsonObject();
        try {
            return JsonParser.parseString(data) instanceof JsonObject json ? json : new JsonObject();
        } catch (RuntimeException ignored) {
            return new JsonObject();
        }
    }
}
