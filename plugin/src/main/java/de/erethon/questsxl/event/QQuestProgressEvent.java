package de.erethon.questsxl.event;

import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.quest.QQuest;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** Called when a player starts a quest, enters one of its stages, or has it no longer. Conditions and rewards do not depend on it. */
public class QQuestProgressEvent extends Event {

    public enum Step {
        STARTED,
        STAGE,
        COMPLETED,
        /** Gone without being completed, for example because a daily quest was replaced. */
        DROPPED
    }

    private static final HandlerList handlers = new HandlerList();

    private final QPlayer player;
    private final QQuest quest;
    private final Step step;
    private final int stage;
    private final long startedAt;

    public QQuestProgressEvent(@NotNull QPlayer player, @NotNull QQuest quest, @NotNull Step step, int stage, long startedAt) {
        this.player = player;
        this.quest = quest;
        this.step = step;
        this.stage = stage;
        this.startedAt = startedAt;
    }

    public @NotNull QPlayer getPlayer() {
        return player;
    }

    public @NotNull QQuest getQuest() {
        return quest;
    }

    public @NotNull Step getStep() {
        return step;
    }

    /** @return the position of the current stage in the quest, from 0. When the quest is over, the last one the player was in */
    public int getStage() {
        return stage;
    }

    /** @return when the player started the quest, in milliseconds. It is the same for all steps */
    public long getStartedAt() {
        return startedAt;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return handlers;
    }

    public static HandlerList getHandlerList() {
        return handlers;
    }
}
