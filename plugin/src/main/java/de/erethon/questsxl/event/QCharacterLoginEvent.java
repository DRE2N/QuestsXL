package de.erethon.questsxl.event;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;

/** Fired on the first character activation once its quest data is ready. */
public class QCharacterLoginEvent extends PlayerEvent {

    private static final HandlerList HANDLERS = new HandlerList();

    public QCharacterLoginEvent(Player player) {
        super(player);
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
