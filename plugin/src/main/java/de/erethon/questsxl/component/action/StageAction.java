package de.erethon.questsxl.component.action;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.QStage;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.quest.ActiveQuest;
import de.erethon.questsxl.quest.QQuest;

@QLoadableDoc(
        value = "stage",
        description = "Changes the current stage of a quest or event. This is a powerful actin that can be used for branching quests or events. " +
                "\nFor example, you could create a dialogue that gives the player a choice, and depending on the choice, you could set a different stage.",
        shortExample = "stage: id=example_quest; stage=1",
        longExample = {
                "stage:",
                "  id: example_event",
                "  stage: 99"
        }
)
public class StageAction extends QBaseAction {

    QuestsXL plugin = QuestsXL.get();
    @QParamDoc(name = "id", description = "The quest or event to change the stage of. Not required when run from event")
    String questID;
    @QParamDoc(name = "stage", description = "The stage to set", required = true)
    int stageID;

    @Override
    public void playInternal(Quester quester) {
        if (!conditions(quester)) return;
        if (quester instanceof QPlayer player) {
            QQuest quest = plugin.getQuestManager().getByName(questID);
            if (quest == null) {
                throw new RuntimeException("Quest " + questID + " does not exist. (StageAction in " + id() + ")");
            }
            if (!player.hasQuest(quest)) {
                return;
            }
            ActiveQuest active = player.getActive(quest.getName());
            if (active == null) {
                return;
            }
            QStage target = quest.findStage(stageID).orElseThrow(() ->
                    new IllegalArgumentException("Quest " + questID + " has no stage with id " + stageID));
            active.setCurrentStage(target);
        }
        if (quester instanceof QEvent event) {
            QEvent event1 = plugin.getEventManager().getByID(questID);
            if (event1 == null) { // If no event is provided, use self
                event.setCurrentStage(stageID);
                return;
            }
            event1.setCurrentStage(stageID);
        }
        onFinish(quester);
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        questID = cfg.getString("id");
        stageID = cfg.getInt("stage");
    }
}
