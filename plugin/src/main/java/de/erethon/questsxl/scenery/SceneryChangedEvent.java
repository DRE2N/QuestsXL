package de.erethon.questsxl.scenery;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;

/** The team has saved or deleted scenery in the game. */
public final class SceneryChangedEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String id;
    private final Path file;
    private final boolean deleted;

    SceneryChangedEvent(@NotNull String id, @NotNull Path file, boolean deleted) {
        this.id = id;
        this.file = file;
        this.deleted = deleted;
    }

    public @NotNull String getId() {
        return id;
    }

    public @NotNull Path getFile() {
        return file;
    }

    public boolean isDeleted() {
        return deleted;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
