package de.erethon.questsxl.component.action;

import de.erethon.hecate.Hecate;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import org.bukkit.Material;

@QLoadableDoc(value = "complete_tutorial", description = "Marks the tutorial as done for the whole account. New characters skip it from then on.",
        shortExample = "complete_tutorial:",
        longExample = {"complete_tutorial:"})
public class CompleteTutorialAction extends QBaseAction {

    public CompleteTutorialAction() {}

    public CompleteTutorialAction(String id) {
        this.id = id;
    }

    @Override
    public void playInternal(Quester quester) {
        if (!conditions(quester)) return;
        execute(quester, player -> Hecate.getInstance().getHintManager().completeTutorial(player.getPlayer().getUniqueId()));
        onFinish(quester);
    }

    @Override
    public Material getIcon() {
        return Material.WRITTEN_BOOK;
    }
}
