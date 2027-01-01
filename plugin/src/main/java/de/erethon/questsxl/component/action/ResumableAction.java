package de.erethon.questsxl.component.action;

import de.erethon.questsxl.common.Quester;

/** An action that waits for something before it goes on. In a quest the rest also runs if the player leaves meanwhile. */
public interface ResumableAction extends QAction {

    /** Runs what comes after the wait. */
    void resume(Quester quester);
}
