package de.erethon.questsxl.component.action;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.events.CombatModeReason;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.player.QPlayer;

abstract class CombatModeAction extends QBaseAction {
    protected final void setCombatMode(Quester quester, boolean enabled) {
        if (!conditions(quester)) return;
        execute(quester, (QPlayer player) -> {
            HCharacter character = Hecate.getInstance().getDatabaseManager().getCurrentCharacter(player.getPlayer());
            if (character != null && character.isInCastMode() != enabled) {
                character.switchCastMode(CombatModeReason.PLUGIN, enabled);
            }
        });
        onFinish(quester);
    }
}
