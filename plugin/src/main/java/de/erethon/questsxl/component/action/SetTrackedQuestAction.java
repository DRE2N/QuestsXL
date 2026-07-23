package de.erethon.questsxl.component.action;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.quest.QQuest;

@QLoadableDoc(
        value = "set_tracked_quest",
        description = "Sets the quest that the player is currently tracking (e.g. shown in the sidebar). Priority is used to determine which event is shown if multiple actions are active. Quest has to be active.",
        shortExample = "set_tracked_event: event=example_event",
        longExample = {
                "set_tracked_quest:",
                "  quest: example_event",
                "  priority: 7"
        }
)
public class SetTrackedQuestAction extends QBaseAction {

    @QParamDoc(name = "quest", description = "ID of the quest to set as the tracked quest.")
    private String questId;
    @QParamDoc(name = "priority", description = "Priority. Higher values equal a higher priority", def = "1")
    private int priority = 0;


    @Override
    public void playInternal(Quester quester) {
        if (!conditions(quester)) return;
        QQuest target = questId == null && findTopParent() instanceof QQuest parentQuest
                ? parentQuest : QuestsXL.get().getQuestManager().getByName(questId);
        execute(quester, (QPlayer player) -> player.setTrackedQuest(target, priority));
        onFinish(quester);
    }


    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        questId = cfg.getString("quest", "");
        if (questId.isBlank()) questId = null;
        priority = cfg.getInt("priority", 1);
    }
}
