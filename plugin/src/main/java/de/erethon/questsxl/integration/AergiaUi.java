package de.erethon.questsxl.integration;

import de.erethon.aergia.Aergia;
import de.erethon.aergia.player.EPlayer;
import de.erethon.questsxl.player.PlayerUi;
import de.erethon.questsxl.scoreboard.QuestScoreboardLines;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Reduces what Aergia shows to the current quest in the tutorial, and hides its line at the top in cutscenes. */
final class AergiaUi implements Runnable {

    static final int UPDATE_TICKS = 5;

    private final Aergia aergia;
    private final QuestScoreboardLines quests;
    /** Dungeons use the same focus, so it is only taken back from players who got it here. Aergia keeps it when they log out. */
    private final Set<UUID> focused = new HashSet<>();

    AergiaUi(Aergia aergia, QuestScoreboardLines quests) {
        this.aergia = aergia;
        this.quests = quests;
    }

    @Override
    public void run() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            EPlayer entry = aergia.getEPlayerCache().getByUniqueIdIfCached(player.getUniqueId());
            if (entry == null) continue;
            boolean newcomer = PlayerUi.isNewcomer(player);
            boolean cutscene = PlayerUi.isInCutscene(player);
            if (entry.getUIUpdater() != null) entry.getUIUpdater().getBossBar().setHidden(newcomer || cutscene);
            if (newcomer) {
                // Setting it would bring back the sidebar during a cutscene
                if (!cutscene && focused.add(player.getUniqueId())) aergia.getEScoreboard().setFocus(entry, quests::getTutorialLines);
            } else if (focused.remove(player.getUniqueId())) {
                aergia.getEScoreboard().setFocus(entry, null);
            }
        }
    }
}
