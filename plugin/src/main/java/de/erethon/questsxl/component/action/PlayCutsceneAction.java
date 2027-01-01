package de.erethon.questsxl.component.action;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.animation.AnimationManager;
import de.erethon.questsxl.animation.QCutscene;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.quest.HeldActions;
import de.erethon.questsxl.quest.QQuest;
import de.erethon.questsxl.runtime.RuntimeScope;
import java.util.List;

@QLoadableDoc(
        value = "play_cutscene",
        description = "Plays a cutscene. The cutscene needs to be created first.",
        shortExample = "play_cutscene: cutscene=example_cutscene",
        longExample = {
                "play_cutscene:",
                "  cutscene: example_cutscene",
        }
)
public class PlayCutsceneAction extends QBaseAction implements ResumableAction {

    AnimationManager manager = QuestsXL.get().getAnimationManager();

    @QParamDoc(name = "cutscene", description = "The ID of the cutscene to play", required = true)
    String cutsceneId;

    @Override
    public void playInternal(Quester quester) {
        if (!conditions(quester)) return;
        List<QPlayer> viewers;
        if (quester instanceof QPlayer player) {
            viewers = List.of(player);
        } else if (quester instanceof QEvent event) {
            viewers = List.copyOf(event.getPlayersInRange());
        } else {
            viewers = List.of();
        }
        // Closed already in what an event does at its end
        RuntimeScope stage = quester instanceof QEvent event ? event.getStageTasks() : null;
        RuntimeScope scope = stage == null || stage.isClosed() ? null : stage;
        // Looked up each time, because editing or moving a cutscene replaces it
        QCutscene cutscene = manager.getCutscene(cutsceneId);
        if (cutscene == null) {
            QuestsXL.log("Cutscene " + cutsceneId + " does not exist anymore.");
            onFinish(quester);
            return;
        }
        HeldActions held = HeldActions.of(quester, this);
        if (held != null) {
            Runnable goOn = held.hold(this);
            if (!cutscene.play(viewers.getFirst().getPlayer(), goOn)) goOn.run();
            return;
        }
        int[] remaining = {0};
        for (QPlayer viewer : viewers) {
            if (viewer.getPlayer() == null) continue;
            remaining[0]++;
            if (!cutscene.play(viewer.getPlayer(), () -> {
                if (--remaining[0] == 0 && isStillThere(quester, scope)) onFinish(quester);
            })) {
                remaining[0]--;
            }
        }
        if (remaining[0] == 0) onFinish(quester);
    }

    /** The cutscene may have ended because the player left or the event did. */
    private static boolean isStillThere(Quester quester, RuntimeScope scope) {
        if (quester instanceof QPlayer player) return !player.isClosed() && player.getPlayer().isOnline();
        return scope == null || !scope.isClosed();
    }

    @Override
    public void resume(Quester quester) {
        onFinish(quester);
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        cutsceneId = cfg.getString("cutscene");
        if (manager.getCutscene(cutsceneId) == null) {
            throw new RuntimeException("Cutscene " + cutsceneId + " does not exist.");
        }
        if (findTopParent() instanceof QQuest quest) quest.addResumable(this);
    }
}
