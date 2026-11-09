package de.erethon.questsxl.location;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

public final class NamedLocationChangedEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final String locationId;
    private final boolean deleted;

    public NamedLocationChangedEvent(String locationId, boolean deleted, boolean asynchronous) {
        super(asynchronous);
        this.locationId = locationId;
        this.deleted = deleted;
    }

    public String getLocationId() {
        return locationId;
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
