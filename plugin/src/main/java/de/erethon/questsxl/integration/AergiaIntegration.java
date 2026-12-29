package de.erethon.questsxl.integration;

import de.erethon.aergia.Aergia;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.scoreboard.QuestScoreboardLines;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/**
 * Isolates the optional Aergia API from QuestsXL's core startup class.
 *
 * <p>This class is only loaded after Bukkit reports Aergia as enabled. Keeping
 * Aergia types out of {@code QuestsXL} lets the rest of the plugin initialize
 * when Aergia is absent, disabled, or has a broken runtime classpath.</p>
 */
public final class AergiaIntegration {

    private AergiaIntegration() {
    }

    public static Object replaceScoreboard(Plugin plugin, Object previousHandle) {
        Aergia aergia = (Aergia) plugin;
        if (previousHandle instanceof QuestScoreboardLines previousLines) {
            aergia.getEScoreboard().removeScores(previousLines);
        }
        QuestScoreboardLines lines = new QuestScoreboardLines();
        aergia.getEScoreboard().addScores(lines);
        Bukkit.getScheduler().runTaskTimer(QuestsXL.get(), new AergiaUi(aergia, lines), AergiaUi.UPDATE_TICKS, AergiaUi.UPDATE_TICKS);
        return lines;
    }
}
