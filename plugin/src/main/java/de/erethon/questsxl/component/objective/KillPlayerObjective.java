package de.erethon.questsxl.component.objective;

import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.common.Quester;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.Map;

@QLoadableDoc(
        value = "kill_player",
        description = "This objective is completed by killing another player.",
        shortExample = "kill_player:",
        longExample = {
                "kill_player:",
        }
)
public class KillPlayerObjective extends QBaseObjective<PlayerDeathEvent> {

    @Override
    public void check(ActiveObjective active, PlayerDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        var killerPlayer = killer == null ? null : getRelevantPlayer(active, killer);
        if (killerPlayer == null || !conditions(killerPlayer, killerPlayer)) {
            return;
        }
        setRuntimeVariables(active, Map.of(
                "progress", new QVariable(active.getProgress() + 1),
                "goal", new QVariable(progressGoal)));
        checkCompletion(active, this, killerPlayer);
    }

    @Override
    protected QTranslatable getDefaultDisplayText(Player player) {
        if (progressGoal > 1) {
            return QTranslatable.fromString("en=Kill " + progressGoal + " players; de=Töte " + progressGoal + " Spieler");
        }
        return QTranslatable.fromString("en=Kill a player; de=Töte einen Spieler");
    }

    @Override
    public Class<PlayerDeathEvent> getEventType() {
        return PlayerDeathEvent.class;
    }
}
