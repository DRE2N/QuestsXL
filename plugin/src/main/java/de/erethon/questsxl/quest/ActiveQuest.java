package de.erethon.questsxl.quest;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.QStage;
import de.erethon.questsxl.event.QQuestProgressEvent;
import de.erethon.questsxl.player.QPlayer;
import net.kyori.adventure.text.Component;

import java.util.Comparator;

public class ActiveQuest {

    private final QuestsXL plugin = QuestsXL.get();

    private final QPlayer player;
    private final QQuest quest;
    private QStage currentStage;
    private QStage completedStage;

    private String objectiveDisplayText;
    private final HeldActions held = new HeldActions(this);
    /** The saved stage is not there anymore, so the current one has not begun yet. */
    private boolean stageLost;
    private boolean changed;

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
                .findFirst().orElseGet(() -> stageAfter(quest, stage));
        if (stageCompleted && currentStage.getId() == stage) completedStage = currentStage;
        if (currentStage.getId() != stage) {
            stageLost = true;
            changed = true;
            QuestsXL.log("Quest " + quest.getName() + " has no stage " + stage + " anymore. " + player.getName() + " goes on with stage " + currentStage.getId() + ".");
        }
        QuestsXL.debug(() -> "Loaded already started activeQuest for " + player.getPlayer().getName() + " with " + quest.getStages().size() + " stages.");
    }

    private static QStage stageAfter(QQuest quest, int stage) {
        return quest.getStages().stream().filter(candidate -> candidate.getId() > stage)
                .min(Comparator.comparingInt(QStage::getId)).orElse(quest.getStages().getLast());
    }

    /** Goes on with the quest after a login, or after it was replaced by a new version. */
    public void resume() {
        if (!player.getActiveQuests().containsKey(this)) return;
        if (changed) tellChanged();
        changed = false;
        held.resume();
        if (stageLost) {
            stageLost = false;
            activate(currentStage);
        } else if (hasCompletedStage()) {
            retryStageTransition();
        } else {
            currentStage.checkCompleted(player);
        }
    }

    public void tellChanged() {
        player.sendMessage(Component.translatable("qxl.quest.changed",
                quest.displayName() == null ? Component.text(quest.getName()) : quest.displayName().get()));
    }

    /** Takes over what is not saved in the database from the same quest in its version before. */
    public void takeOver(ActiveQuest before) {
        held.takeOver(before.held);
        if (!stageLost) objectiveDisplayText = before.objectiveDisplayText;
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
        player.finishQuest(this, true);
    }

    public void finishWithoutRewards(QPlayer player) {
        player.finishQuest(this, false);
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

    public HeldActions getHeld() {
        return held;
    }

    boolean isStageLost() {
        return stageLost;
    }

    /** The player is told about it once they are ready. */
    void markChanged() {
        changed = true;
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
