package de.erethon.questsxl.scoreboard;

import de.erethon.aergia.player.EPlayer;
import de.erethon.aergia.scoreboard.ScoreboardComponent;
import de.erethon.aergia.scoreboard.ScoreboardLines;
import de.erethon.aergia.util.DynamicComponent;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.listener.TutorialListener;
import de.erethon.questsxl.quest.QQuest;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.livingworld.EventState;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.component.condition.QCondition;
import de.erethon.questsxl.component.objective.ActiveObjective;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.quest.ActiveQuest;
import de.erethon.questsxl.quest.PeriodicQuestManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.translation.GlobalTranslator;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * @author Fyreum
 */
public class QuestScoreboardLines implements ScoreboardLines {

    /** Translations can be published at any time, so a text is translated again after a second. */
    private static final int TRANSLATION_TICKS = 20;

    final QuestsXL plugin = QuestsXL.get();

    // The sidebar is built on every update, up to once per tick, and mostly shows the same. Main thread only.
    private final Map<Source, Component> translations = new HashMap<>();
    private final Map<Source, String> plainTexts = new HashMap<>();
    private int translatedAt;

    private record Source(Component text, Locale locale) { }

    private Component translate(Component text, Player player) {
        forgetOldTranslations();
        return translations.computeIfAbsent(new Source(text, player.locale()),
                source -> GlobalTranslator.render(source.text(), source.locale()));
    }

    private String plainText(Component text, Player player) {
        forgetOldTranslations();
        return plainTexts.computeIfAbsent(new Source(text, player.locale()), source -> PlainTextComponentSerializer.plainText()
                .serialize(GlobalTranslator.render(source.text(), source.locale())));
    }

    private void forgetOldTranslations() {
        int tick = Bukkit.getCurrentTick();
        if (tick - translatedAt < TRANSLATION_TICKS) return;
        translatedAt = tick;
        translations.clear();
        plainTexts.clear();
    }

    @NotNull
    @Override
    public List<ScoreboardComponent> getLines(@NotNull EPlayer ePlayer) {
        QPlayer player = plugin.getDatabaseManager().getCurrentPlayerByUUID(ePlayer.getUniqueId());
        if (player == null || !player.isDataLoaded()) {
            // Character selection/creation and asynchronous QXL restoration are
            // normal states. Returning no lines keeps Aergia from treating the
            // absent character-scoped model as a scoreboard error.
            return List.of();
        }
        // Check if tracked event is still active, untrack if not
        if (player.getTrackedEvent() != null && player.getTrackedEvent().getState() != EventState.ACTIVE) {
            player.setTrackedEvent(null, 0);
        }

        ActiveQuest trackedQuest = player.getTrackedQuest();
        if (trackedQuest == null) {
            PeriodicQuestManager periodicQuestManager = plugin.getPeriodicQuestManager();
            if (periodicQuestManager != null) {
                trackedQuest = periodicQuestManager.getFallbackTrackedQuest(player);
                if (trackedQuest != null) {
                    player.setTrackedQuest(trackedQuest.getQuest(), 0);
                }
            }
        }

        // Check conditions after potentially untracking the event
        if (trackedQuest == null && player.getTrackedEvent() == null && player.getContentGuideText() == null) {
            return List.of();
        }


        List<ScoreboardComponent> lines = new ArrayList<>();

        if (player.getContentGuideText() != null) {
            lines.add(ScoreboardComponent.of(new DynamicComponent() { // Is there a better way to do this?
                @Override
                public @NotNull Component get(EPlayer ePlayer) {
                    Component translatedContentGuide = translate(player.getContentGuideText(), ePlayer.getPlayer());
                    translatedContentGuide = translatedContentGuide.colorIfAbsent(TextColor.fromCSSHexString("#edcc4b"));
                    return SidebarFont.symbol(SidebarFont.Symbol.GUIDE, SidebarFont.available(ePlayer.getPlayer()))
                            .append(Component.space()).append(translatedContentGuide);
                }
            }));
            lines.add(ScoreboardComponent.of(p -> SidebarFont.separator(SidebarFont.available(p.getPlayer())), true));
        }

        if (player.getTrackedEvent() != null) {
            QTranslatable translatable = player.getTrackedEvent().displayName();
            Component displayName = translatable != null ? translatable.get() : Component.text(player.getTrackedEvent().id());
            Component eventName = translate(displayName, ePlayer.getPlayer());
            var translatedEventName = SidebarFont.heading(eventName, TextColor.color(0xF2A05D));
            Component prefix = SidebarFont.symbol(SidebarFont.Symbol.EVENT, SidebarFont.available(ePlayer.getPlayer()))
                    .append(Component.space());
            for (Component row : SidebarText.heading(prefix, translatedEventName)) {
                lines.add(ScoreboardComponent.of(p -> row));
            }
            List<Component> objectiveComponents = getEventObjectiveDisplayComponents(player, player.getTrackedEvent());
            for (Component component : objectiveComponents) {
                lines.add(ScoreboardComponent.of((p) -> component));
            }
            long left = plugin.getEventManager().getIncidentManager().timeLeft(player.getTrackedEvent());
            if (left >= 0) {
                Component time = GlobalTranslator.render(Component.translatable("qxl.incident.left", Component.text(clock(left))), ePlayer.getPlayer().locale());
                lines.add(ScoreboardComponent.of(p -> Component.text(" ").append(time.colorIfAbsent(TextColor.color(0xA8ADA9)))));
            }
            lines.add(ScoreboardComponent.of(p -> SidebarFont.separator(SidebarFont.available(p.getPlayer())), true));
        }

        if (trackedQuest != null) {
            lines.addAll(questLines(player, trackedQuest));
        }

        return lines;
    }

