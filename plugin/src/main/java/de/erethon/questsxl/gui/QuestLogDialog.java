package de.erethon.questsxl.gui;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.component.objective.ActiveObjective;
import de.erethon.questsxl.component.objective.QObjective;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.quest.ActiveQuest;
import de.erethon.rhea.RheaPrompt;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The player's active quests. Pointing at one shows its objectives, clicking tracks it.
 */
public final class QuestLogDialog {

    private static final int OBJECTIVES_SHOWN = 4;
    private static final TextColor TRACKED = NamedTextColor.GOLD;
    private static final TextColor DIM = NamedTextColor.GRAY;
    private static final TextColor DONE = TextColor.color(0x9CC48A);

    private QuestLogDialog() {
    }

    public static void open(QPlayer qPlayer) {
        Player player = qPlayer.getPlayer();
        if (player == null || qPlayer.isClosed()) return;
        if (QuestsXL.get().getPeriodicQuestManager() != null) {
            QuestsXL.get().getPeriodicQuestManager().syncActiveQuests(qPlayer);
        }
        List<ActiveQuest> quests = new ArrayList<>(qPlayer.getActiveQuests().keySet());
        quests.sort(Comparator.<ActiveQuest, Boolean>comparing(quest -> quest != qPlayer.getTrackedQuest())
                .thenComparing(quest -> quest.getQuest().displayName() != null
                        ? quest.getQuest().displayName().getAsString() : quest.getQuest().id()));
        List<RheaPrompt.Choice> choices = new ArrayList<>();
        for (ActiveQuest quest : quests) {
            boolean tracked = quest == qPlayer.getTrackedQuest();
            Component name = ChronicleDialog.printable(ChronicleDialog.localize(player, ChronicleDialog.questName(quest.getQuest())));
            choices.add(new RheaPrompt.Choice(tracked ? name.color(TRACKED) : name, tooltip(qPlayer, quest, tracked), clicked -> {
                // The quest may have ended while the page was open
                if (qPlayer.getActiveQuests().containsKey(quest)) {
                    qPlayer.setTrackedQuest(tracked ? null : quest.getQuest(), 99);
                }
                open(qPlayer);
            }, false));
        }
        ChronicleDialog.show(player, Component.translatable("qxl.gui.quest.title"),
                List.of(quests.isEmpty() ? Component.translatable("qxl.gui.quest.empty")
                        : Component.translatable("qxl.gui.quest.nav.count", Component.text(quests.size()))),
                choices, clicked -> open(qPlayer));
    }

    private static Component tooltip(QPlayer qPlayer, ActiveQuest quest, boolean tracked) {
        Player player = qPlayer.getPlayer();
        List<Component> lines = new ArrayList<>();
        String description = quest.getCurrentStage() == null ? null : quest.getCurrentStage().getDescription();
        if (description != null && !description.isBlank()) {
            lines.add(Component.text(description, DIM));
        }
        int shown = 0;
        for (ActiveObjective active : qPlayer.getCurrentObjectives()) {
            QObjective<?> objective = active.getObjective();
            if (active.getCompletable() != quest.getQuest() || objective.isHidden() || objective.isPersistent()) continue;
            if (shown++ == OBJECTIVES_SHOWN) {
                lines.add(Component.translatable("qxl.gui.quest.objective.more", DIM));
                break;
            }
            boolean done = active.isCompleted();
            Component line = Component.text(done ? "✔ " : "• ", done ? DONE : NamedTextColor.WHITE)
                    .append(objective.getDisplayText(player).get());
            if (objective.getProgressGoal() > 1) {
                line = line.append(Component.text(" (" + active.getProgress() + "/" + objective.getProgressGoal() + ")", DIM));
            }
            lines.add(line);
        }
        lines.add(Component.translatable(tracked ? "qxl.gui.quest.click.untrack" : "qxl.gui.quest.click.track", TRACKED));
        return Component.join(JoinConfiguration.newlines(), lines.stream().map(line -> ChronicleDialog.localize(player, line)).toList());
    }
}
