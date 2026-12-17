package de.erethon.questsxl.component.objective;

import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.script.QTranslatable;
import org.bukkit.entity.Player;
import de.erethon.questsxl.event.QCharacterLoginEvent;
import de.erethon.questsxl.player.QPlayer;

@QLoadableDoc(
        value = "login",
        description = "This objective is completed when the player logs in.",
        shortExample = "login:",
        longExample = {
                "login:",
        }
)
public class LoginObjective extends QBaseObjective<QCharacterLoginEvent> {

    @Override
    public void check(ActiveObjective active, QCharacterLoginEvent event) {
        if (!(active.getHolder() instanceof QPlayer player) || player.getPlayer() != event.getPlayer()
                || !conditions(event.getPlayer())) return;
        checkCompletion(active, this, player);
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        return QTranslatable.fromString("en=Login; de=Einloggen");
    }

    @Override
    public Class<QCharacterLoginEvent> getEventType() {
        return QCharacterLoginEvent.class;
    }
}
