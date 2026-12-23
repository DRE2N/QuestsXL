package de.erethon.questsxl.component.action;

import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.doc.QLoadableDoc;

@QLoadableDoc(
        value = "leave_combat_mode",
        description = "Puts the weapon away, so the player leaves combat mode. Does nothing for players who are not in combat mode.",
        shortExample = "leave_combat_mode:",
        longExample = {"leave_combat_mode:"}
)
public class LeaveCombatModeAction extends CombatModeAction {

    @Override
    public void playInternal(Quester quester) {
        setCombatMode(quester, false);
    }
}
