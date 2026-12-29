package de.erethon.questsxl.dialogue;

import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.player.QPlayer;

/**
 * @author Fyreum
 */
public class QActiveDialogueStage extends QDialogueStage {

    private final QPlayer qPlayer;
    private boolean finished = false;

    protected QActiveDialogueStage(QPlayer qPlayer, QDialogueStage stage) {
        super(stage);
        this.qPlayer = qPlayer;
    }

    /** Only the first time. */
    void playActions() {
        if (finished) return;
        finished = true;
        for (QAction action : actions) {
            action.play(qPlayer);
        }
    }

    /** The answer that is selected at first. */
    int getDefaultIndex() {
        for (int index = 0; index < dialogueOptions.size(); index++) {
            if (dialogueOptions.get(index).isDefault()) return index;
        }
        return 0;
    }
}
