package de.erethon.questsxl.event;

import de.erethon.questsxl.livingworld.QEvent;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

import java.util.Set;
import java.util.UUID;

/** Called once for each run of an event, no matter how it ended. Not for playtests. */
public class QEventRunEndEvent extends Event {

    private static final HandlerList handlers = new HandlerList();

    private final QEvent event;
    private final String content;
    private final String site;
    private final String outcome;
    private final Set<UUID> present;
    private final Set<UUID> participants;

    public QEventRunEndEvent(@NotNull QEvent event, @NotNull String content, @NotNull String site, @NotNull String outcome,
                             @NotNull Set<UUID> present, @NotNull Set<UUID> participants) {
        this.event = event;
        this.content = content;
        this.site = site;
        this.outcome = outcome;
        this.present = present;
        this.participants = participants;
    }

    /** @return the event, which still has the values of this run */
    public @NotNull QEvent getEvent() {
        return event;
    }

    /** @return the id of the event, or of the recipe if it was an incident */
    public @NotNull String getContent() {
        return content;
    }

    /** @return the place of an incident, otherwise empty */
    public @NotNull String getSite() {
        return site;
    }

    public @NotNull String getOutcome() {
        return outcome;
    }

    /** @return the characters who were in range at any time */
    public @NotNull Set<UUID> getPresent() {
        return present;
    }

    /** @return the characters who contributed something */
    public @NotNull Set<UUID> getParticipants() {
        return participants;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return handlers;
    }

    public static HandlerList getHandlerList() {
        return handlers;
    }
}
