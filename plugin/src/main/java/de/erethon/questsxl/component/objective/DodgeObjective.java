package de.erethon.questsxl.component.objective;

import de.erethon.hecate.events.PlayerDodgeEvent;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import org.bukkit.entity.Player;

@QLoadableDoc(
        value = "dodge",
        description = "Fulfilled when the player dodges in combat mode.",
        shortExample = "dodge: goal=2",
        longExample = {"dodge:", "  goal: 2"}
)
public class DodgeObjective extends QBaseObjective<PlayerDodgeEvent> {

    @Override
    public void check(ActiveObjective active, PlayerDodgeEvent event) {
        if (event.isSkill()) return;
        var player = getRelevantPlayer(active, event.getPlayer());
        if (player != null && conditions(active.getHolder(), player)) checkCompletion(active, this, player);
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        return QTranslatable.fromString("en=Dodge: double-tap <key:key.left> or <key:key.right>; de=Weiche aus: zweimal schnell <key:key.left> oder <key:key.right>");
    }

    @Override
    public Class<PlayerDodgeEvent> getEventType() {
        return PlayerDodgeEvent.class;
    }
}
