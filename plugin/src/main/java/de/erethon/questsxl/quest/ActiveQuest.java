package de.erethon.questsxl.quest;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.QStage;
import de.erethon.questsxl.player.QPlayer;

public class ActiveQuest {

    private final QuestsXL plugin = QuestsXL.get();

    private final QPlayer player;
    private final QQuest quest;
    private QStage currentStage;

    private String objectiveDisplayText;

    public ActiveQuest(QPlayer player, QQuest quest) {
        this.player = player;
        this.quest = quest;
        QStage start = quest.getStages().get(0);
        this.currentStage = start;
        QuestsXL.log("Created new activeQuest for " + player.getPlayer().getName() + " with " + quest.getStages().size() + " stages.");
    }

    public ActiveQuest(QPlayer player, QQuest quest, int stage) {
        this.player = player;
        this.quest = quest;
        this.currentStage = quest.getStages().stream()
                .filter(candidate -> candidate.getId() == stage)
                .findFirst()
                .orElseGet(() -> stage >= 0 && stage < quest.getStages().size()
                        ? quest.getStages().get(stage) : quest.getStages().getFirst());
        QuestsXL.log("Loaded already started activeQuest for " + player.getPlayer().getName() + " with " + quest.getStages().size() + " stages.");
    }

    public void start() {
        currentStage.start(player);
    }

    public void progress(QPlayer player) {
        QuestsXL.log("Progressing quest " + quest.getName() + " for " + player.getPlayer().getName());
        QStage next = null;
        int currentIndex = quest.getStages().indexOf(currentStage);
        if (currentIndex >= 0 && currentIndex + 1 < quest.getStages().size()) {
            next = quest.getStages().get(currentIndex + 1);
        }
        if (next == null) {
            finish(player);
            return;
        }
        transitionTo(next);
        plugin.debug(player.getPlayer().getName() + " progressed to stage " + currentStage.toString() + " of " + quest.getName() + ".");
    }

    public void finish(QPlayer player) {
        quest.reward(player);
        QuestsXL.log(player.getPlayer().getName() + " finished quest " + quest.getName());
        player.removeActive(this);
        player.completeQuest(this.getQuest(), System.currentTimeMillis());

        // Notify periodic quest manager
        if (plugin.getPeriodicQuestManager() != null) {
            plugin.getPeriodicQuestManager().onQuestComplete(player, quest);
        }
    }

    public void finishWithoutRewards(QPlayer player) {
        QuestsXL.log(player.getPlayer().getName() + " finished quest " + quest.getName() + " without rewards.");
        player.removeActive(this);
        player.completeQuest(this.getQuest(), System.currentTimeMillis());
    }

    public QStage getCurrentStage() {
        return currentStage;
    }

    public void setCurrentStage(QStage currentStage) {
        if (!quest.getStages().contains(currentStage)) {
            throw new IllegalArgumentException("Stage " + currentStage.getId() + " does not belong to quest " + quest.getName());
        }
        transitionTo(currentStage);
    }

    private void transitionTo(QStage nextStage) {
        QStage previousStage = this.currentStage;
        player.removeObjectives(objective -> objective.getCompletable() == quest && objective.getStage() == previousStage);
        this.currentStage = nextStage;
        nextStage.start(player);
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
