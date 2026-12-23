package de.erethon.questsxl.component.action;

import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.doc.QLoadableDoc;

@QLoadableDoc(
        value = "enter_combat_mode",
        description = "Enter combat mode with the held weapon. Has no effect if already in combat mode.",
        shortExample = "enter_combat_mode:",
        longExample = {"enter_combat_mode:"}
)
public final class EnterCombatModeAction extends CombatModeAction {

    @Override
    public void playInternal(Quester quester) {
        setCombatMode(quester, true);
    }
}
