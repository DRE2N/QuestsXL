package de.erethon.questsxl.dialogue;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.player.QPlayer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.translation.GlobalTranslator;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashSet;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.UUID;

/**
 * @author Fyreum
 */
public class ActiveDialogue extends BukkitRunnable {

    public static final long TIMER_PERIOD = 5;
    private static final double MAX_NPC_DISTANCE_SQUARED = 8.0 * 8.0;

    private final QPlayer qPlayer;
    private final QDialogue dialogue;
    private final UUID npcEntityId;
    private final Set<Integer> visitedStages = new HashSet<>();
    private int currentStageIndex;
    private QActiveDialogueStage activeStage;
    private int passedTicks;
    private int messageDelay;
    private boolean isFirstRun = true;
    private boolean waitingForPlayerChoice = false;
    private final Runnable onFinish;
    private boolean finishCallbackRan = false;

    public ActiveDialogue(QPlayer qPlayer, QDialogue dialogue) {
        this(qPlayer, dialogue, null, null);
    }

    public ActiveDialogue(QPlayer qPlayer, QDialogue dialogue, Runnable onFinish) {
        this(qPlayer, dialogue, onFinish, null);
    }

    public ActiveDialogue(QPlayer qPlayer, QDialogue dialogue, Runnable onFinish, UUID npcEntityId) {
        this.qPlayer = qPlayer;
        this.dialogue = dialogue;
        this.npcEntityId = npcEntityId;
        this.currentStageIndex = 0;
        this.activeStage = null; // Initialize as null, will be set in activeStage() method
        this.passedTicks = 0;
        this.messageDelay = 0;
        this.onFinish = onFinish;
    }

    public BukkitTask start() {
        qPlayer.setActiveDialogue(this);
        qPlayer.setInConversation(true);
        return runTaskTimer(QuestsXL.get(), 0, TIMER_PERIOD);
    }

    @Override
    public void run() {
        if (isTooFarFromNpc()) {
            cancel();
            return;
        }

        // Don't auto-continue if we're waiting for player to make a choice
        if (waitingForPlayerChoice) {
            return;
        }

        // On first run, just send the first message and set up timing
        if (isFirstRun) {
            isFirstRun = false;
            continueDialogue();
            return;
        }

        if ((passedTicks += TIMER_PERIOD) >= messageDelay) {
            continueDialogue();
        }
    }

    public void continueDialogue() {
        // If we were waiting for player choice and they explicitly continued,
        // execute the default option if one exists
        boolean wasWaitingForChoice = waitingForPlayerChoice;
        waitingForPlayerChoice = false;

        passedTicks = 0;
        if (activeStage == null) {
            activeStage = activeStage();
            if (activeStage == null) {
                return;
            }
        }
        try {
            messageDelay = activeStage.sendMessage(dialogue.getSenderName());
        } catch (NoSuchElementException e) {
            activeStage.onFinish();
            if (activeStage.autoNext) {
                try {
                    activeStage = nextStage();
                    if (activeStage == null || !activeStage.canStart(qPlayer)) {
                        cancel();
                    }
                } catch (IndexOutOfBoundsException e2) {
                    finish();
                }
            } else {
                if (!activeStage.hasDialogueOptions()) {
                    finish();
                    return;
                }

                // Confirm the highlighted option only when the player explicitly continues
                // (for example by clicking the NPC again), never from the automatic timer.
                if (wasWaitingForChoice) {
                    DialogueOption selectedOption = activeStage.getSelectedOption();
                    if (selectedOption != null) {
                        selectedOption.execute(qPlayer.getPlayer());
                        return;
                    }
                }

                // Set flag to stop automatic continuation and wait for player input
                waitingForPlayerChoice = true;
            }
        }
    }

    public QActiveDialogueStage activeStage() {
        if (activeStage == null) {
            QDialogueStage stage = dialogue.getStages().get(currentStageIndex);
            if (stage == null) {
                finish();
                return null;
            }

            boolean isRevisited = visitedStages.contains(currentStageIndex);

            activeStage = stage.start(qPlayer);

            if (isRevisited) {
                activeStage.setRevisited(true);
            }
            visitedStages.add(currentStageIndex);
        }
        return activeStage;
    }

    /**
     * @throws IndexOutOfBoundsException if there is no next stage
     */
    public QActiveDialogueStage nextStage() throws IndexOutOfBoundsException {
        activeStage = null;
        currentStageIndex++;
        return activeStage();
    }

    @Override
    public void cancel() {
        cancel("\n&7&oGespräch wurde abgebrochen\n");
    }

    public void finish() {
        cancel("\n&7&oGespräch wurde erfolgreich beendet\n");
        if (!finishCallbackRan && onFinish != null) {
            finishCallbackRan = true;
            onFinish.run();
        }
    }

    public boolean changeSelectedOption(int direction) {
        return waitingForPlayerChoice && activeStage != null && activeStage.changeSelectedOption(direction);
    }

    public boolean wasStartedByNpc(UUID entityId) {
        return npcEntityId != null && npcEntityId.equals(entityId);
    }

    public void transitionToStage(int stageIndex) {
        if (!dialogue.getStages().containsKey(stageIndex)) {
            finish();
            return;
        }

        currentStageIndex = stageIndex;
        activeStage = null;
        passedTicks = 0;
        messageDelay = 0;

        activeStage = activeStage();
        if (!activeStage.canStart(qPlayer)) {
            cancel();
            return;
        }

        continueDialogue();
    }

    private void cancel(String msg) {
        qPlayer.setActiveDialogue(null);
        qPlayer.setInConversation(false);
        qPlayer.sendMessagesInQueue(false);
        String senderName = PlainTextComponentSerializer.plainText().serialize(GlobalTranslator.render(dialogue.getSenderName().get(), qPlayer.getPlayer().locale()));
        qPlayer.endDialogueAndSendRecollection(senderName);
        super.cancel();
    }

    public QDialogue getDialogue() {
        return dialogue;
    }

    private boolean isTooFarFromNpc() {
        if (npcEntityId == null) {
            return false;
        }
        Entity npc = QuestsXL.get().getServer().getEntity(npcEntityId);
        if (npc == null || !npc.isValid()) {
            return true;
        }
        Location playerLocation = qPlayer.getPlayer().getLocation();
        return playerLocation.getWorld() != npc.getWorld()
                || playerLocation.distanceSquared(npc.getLocation()) > MAX_NPC_DISTANCE_SQUARED;
    }
}
