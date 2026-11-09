package de.erethon.questsxl.dialogue;

import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.player.QPlayer;

import java.util.Map;
import java.util.NoSuchElementException;

/**
 * @author Fyreum
 */
public class QActiveDialogueStage extends QDialogueStage {

    protected final QPlayer qPlayer;
    private boolean finished = false;
    private boolean isRevisited = false;
    private int selectedOptionIndex;
    private QTranslatable lastMessage;
    private QTranslatable lastSender;

    protected QActiveDialogueStage(QPlayer qPlayer, QDialogueStage stage) {
        super(stage);
        this.qPlayer = qPlayer;
        this.selectedOptionIndex = findInitialOptionIndex();
    }

    public void setRevisited(boolean isRevisited) {
        this.isRevisited = isRevisited;
    }

    public int sendMessage(QTranslatable sender) throws NoSuchElementException {
        if (isRevisited && !messages.isEmpty()) {
            // For revisited stages, show only the last message and then go directly to actions
            Map.Entry<QTranslatable, Integer> lastEntry = null;

            // Get the last message
            while (!messages.isEmpty()) {
                lastEntry = messages.pop();
            }

            if (lastEntry != null) {
                lastMessage = lastEntry.getKey();
                lastSender = sender;
                qPlayer.sendConversationMsg(lastEntry.getKey(), sender, maxMessageCount, maxMessageCount, false);
            }

            // Immediately show actions
            onFinish();
            return 0; // No delay for revisited stages
        } else {
            // Normal behavior for new stages
            Map.Entry<QTranslatable, Integer> entry = messages.pop();
            boolean hasMoreMessages = !messages.isEmpty();
            lastMessage = entry.getKey();
            lastSender = sender;
            qPlayer.sendConversationMsg(entry.getKey(), sender, maxMessageCount - messages.size(), maxMessageCount, hasMoreMessages);
            return entry.getValue();
        }
    }

    public boolean isCompleted() {
        return messages.isEmpty();
    }

    public void onFinish() {
        if (finished) {
            return;
        }
        finished = true;
        showOptions();
        for (QAction postAction : actions) {
            postAction.play(qPlayer);
        }
    }

    public DialogueOption getDefaultOption() {
        for (DialogueOption option : dialogueOptions) {
            if (option.isDefault()) {
                return option;
            }
        }
        return null;
    }

    public DialogueOption getSelectedOption() {
        if (dialogueOptions.isEmpty()) {
            return null;
        }
        return dialogueOptions.get(selectedOptionIndex);
    }

    public boolean changeSelectedOption(int direction) {
        if (!finished || dialogueOptions.isEmpty() || direction == 0) {
            return false;
        }
        selectedOptionIndex = Math.floorMod(selectedOptionIndex + direction, dialogueOptions.size());
        if (lastMessage != null && lastSender != null) {
            qPlayer.redrawConversationMsg(lastMessage, lastSender, maxMessageCount, maxMessageCount, false);
        }
        showOptions();
        return true;
    }

    public boolean hasDialogueOptions() {
        return !dialogueOptions.isEmpty();
    }

    private int findInitialOptionIndex() {
        for (int index = 0; index < dialogueOptions.size(); index++) {
            if (dialogueOptions.get(index).isDefault()) {
                return index;
            }
        }
        return 0;
    }

    private void showOptions() {
        for (int index = 0; index < dialogueOptions.size(); index++) {
            dialogueOptions.get(index).show(qPlayer.getPlayer(), index == selectedOptionIndex);
        }
    }
}
