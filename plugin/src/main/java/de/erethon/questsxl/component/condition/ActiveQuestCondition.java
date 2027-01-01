package de.erethon.questsxl.component.condition;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.quest.QQuest;

@QLoadableDoc(
        value = "active_quest",
        description = "Checks if the player has the specified quest active.",
        shortExample = "active_quest: quest=example_quest",
        longExample = {
                "active_quest:",
                "  quest: example_quest",
        }
)
public class ActiveQuestCondition extends QBaseCondition {

    @QParamDoc(name = "quest", description = "The ID of the quest.", required = true)
    String questName;

    @Override
    public boolean checkInternal(Quester quester) {
        if (quester instanceof QPlayer player) {
            // Looked up now: dialogues load before quests, and a quest can name one from a later file.
            QQuest quest = QuestsXL.get().getQuestManager().getByName(questName);
            if (quest != null && player.hasQuest(quest)) {
                return success(quester);
            }
        }
        return fail(quester);
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        questName = cfg.getString("quest");
    }

}
