package de.erethon.questsxl.component.condition;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.doc.QLoadableDoc;
import de.erethon.questsxl.common.doc.QParamDoc;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.player.QPlayer;

import java.util.Map;

enum Mode {
    IN_RANGE_EVENT,
    PARTICIPATING,
    IN_RANGE_PLAYER
}

@QLoadableDoc(
        value = "players_in_range",
        description = "Checks if the specified event or player has a certain amount of players in range.",
        shortExample = "players_in_range: event=example_event; min_players=1; max_players=5; mode=in_range_event",
        longExample = {
                "players_in_range:",
                "  min_players: 1",
                "  max_players: 5",
                "  mode: in_range_player",
                "  range: 16"
        }
)
public class PlayersInRangeCondition extends QBaseCondition {

    private final QuestsXL plugin = QuestsXL.get();

    @QParamDoc(name = "event", description = "The ID of the event.")
    private String eventId;

    @QParamDoc(name = "min_players", description = "The minimum amount of players required.", def = "0", required = true)
    private int minPlayers;

    @QParamDoc(name = "max_players", description = "The maximum amount of players required.", def = "0", required = true)
    private int maxPlayers;

    @QParamDoc(name = "mode", description = "The mode to check for. Can be `in_range_even`, `in_range_player` or `participating`", def = "`in_range_event`")
    private Mode mode;

    @QParamDoc(name = "range", description = "The range to check for players when mode `in_range_player` is used.", def = "32")
    private int range;

    @Override
    public boolean checkInternal(Quester quester) {
        QEvent event = eventId == null ? null : plugin.getEventManager().getByID(eventId);
        if (mode == Mode.PARTICIPATING || mode == Mode.IN_RANGE_EVENT) {
            QEvent contextualEvent = event != null ? event : (quester instanceof QEvent e ? e : null);
            return checkInRange(contextualEvent, quester);
        }
        if (mode == Mode.IN_RANGE_PLAYER && quester instanceof QPlayer player) {
            int playerCount = player.getPlayer().getLocation().getNearbyPlayers(range).size();
            publishVariables(Map.of("players_in_range", new QVariable(playerCount)));
            if (playerCount >= minPlayers && playerCount <= maxPlayers) {
                return success(quester);
            }
        }
        return fail(quester);
    }

    private boolean checkInRange(QEvent e, Quester quester) {
        if (e == null) return fail(quester);
        int playerCount;
        if (mode == Mode.IN_RANGE_EVENT) {
            playerCount = e.getPlayersInRange().size();
        } else if (mode == Mode.PARTICIPATING) {
            playerCount = e.getParticipants().size();
        } else return fail(quester);
        publishVariables(Map.of("players_in_range", new QVariable(playerCount)));
        if (playerCount >= minPlayers && playerCount <= maxPlayers) {
            return success(quester);
        }
        return fail(quester);
    }

    @Override
    public void load(QConfig cfg) {
        super.load(cfg);
        if (cfg.contains("event")) {
            eventId = cfg.getString("event");
        }
        minPlayers = cfg.getInt("min_players", 0);
        maxPlayers = cfg.getInt("max_players", 0);
        mode = Mode.valueOf(cfg.getString("mode", "in_range_event").toUpperCase());
        range = cfg.getInt("range", 32);
    }
}
