package de.erethon.questsxl.scoreboard;

import de.erethon.aergia.player.EPlayer;
import de.erethon.aergia.scoreboard.ScoreboardComponent;
import de.erethon.aergia.scoreboard.ScoreboardLines;
import de.erethon.aergia.util.DynamicComponent;
import de.erethon.questsxl.QuestsXL;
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
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * @author Fyreum
 */
public class QuestScoreboardLines implements ScoreboardLines {

    final QuestsXL plugin = QuestsXL.get();

    // Cache for max line length per player
    private final Map<UUID, CachedScoreboardData> playerCache = new HashMap<>();

    @NotNull
    @Override
    public List<ScoreboardComponent> getLines(@NotNull EPlayer ePlayer) {
        QPlayer player = plugin.getDatabaseManager().getCurrentPlayerByUUID(ePlayer.getUniqueId());
        if (player == null || !player.isDataLoaded()) {
            // Character selection/creation and asynchronous QXL restoration are
            // normal states. Returning no lines keeps Aergia from treating the
            // absent character-scoped model as a scoreboard error.
            playerCache.remove(ePlayer.getUniqueId());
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
            playerCache.remove(ePlayer.getUniqueId());
            return List.of();
        }

        int maxLineLength = getCachedMaxLineLength(player, ePlayer, trackedQuest);

        List<ScoreboardComponent> lines = new ArrayList<>();

        if (player.getContentGuideText() != null) {
            lines.add(ScoreboardComponent.of(new DynamicComponent() { // Is there a better way to do this?
                @Override
                public @NotNull Component get(EPlayer ePlayer) {
                    Component translatedContentGuide = GlobalTranslator.render(player.getContentGuideText(), ePlayer.getPlayer().locale());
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
            Component translatedEventName = GlobalTranslator.render(displayName, ePlayer.getPlayer().locale());
            translatedEventName = SidebarFont.heading(translatedEventName, TextColor.color(0xF2A05D));
            Component header = SidebarFont.symbol(SidebarFont.Symbol.EVENT, SidebarFont.available(ePlayer.getPlayer()))
                    .append(Component.space()).append(translatedEventName);

            lines.add(ScoreboardComponent.of((p) -> header));

            List<Component> objectiveComponents = getEventObjectiveDisplayComponents(player, player.getTrackedEvent(), maxLineLength);
            for (Component component : objectiveComponents) {
                lines.add(ScoreboardComponent.of((p) -> component));
            }
            lines.add(ScoreboardComponent.of(p -> SidebarFont.separator(SidebarFont.available(p.getPlayer())), true));
        }

        if (trackedQuest != null) {
            QTranslatable translatable = trackedQuest.getQuest().displayName();
            Component displayName = translatable != null ? translatable.get() : Component.text(trackedQuest.getQuest().id());
            Component translatedQuestName = GlobalTranslator.render(displayName, ePlayer.getPlayer().locale());
            translatedQuestName = SidebarFont.heading(translatedQuestName, TextColor.color(0x7FD99A));
            Component header = SidebarFont.symbol(SidebarFont.Symbol.QUEST, SidebarFont.available(ePlayer.getPlayer()))
                    .append(Component.space()).append(translatedQuestName);

            lines.add(ScoreboardComponent.of((p) -> header));

            List<Component> objectiveComponents = getObjectiveDisplayComponents(player, trackedQuest, maxLineLength);
            for (Component component : objectiveComponents) {
                lines.add(ScoreboardComponent.of((p) -> component));
            }
        }

        return lines;
    }

    /**
     * Gets the cached max line length or calculates it if the state has changed.
     */
    private int getCachedMaxLineLength(QPlayer player, EPlayer ePlayer, ActiveQuest trackedQuest) {
        UUID playerId = ePlayer.getUniqueId();
        ScoreboardStateKey currentState = new ScoreboardStateKey(player, trackedQuest);

        CachedScoreboardData cached = playerCache.get(playerId);

        if (cached != null && cached.stateKey.equals(currentState)) {
            return cached.maxLineLength;
        }

        int maxLineLength = calculateMaxLineLength(player, ePlayer, trackedQuest);

        // Update cache
        playerCache.put(playerId, new CachedScoreboardData(currentState, maxLineLength));

        return maxLineLength;
    }

    /**
     * Calculates the maximum line length among all scoreboard entries to determine
     * the optimal progress bar width.
     */
    private int calculateMaxLineLength(QPlayer player, EPlayer ePlayer, ActiveQuest trackedQuest) {
        int maxLength = 0;

        // Check content guide text
        if (player.getContentGuideText() != null) {
            Component translatedContentGuide = GlobalTranslator.render(player.getContentGuideText(), ePlayer.getPlayer().locale());
            Component fullLine = SidebarFont.symbol(SidebarFont.Symbol.GUIDE, SidebarFont.available(ePlayer.getPlayer()))
                    .append(Component.space()).append(translatedContentGuide);
            int length = PlainTextComponentSerializer.plainText().serialize(fullLine).length();
            maxLength = Math.max(maxLength, length);
        }

        // Check event name and objectives
        if (player.getTrackedEvent() != null) {
            QTranslatable translatable = player.getTrackedEvent().displayName();
            Component displayName = translatable != null ? translatable.get() : Component.text(player.getTrackedEvent().id());
            Component translatedEventName = GlobalTranslator.render(displayName, ePlayer.getPlayer().locale());
            Component header = SidebarFont.symbol(SidebarFont.Symbol.EVENT, SidebarFont.available(ePlayer.getPlayer()))
                    .append(Component.space()).append(translatedEventName);
            int length = PlainTextComponentSerializer.plainText().serialize(header).length();
            maxLength = Math.max(maxLength, length);

            // Check event objectives
            int eventObjLength = calculateObjectivesMaxLength(player, player.getTrackedEvent().getCurrentObjectives(), ePlayer);
            maxLength = Math.max(maxLength, eventObjLength);
        }

        // Check quest name and objectives
        if (trackedQuest != null) {
            QTranslatable translatable = trackedQuest.getQuest().displayName();
            Component displayName = translatable != null ? translatable.get() : Component.text(trackedQuest.getQuest().id());
            Component translatedQuestName = GlobalTranslator.render(displayName, ePlayer.getPlayer().locale());
            Component header = SidebarFont.symbol(SidebarFont.Symbol.QUEST, SidebarFont.available(ePlayer.getPlayer()))
                    .append(Component.space()).append(translatedQuestName);
            int length = PlainTextComponentSerializer.plainText().serialize(header).length();
            maxLength = Math.max(maxLength, length);

            // Check quest objectives
            List<ActiveObjective> questObjectives = new ArrayList<>();
            for (ActiveObjective objective : player.getCurrentObjectives()) {
                if (objective.getCompletable() == trackedQuest.getQuest()) {
                    questObjectives.add(objective);
                }
            }
            int questObjLength = calculateObjectivesMaxLength(player, questObjectives, ePlayer);
            maxLength = Math.max(maxLength, questObjLength);
        }

        // Ensure a minimum length for the progress bar
        return Math.max(maxLength, 20);
    }

    /**
     * Calculates the maximum length among objective text entries.
     */
    private int calculateObjectivesMaxLength(QPlayer player, Iterable<ActiveObjective> objectives, EPlayer ePlayer) {
        int maxLength = 0;

        for (ActiveObjective activeObjective : objectives) {
            if (activeObjective.getObjective().isPersistent() || activeObjective.getObjective().isHidden()) {
                continue;
            }
            if (!conditionsMet(player, activeObjective)) {
                continue;
            }

            var displayText = activeObjective.getObjective().getDisplayText(player.getPlayer());
            Component translatedComponent = GlobalTranslator.render(displayText.get(), player.getPlayer().locale());
            String translatedText = PlainTextComponentSerializer.plainText().serialize(translatedComponent);
            String fullText;
            if (activeObjective.isCompleted()) {
                fullText = "✔ " + translatedText;
            } else {
                String progressText = "";
                if (activeObjective.getProgressGoal() > 1) {
                    progressText = " (" + activeObjective.getProgress() + "/" + activeObjective.getProgressGoal() + ")";
                }
                fullText = translatedText + progressText;
            }
            maxLength = Math.max(maxLength, fullText.length());
        }

        return maxLength;
    }

    /**
     * Gets the objective display text for a quest. Returns either the manually set text
     * or generates translated text from all active objectives.
     */
    private List<Component> getObjectiveDisplayComponents(QPlayer player, ActiveQuest activeQuest, int maxLineLength) {
        if (activeQuest.getObjectiveDisplayText() != null) {
            QTranslatable translatable = QTranslatable.fromString(activeQuest.getObjectiveDisplayText());
            Component translated = GlobalTranslator.render(translatable.get(), player.getPlayer().locale());
            String translatedText = PlainTextComponentSerializer.plainText().serialize(translated);
            return List.of(Component.text(translatedText, TextColor.color(0xD8E0DA)));
        }

        List<ActiveObjective> questObjectives = new ArrayList<>();
        for (ActiveObjective objective : player.getCurrentObjectives()) {
            if (objective.getCompletable() == activeQuest.getQuest()) {
                questObjectives.add(objective);
            }
        }
        return generateObjectiveDisplayComponents(player, questObjectives, true, maxLineLength);
    }

    private List<Component> getEventObjectiveDisplayComponents(QPlayer player, QEvent event, int maxLineLength) {
        if (event.getObjectiveDisplayText() != null) {
            QTranslatable translatable = QTranslatable.fromString(event.getObjectiveDisplayText());
            Component translated = GlobalTranslator.render(translatable.get(), player.getPlayer().locale());
            String translatedText = PlainTextComponentSerializer.plainText().serialize(translated);
            return List.of(Component.text(translatedText, TextColor.color(0xD8E0DA)));
        }
        return generateObjectiveDisplayComponents(player, event.getCurrentObjectives(), false, maxLineLength);
    }

    private boolean conditionsMet(QPlayer player, ActiveObjective activeObjective) {
        for (QCondition condition : activeObjective.getObjective().getConditions()) {
            try {
                if (!condition.checkWithoutActions(player)) return false;
            } catch (Exception ignored) {}
        }
        return true;
    }

    private List<Component> generateObjectiveDisplayComponents(QPlayer player, Iterable<ActiveObjective> objectives, boolean isQuest, int maxLineLength) {
        List<Component> objectiveComponents = new ArrayList<>();
        int textLimit = Math.min(35, maxLineLength);

        for (ActiveObjective activeObjective : objectives) {
            if (activeObjective.getObjective().isPersistent() || activeObjective.getObjective().isHidden()) {
                continue;
            }
            if (!conditionsMet(player, activeObjective)) {
                continue;
            }

            var displayText = activeObjective.getObjective().getDisplayText(player.getPlayer());
            Component translatedComponent = GlobalTranslator.render(displayText.get(), player.getPlayer().locale());
            String translatedText = PlainTextComponentSerializer.plainText().serialize(translatedComponent);

            if (activeObjective.isCompleted()) {
                String truncated = truncateSmartly(translatedText, textLimit);
                objectiveComponents.add(SidebarFont.symbol(SidebarFont.Symbol.DONE,
                                SidebarFont.available(player.getPlayer()))
                        .append(Component.space())
                        .append(Component.text(truncated.trim(), TextColor.color(0xABBAB0))));
                continue;
            }

            String progressText = "";
            if (activeObjective.getProgressGoal() > 1) {
                progressText = " (" + activeObjective.getProgress() + "/" + activeObjective.getProgressGoal() + ")";
            }

            translatedText = truncateSmartlyWithProgress(translatedText, progressText, textLimit);
            objectiveComponents.add(Component.space()
                    .append(SidebarFont.symbol(SidebarFont.Symbol.BULLET, SidebarFont.available(player.getPlayer())))
                    .append(Component.space())
                    .append(Component.text(translatedText.trim(), TextColor.color(0xDEE6E0))));

            if (activeObjective.getProgressGoal() > 1) {
                Component progressBar = Component.text("   ")
                        .append(SidebarFont.progress(isQuest, activeObjective.getProgress(),
                                activeObjective.getObjective().getProgressGoal(), SidebarFont.available(player.getPlayer())));
                objectiveComponents.add(progressBar);
            }
        }

        return objectiveComponents;
    }

    /**
     * Smartly truncates text to fit within the scoreboard line limit while preserving progress information.
     * Progress information (X/Y) will always be shown, even if the line becomes longer than maxLength.
     */
    private String truncateSmartlyWithProgress(String text, String progressText, int maxLength) {
        String fullText = text + progressText;
        if (fullText.length() <= maxLength) {
            return fullText;
        }

        if (!progressText.isEmpty()) {
            int availableLength = maxLength - progressText.length() - 3; //  3 chars for "..."

            if (availableLength < 10) {
                String truncated = text.length() > 10 ? text.substring(0, 7) + "..." : text;
                return truncated + progressText;
            }

            String truncated = text.substring(0, availableLength);

            int lastSpace = truncated.lastIndexOf(' ');
            if (lastSpace > availableLength * 0.6) {
                truncated = truncated.substring(0, lastSpace);
            }

            return truncated + "..." + progressText;
        }
        return truncateSmartly(fullText, maxLength);
    }

    /**
     * Smartly truncates text to fit within the scoreboard line limit.
     * Tries to break at word boundaries and adds ellipsis when needed.
     */
    private String truncateSmartly(String text, int maxLength) {
        if (text.length() <= maxLength) {
            return text;
        }

        String truncated = text.substring(0, maxLength - 3); // 3 chars for "..."

        int lastSpace = truncated.lastIndexOf(' ');
        if (lastSpace > maxLength * 0.6) {
            truncated = truncated.substring(0, lastSpace);
        }

        return truncated + "...";
    }

    @Override
    public int getPriority() {
        return Integer.MAX_VALUE;
    }

    /**
     * Cache key to track the state of a player's scoreboard to detect changes.
     */
    private static class ScoreboardStateKey {
        private final String contentGuideText;
        private final String trackedQuestId;
        private final String trackedEventId;
        private final List<ObjectiveState> objectives;

        ScoreboardStateKey(QPlayer player, ActiveQuest trackedQuest) {
            this.contentGuideText = player.getContentGuideText() != null ?
                PlainTextComponentSerializer.plainText().serialize(player.getContentGuideText()) : null;
            this.trackedQuestId = trackedQuest != null ? trackedQuest.getQuest().id() : null;
            this.trackedEventId = player.getTrackedEvent() != null ? player.getTrackedEvent().id() : null;

            this.objectives = new ArrayList<>();

            // Collect quest objectives
            if (trackedQuest != null) {
                for (ActiveObjective obj : player.getCurrentObjectives()) {
                    if (obj.getCompletable() == trackedQuest.getQuest() &&
                        !obj.getObjective().isPersistent() && !obj.getObjective().isHidden()) {
                        objectives.add(new ObjectiveState(obj));
                    }
                }
            }

            // Collect event objectives
            if (player.getTrackedEvent() != null) {
                for (ActiveObjective obj : player.getTrackedEvent().getCurrentObjectives()) {
                    if (!obj.getObjective().isPersistent() && !obj.getObjective().isHidden()) {
                        objectives.add(new ObjectiveState(obj));
                    }
                }
            }
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            ScoreboardStateKey that = (ScoreboardStateKey) o;
            return Objects.equals(contentGuideText, that.contentGuideText) &&
                   Objects.equals(trackedQuestId, that.trackedQuestId) &&
                   Objects.equals(trackedEventId, that.trackedEventId) &&
                   Objects.equals(objectives, that.objectives);
        }

        @Override
        public int hashCode() {
            return Objects.hash(contentGuideText, trackedQuestId, trackedEventId, objectives);
        }
    }

    /**
     * Represents the state of an objective for cache comparison.
     */
    private static class ObjectiveState {
        private final String objectiveId;
        private final int progress;
        private final int goal;
        private final boolean completed;

        ObjectiveState(ActiveObjective objective) {
            this.objectiveId = objective.getObjective().id();
            this.progress = objective.getProgress();
            this.goal = objective.getProgressGoal();
            this.completed = objective.isCompleted();
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            ObjectiveState that = (ObjectiveState) o;
            return progress == that.progress &&
                   goal == that.goal &&
                   completed == that.completed &&
                   Objects.equals(objectiveId, that.objectiveId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(objectiveId, progress, goal, completed);
        }
    }

    /**
     * Cached scoreboard data for a player.
     */
    private static class CachedScoreboardData {
        private final ScoreboardStateKey stateKey;
        private final int maxLineLength;

        CachedScoreboardData(ScoreboardStateKey stateKey, int maxLineLength) {
            this.stateKey = stateKey;
            this.maxLineLength = maxLineLength;
        }
    }
}