    /** Only the tutorial and what to do in it, whatever else there is to track. */
    public @NotNull List<ScoreboardComponent> getTutorialLines(@NotNull EPlayer ePlayer) {
        QPlayer player = plugin.getDatabaseManager().getCurrentPlayerByUUID(ePlayer.getUniqueId());
        QQuest quest = plugin.getQuestManager().getByName(TutorialListener.QUEST);
        if (player == null || !player.isDataLoaded() || quest == null) return List.of();
        ActiveQuest tutorial = player.getActiveQuest(quest);
        return tutorial == null ? List.of() : questLines(player, tutorial);
    }

    private List<ScoreboardComponent> questLines(QPlayer player, ActiveQuest quest) {
        List<ScoreboardComponent> lines = new ArrayList<>();
        QTranslatable translatable = quest.getQuest().displayName();
        Component displayName = translatable != null ? translatable.get() : Component.text(quest.getQuest().id());
        Component questName = translate(displayName, player.getPlayer());
        var translatedQuestName = SidebarFont.heading(questName, TextColor.color(0x7FD99A));
        Component prefix = SidebarFont.symbol(SidebarFont.Symbol.QUEST, SidebarFont.available(player.getPlayer()))
                .append(Component.space());
        for (Component row : SidebarText.heading(prefix, translatedQuestName)) {
            lines.add(ScoreboardComponent.of(p -> row));
        }
        for (Component component : getObjectiveDisplayComponents(player, quest)) {
            lines.add(ScoreboardComponent.of(p -> component));
        }
        return lines;
    }

    static String clock(long millis) {
        long seconds = (millis + 999) / 1000;
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    /**
     * Gets the objective display text for a quest. Returns either the manually set text
     * or generates translated text from all active objectives.
     */
    private List<Component> getObjectiveDisplayComponents(QPlayer player, ActiveQuest activeQuest) {
        if (activeQuest.getObjectiveDisplayText() != null) {
            QTranslatable translatable = QTranslatable.fromString(activeQuest.getObjectiveDisplayText());
            String translatedText = plainText(translatable.get(), player.getPlayer());
            return SidebarText.rows(Component.empty(), translatedText, TextColor.color(0xD8E0DA));
        }

        List<ActiveObjective> questObjectives = new ArrayList<>();
        for (ActiveObjective objective : player.getCurrentObjectives()) {
            if (objective.getCompletable() == activeQuest.getQuest()) {
                questObjectives.add(objective);
            }
        }
        return generateObjectiveDisplayComponents(player, questObjectives, true);
    }

    private List<Component> getEventObjectiveDisplayComponents(QPlayer player, QEvent event) {
        if (event.getObjectiveDisplayText() != null) {
            QTranslatable translatable = QTranslatable.fromString(event.getObjectiveDisplayText());
            String translatedText = plainText(translatable.get(), player.getPlayer());
            return SidebarText.rows(Component.empty(), translatedText, TextColor.color(0xD8E0DA));
        }
        return generateObjectiveDisplayComponents(player, event.getCurrentObjectives(), false);
    }

    private boolean conditionsMet(QPlayer player, ActiveObjective activeObjective) {
        for (QCondition condition : activeObjective.getObjective().getConditions()) {
            try {
                if (!condition.checkWithoutActions(player)) return false;
            } catch (Exception ignored) {}
        }
        return true;
    }

    private List<Component> generateObjectiveDisplayComponents(QPlayer player, Iterable<ActiveObjective> objectives, boolean isQuest) {
        List<Component> objectiveComponents = new ArrayList<>();

        for (ActiveObjective activeObjective : objectives) {
            if (activeObjective.getObjective().isPersistent() || activeObjective.getObjective().isHidden()) {
                continue;
            }
            if (!conditionsMet(player, activeObjective)) {
                continue;
            }

            var displayText = activeObjective.getObjective().getDisplayText(player.getPlayer());
            String translatedText = plainText(displayText.get(), player.getPlayer());

            if (activeObjective.isCompleted()) {
                objectiveComponents.addAll(SidebarText.rows(SidebarFont.symbol(SidebarFont.Symbol.DONE,
                        SidebarFont.available(player.getPlayer())).append(Component.space()),
                        translatedText, TextColor.color(0xABBAB0)));
                continue;
            }
            String counter = activeObjective.getProgressGoal() > 1
                    ? " (" + activeObjective.getProgress() + "/" + activeObjective.getProgressGoal() + ")" : "";
            Component bullet = Component.space()
                    .append(SidebarFont.symbol(SidebarFont.Symbol.BULLET, SidebarFont.available(player.getPlayer())))
                    .append(Component.space());
            objectiveComponents.addAll(SidebarText.rows(bullet, translatedText + counter, TextColor.color(0xDEE6E0)));
            if (activeObjective.getProgressGoal() > 1) {
                Component progressBar = Component.text("   ")
                        .append(SidebarFont.progress(isQuest, activeObjective.getProgress(),
                                activeObjective.getObjective().getProgressGoal(), SidebarFont.available(player.getPlayer())));
                objectiveComponents.add(progressBar);
            }
        }

        return objectiveComponents;
    }

    @Override
    public int getPriority() {
        return Integer.MAX_VALUE;
    }
}
