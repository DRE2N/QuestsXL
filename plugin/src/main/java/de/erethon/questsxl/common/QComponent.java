package de.erethon.questsxl.common;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.entity.Player;

import de.erethon.questsxl.runtime.RuntimeStateSpec;
import java.util.Optional;

/**
 * A QComponent is a part of the QuestsXL plugin that can be loaded and unloaded from a QConfig.
 * QComponents can be nested and usually have a parent component.
 */
public interface QComponent extends ContextAware {

     /**
     * Get a player ObjectiveHolder from the player cache.
     * @param player the Bukkit player to get the ObjectiveHolder for
     * @return the ObjectiveHolder for the player
     */
    default QPlayer getPlayerHolder(Player player) {
        return QuestsXL.get().getDatabaseManager().getCurrentPlayer(player);
    }

    String id();

    default void load(QConfig cfg) {
        //
    }

    /** Runtime state is declared by the component that owns it, never by ActiveObjective. */
    default Optional<? extends RuntimeStateSpec<?>> runtimeStateSpec() {
        return Optional.empty();
    }

    default String componentPath() {
        return id();
    }

    default void setComponentPath(String path) {
    }
}
