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
public class PlayCutsceneAction extends QBaseAction {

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
        // Looked up each time, because editing or moving a cutscene replaces it
        QCutscene cutscene = manager.getCutscene(cutsceneId);
        if (cutscene == null) {
            QuestsXL.log("Cutscene " + cutsceneId + " does not exist anymore.");
            onFinish(quester);
            return;
        }
        int[] remaining = {0};
        for (QPlayer viewer : viewers) {
            if (viewer.getPlayer() == null) continue;
            remaining[0]++;
            if (!cutscene.play(viewer.getPlayer(), () -> {
                if (--remaining[0] == 0) onFinish(quester);
            })) {
                remaining[0]--;
            }
        }
        if (remaining[0] == 0) onFinish(quester);
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        cutsceneId = cfg.getString("cutscene");
        if (manager.getCutscene(cutsceneId) == null) {
            throw new RuntimeException("Cutscene " + cutsceneId + " does not exist.");
        }
    }
}
