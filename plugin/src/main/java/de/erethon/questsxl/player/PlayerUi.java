package de.erethon.questsxl.player;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.listener.TutorialListener;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/** Which of the displays around the edges of the screen a player should see. Other plugins ask here as well. */
public final class PlayerUi {

    private PlayerUi() {
    }

    /** Whether the player is still in the tutorial and should only see what it needs. */
    public static boolean isNewcomer(@NotNull Player player) {
        TutorialListener tutorial = QuestsXL.get().getTutorialListener();
        return tutorial != null && tutorial.isNewcomer(player);
    }

    public static boolean isInCutscene(@NotNull Player player) {
        return QuestsXL.get().getAnimationManager() != null && QuestsXL.get().getAnimationManager().isPlaying(player);
    }
}
