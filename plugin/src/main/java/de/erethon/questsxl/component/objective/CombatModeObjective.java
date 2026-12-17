package de.erethon.questsxl.component.objective;

import de.erethon.hecate.events.CombatModeEnterEvent;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import org.bukkit.entity.Player;

@QLoadableDoc(
        value = "combat_mode",
        description = "Fulfilled when the player draws their weapon and enters combat mode.",
        shortExample = "combat_mode:",
        longExample = {"combat_mode:"}
)
public class CombatModeObjective extends QBaseObjective<CombatModeEnterEvent> {

    @Override
    public void check(ActiveObjective active, CombatModeEnterEvent event) {
        var player = getRelevantPlayer(active, event.getPlayer());
        if (player != null && conditions(active.getHolder(), player)) checkCompletion(active, this, player);
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        return QTranslatable.fromString("en=Draw your weapon with <key:key.swapOffhand>; de=Ziehe deine Waffe mit <key:key.swapOffhand>");
    }

    @Override
    public Class<CombatModeEnterEvent> getEventType() {
        return CombatModeEnterEvent.class;
    }
}
