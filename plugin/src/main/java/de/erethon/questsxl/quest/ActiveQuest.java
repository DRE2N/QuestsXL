package de.erethon.questsxl.quest;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.QStage;
import de.erethon.questsxl.event.QQuestProgressEvent;
import de.erethon.questsxl.player.QPlayer;

public class ActiveQuest {

    private final QuestsXL plugin = QuestsXL.get();

    private final QPlayer player;
    private final QQuest quest;
    private QStage currentStage;
    private QStage completedStage;

    private String objectiveDisplayText;

    public ActiveQuest(QPlayer player, QQuest quest) {
        this.player = player;
        this.quest = quest;
        QStage start = quest.getStages().get(0);
        this.currentStage = start;
        QuestsXL.debug(() -> "Created new activeQuest for " + player.getPlayer().getName() + " with " + quest.getStages().size() + " stages.");
    }

    public ActiveQuest(QPlayer player, QQuest quest, int stage, boolean stageCompleted) {
        this.player = player;
        this.quest = quest;
        this.currentStage = quest.getStages().stream()
                .filter(candidate -> candidate.getId() == stage)
                .findFirst()
                .orElseGet(() -> stage >= 0 && stage < quest.getStages().size()
                        ? quest.getStages().get(stage) : quest.getStages().getFirst());
        if (stageCompleted && currentStage.getId() == stage) completedStage = currentStage;
        QuestsXL.debug(() -> "Loaded already started activeQuest for " + player.getPlayer().getName() + " with " + quest.getStages().size() + " stages.");
    }

    public void start() {
        QStage first = currentStage;
        report(QQuestProgressEvent.Step.STARTED, player.getActiveQuests().get(this));
        quest.runStartActions(player);
        if (first.isCurrent(player)) activate(first);
    }

    public void completeStage(QStage stage) {
        if (!stage.isCurrent(player) || completedStage == stage) return;
        completedStage = stage;
        plugin.getDatabaseManager().saveQuestStage(this);
        stage.runCompleteActions(player);
        if (stage.isCurrent(player)) progress(player);
    }

    public boolean hasCompletedStage() {
        return currentStage == completedStage;
    }

    public void retryStageTransition() {
        if (hasCompletedStage() && currentStage.isCurrent(player)) progress(player);
    }

    public void progress(QPlayer player) {
        if (!currentStage.isCurrent(player)) return;
        int index = quest.getStages().indexOf(currentStage);
        if (index + 1 < quest.getStages().size()) {
            setCurrentStage(quest.getStages().get(index + 1));
        } else {
            finish(player);
        }
    }

    public void finish(QPlayer player) {
        if (!player.finishQuest(this)) return;
        quest.reward(player);
        if (plugin.getPeriodicQuestManager() != null) {
            plugin.getPeriodicQuestManager().onQuestComplete(player, quest);
        }
    }

    public void finishWithoutRewards(QPlayer player) {
        player.finishQuest(this);
    }

    public QStage getCurrentStage() {
        return currentStage;
    }

    public boolean setCurrentStage(QStage nextStage) {
        if (!quest.getStages().contains(nextStage)) {
            throw new IllegalArgumentException("Stage " + nextStage.getId() + " does not belong to quest " + quest.getName());
        }
        if (!currentStage.isCurrent(player) || nextStage == currentStage || !nextStage.canStart(player)) return false;
        QStage previousStage = currentStage;
        for (var objective : java.util.List.copyOf(player.getCurrentObjectives())) {
            if (objective.getCompletable() == quest && objective.getStage() == previousStage) {
                plugin.getObjectiveEventManager().unregister(objective);
                player.getCurrentObjectives().remove(objective);
            }
        }
        currentStage = nextStage;
        completedStage = null;
        objectiveDisplayText = null;
        report(QQuestProgressEvent.Step.STAGE, player.getActiveQuests().get(this));
        activate(nextStage);
        return true;
    }

    /** @param startedAt null if the player does not have the quest anymore */
    public void report(QQuestProgressEvent.Step step, Long startedAt) {
        if (startedAt == null) return;
        new QQuestProgressEvent(player, quest, step, quest.getStages().indexOf(currentStage), startedAt).callEvent();
    }

    private void activate(QStage stage) {
        if (!stage.start(player)) {
            if (stage.isCurrent(player)) player.removeActive(this);
            return;
        }
        if (stage.isCurrent(player)) {
            plugin.getDatabaseManager().saveQuestStage(this);
            stage.checkCompleted(player);
        }
    }

    public QPlayer getPlayer() {
        return player;
    }

    public QQuest getQuest() {
        return quest;
    }

    public String getObjectiveDisplayText() {
        return objectiveDisplayText;
    }

    public void setObjectiveDisplayText(String objectiveDisplayText) {
        this.objectiveDisplayText = objectiveDisplayText;
    }

    public int getCurrentStageIndex() {
        return currentStage.getId();
    }
}
