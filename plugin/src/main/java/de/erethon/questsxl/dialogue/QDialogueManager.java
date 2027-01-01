package de.erethon.questsxl.dialogue;

import de.erethon.bedrock.misc.FileUtil;
import de.erethon.bedrock.misc.Registry;
import de.erethon.papyrus.entities.CustomMob;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * @author Fyreum
 */
public class QDialogueManager extends Registry<String, QDialogue> {

    File folder;

    private final Registry<String, String> npcRegistry;
    private final Map<String, List<String>> npcDialogues;

    public QDialogueManager(File folder) {
        this.folder = folder;
        this.npcRegistry = new Registry<>();
        this.npcDialogues = new LinkedHashMap<>();
    }

    public void load() {
        for (File file : FileUtil.getFilesForFolder(folder)) {
            QDialogue dialogue = new QDialogue(file);
            // Left out: a click on its NPC would fail on the stages that are not there
            if (dialogue.isLoaded()) register(dialogue);
        }
        QuestsXL.log("Loaded " + size() + " dialogues.");
        QuestsXL.get().getServer().getScheduler().runTaskAsynchronously(QuestsXL.get(), DialoguePanel::prepare);
    }

    private void register(QDialogue dialogue) {
        add(dialogue.getName(), dialogue);
        // Only register NPC mapping if dialogue has an NPC ID
        if (dialogue.getNPCId() != null && !dialogue.getNPCId().trim().isEmpty()) {
            npcRegistry.add(dialogue.getNPCId(), dialogue.getName());
            npcDialogues.computeIfAbsent(dialogue.getNPCId(), ignored -> new ArrayList<>())
                    .add(dialogue.getName());
        }
    }

    /**
     * Whoever is in the old version of the dialogue finishes it.
     *
     * @param replacement null if the dialogue is gone
     */
    public void replace(String name, @Nullable QDialogue replacement) {
        QDialogue old = get(name);
        if (old != null) {
            removeKey(name);
            npcRegistry.remove(name);
            List<String> sameNpc = npcDialogues.get(old.getNPCId());
            if (sameNpc != null) sameNpc.remove(name);
        }
        if (replacement == null) return;
        register(replacement);
        QuestsXL.get().getServer().getScheduler().runTaskAsynchronously(QuestsXL.get(), DialoguePanel::prepare);
    }

    public void onNPCRightClick(String npcId, Player player) {
        List<String> dialogueIds = npcDialogues.get(npcId);
        if (dialogueIds == null || dialogueIds.isEmpty()) {
            return;
        }
        QPlayer qPlayer = QuestsXL.get().getDatabaseManager().getCurrentPlayer(player);
        if (qPlayer == null || !qPlayer.isDataLoaded()) {
            return;
        }

        Entity clickedNpc = findNearestNpc(npcId, player);
        UUID clickedNpcId = clickedNpc != null ? clickedNpc.getUniqueId() : null;

        // Check if player already has an active dialogue with this exact NPC.
        // Keep the ID fallback for callers running on an older Papyrus build.
        boolean hadActiveDialogue = qPlayer.getActiveDialogue() != null
                && Objects.equals(qPlayer.getActiveDialogue().getDialogue().getNPCId(), npcId)
                && (clickedNpcId == null || qPlayer.getActiveDialogue().wasStartedByNpc(clickedNpcId));

        if (hadActiveDialogue) {
            qPlayer.getActiveDialogue().continueDialogue();
            return;
        }
        if (qPlayer.isInConversation() || qPlayer.getActiveDialogue() != null) {
            return;
        }

        // Multiple conditional dialogues may share an NPC. Start the first one whose
        // complete condition tree currently passes instead of keeping only one mapping.
        for (String dialogueId : dialogueIds) {
            QDialogue dialogue = get(dialogueId);
            if (dialogue != null && dialogue.canStartFromNPC() && dialogue.canStart(qPlayer)) {
                dialogue.startAfterConditionCheck(qPlayer, null, clickedNpcId);
                return;
            }
        }
    }

    static Entity findNearestNpc(String npcId, Player player) {
        Entity nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (Entity entity : player.getNearbyEntities(8, 8, 8)) {
            if (!(entity instanceof CustomMob customMob)
                    || customMob.getPapyrusId() == null
                    || !customMob.getPapyrusId().equalsIgnoreCase(npcId)) {
                continue;
            }
            double distance = entity.getLocation().distanceSquared(player.getLocation());
            if (distance < nearestDistance) {
                nearest = entity;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    /** Gives players back their controls. */
    public void shutdown() {
        for (Player player : QuestsXL.get().getServer().getOnlinePlayers()) {
            QPlayer qPlayer = QuestsXL.get().getDatabaseManager().getCachedCurrentPlayer(player);
            if (qPlayer != null && qPlayer.getActiveDialogue() != null) {
                qPlayer.getActiveDialogue().cancel();
            }
        }
    }

    public Registry<String, String> getNPCRegistry() {
        return npcRegistry;
    }
}
