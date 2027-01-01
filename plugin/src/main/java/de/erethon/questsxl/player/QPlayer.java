package de.erethon.questsxl.player;

import de.erethon.hecate.hint.Hint;
import de.erethon.hecate.hint.Hints;
import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.Completable;
import de.erethon.questsxl.common.ObjectiveHolder;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.Scorable;
import de.erethon.questsxl.dialogue.ActiveDialogue;
import de.erethon.questsxl.global.GlobalObjectives;
import de.erethon.questsxl.livingworld.PlayerExplorer;
import de.erethon.questsxl.livingworld.respawn.WaypointDisplays;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.common.data.SavedPlayerData;
import de.erethon.questsxl.component.objective.ActiveObjective;
import de.erethon.questsxl.component.objective.QObjective;
import de.erethon.questsxl.event.QQuestProgressEvent;
import de.erethon.questsxl.quest.ActiveQuest;
import de.erethon.questsxl.quest.QQuest;
import de.erethon.questsxl.quest.QuestRestore;
import de.erethon.questsxl.livingworld.region.QRegion;
import io.papermc.paper.adventure.PaperAdventure;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.translation.GlobalTranslator;
import net.minecraft.server.level.ServerPlayer;
import org.bukkit.Location;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class QPlayer implements ObjectiveHolder, Scorable, Quester {

    private final QuestsXL plugin = QuestsXL.get();

    UUID uuid;
    private final UUID characterId;
    /** The character id as text. It is part of every comparison of objectives. */
    private final String uniqueId;
    Player player;
    ServerPlayer serverPlayer;

    private final ConcurrentHashMap<ActiveQuest, Long> activeQuests = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<QQuest, Long> completedQuests = new ConcurrentHashMap<>();
    private final Set<ActiveObjective> currentObjectives = new HashSet<>();
    private final ChatBacklog chatQueue = new ChatBacklog();
    private final List<String> dialogueRecollection = new ArrayList<>();
    private final Set<String> readDialogueLines = new HashSet<>();

    private final Set<QRegion> currentRegions = new HashSet<>();
    private final ConcurrentHashMap<String, Integer> scores = new ConcurrentHashMap<>();
    // Ids of what the character can do only once. Complete as soon as the data is loaded.
    private final Set<String> lootedChests = ConcurrentHashMap.newKeySet();
    private final Set<String> completedInteractions = ConcurrentHashMap.newKeySet();

    private final SavedPlayerData savedData = new SavedPlayerData();

    private ActiveDialogue activeDialogue = null;
    private ActiveQuest displayed = null;
    private Location compassTarget = null;
    private volatile boolean isInConversation = false;
    private boolean frozen = false;
    private volatile boolean dataLoaded = false;
    private final CompletableFuture<Void> dataReady;
    private volatile boolean closed = false;
    private volatile Optional<String> currentJobId = Optional.empty();

    Pattern pattern = Pattern.compile("\"color\"\\s*:\\s*\"([^\"]*)\"");
    MiniMessage miniMessage = MiniMessage.miniMessage();

    private ActiveQuest trackedQuest;
    private QEvent trackedEvent;
    private int currentTrackedQuestPriority = 0;
    private int currentTrackedEventPriority = 0;

    private PlayerExplorer explorer;
    private Component explorerContentGuide;

    public QPlayer(@NotNull Player player, @NotNull UUID characterId) {
        // Note: Do not, ever, send any messages here. This will cause a recursion loop on player join.
        this.uuid = player.getUniqueId();
        this.characterId = characterId;
        this.uniqueId = characterId.toString();
        this.player = player;
        CraftPlayer craftPlayer = (CraftPlayer) player;
        serverPlayer = craftPlayer.getHandle();
        explorer = new PlayerExplorer(this);
        dataReady = loadFromDatabase();
    }

    private void activateGlobalObjectives() {
        GlobalObjectives globalObjectives = plugin.getGlobalObjectives();
        if (globalObjectives != null) {
            for (QObjective objective : globalObjectives.getObjectives()) {
                ActiveObjective activeObjective = ActiveObjective.restoring(this, globalObjectives,
                        globalObjectives.getStages().getFirst(), objective);
                try {
                    currentObjectives.add(activeObjective);
                    activeObjective.start();
                    plugin.getObjectiveEventManager().register(activeObjective);
                } catch (RuntimeException error) {
                    currentObjectives.remove(activeObjective);
                    plugin.getObjectiveEventManager().unregister(activeObjective);
                    plugin.getLogger().log(java.util.logging.Level.WARNING,
                            "Could not start global objective " + objective.componentPath(), error);
                }
            }
        }
    }

    public void startQuest(@NotNull QQuest quest) {
        if (!dataLoaded || hasQuest(quest) || completedQuests.containsKey(quest)) {
            return;
        }
        addActive(quest);
        setTrackedQuest(quest, 99); // Default priority for newly started quests
        QuestsXL.debug(() -> "Active: " + activeQuests.keySet().size());
        saveToDatabase(); // Save to database when quest starts
        Hints.show(getPlayer(), Hint.QUEST);
    }

    public void progress(@Nullable Completable completable) {
        if (completable instanceof QQuest) {
            progressQuest((QQuest) completable);
        }
        if (completable instanceof QEvent) {
            progressEvent((QEvent) completable);
        }
    }

    @Override
    public Location getLocation() {
        return player.getLocation();
    }

    @Override
    public String getName() {
        return player.getName();
    }

    @Override
    public String getUniqueId() {
        return uniqueId;
    }

    public void progressQuest(@NotNull QQuest quest) {
        ActiveQuest active = getActiveQuest(quest);
        if (active != null) active.progress(this);
    }

    public void progressEvent(@NotNull QEvent event) {
        //
    }

    private CompletableFuture<Void> loadFromDatabase() {
        var databaseManager = plugin.getDatabaseManager();
        if (databaseManager == null) {
            dataLoaded = true;
            return CompletableFuture.completedFuture(null);
        }

        return databaseManager.loadPlayerData(this).thenCompose(ignored -> loadCurrentJob())
                .thenAcceptAsync(ignored -> {
                    if (isClosed()) return;
                    dataLoaded = true;
                    explorer.start();
                    activateGlobalObjectives();
                    if (plugin.getPeriodicQuestManager() != null) {
                        plugin.getPeriodicQuestManager().syncActiveQuests(this);
                    }
                    for (ActiveQuest quest : List.copyOf(activeQuests.keySet())) quest.resume();
                    if (trackedQuest == null && activeQuests.size() == 1) {
                        setTrackedQuest(activeQuests.keySet().iterator().next().getQuest(), 0);
                    }
                    plugin.getPendingRewards().settle(this);
                }, task -> Bukkit.getScheduler().runTask(plugin, task))
                .whenComplete((ignored, error) -> {
                    if (error == null || isClosed()) return;
                    plugin.getLogger().log(java.util.logging.Level.WARNING,
                            "Failed to load quest data for " + characterId, error);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!isClosed() && player.isOnline()
                                && databaseManager.getCachedCurrentPlayer(player) == this) {
                            player.kick(Component.text("Quest data could not be loaded. Please reconnect."));
                        }
                    });
                });
    }

    public void runWhenReady(Runnable action) {
        dataReady.thenRun(() -> {
            if (!isClosed() && player.isOnline()
                    && plugin.getDatabaseManager().getCachedCurrentPlayer(player) == this) {
                action.run();
            }
        });
    }

    private CompletableFuture<Void> loadCurrentJob() {
        var jobDatabaseManager = plugin.getJobDatabaseManager();
        if (jobDatabaseManager == null) {
            currentJobId = Optional.empty();
            return CompletableFuture.completedFuture(null);
        }
        return jobDatabaseManager.getCharacterJobId(characterId)
                .thenAccept(jobId -> currentJobId = jobId)
                .exceptionally(ex -> {
                    currentJobId = Optional.empty();
                    QuestsXL.log("Failed to load current job for " + player.getName() + ": " + ex.getMessage());
                    return null;
                });
    }

    public void saveToDatabase() {
        var databaseManager = QuestsXL.get().getDatabaseManager();
        if (databaseManager != null) {
            databaseManager.savePlayerData(this);
        }
    }

    public @NotNull Map<String, Integer> getScores() {
        return scores;
    }

    /** Only for {@link de.erethon.questsxl.common.data.QDatabaseManager}. */
    public SavedPlayerData getSavedData() {
        return savedData;
    }

    /** To add one, see {@link de.erethon.questsxl.livingworld.LootChestManager#openLootChest}. */
    public Set<String> getLootedChests() {
        return lootedChests;
    }

    /** World interactions that can not be repeated. */
    public Set<String> getCompletedInteractions() {
        return completedInteractions;
    }

    public void setExplorer(PlayerExplorer explorer) {
        if (this.explorer != null) {
            this.explorer.stop();
        }
        this.explorer = explorer;
        if (explorer != null && dataLoaded && !closed) {
            explorer.start();
        }
    }

    public void close() {
        if (closed) return;
        closed = true;
        if (explorer != null) {
            explorer.stop();
        }
        for (ActiveObjective objective : new HashSet<>(currentObjectives)) {
            plugin.getObjectiveEventManager().unregister(objective);
        }
    }

    public boolean isClosed() {
        return closed;
    }

    /* getter and setter */

    @Override
    public void addScore(@NotNull String score, int amount) {
        setScore(score, scores.getOrDefault(score, 0) + amount);
    }

    @Override
    public void removeScore(@NotNull String score, int amount) {
        setScore(score, scores.getOrDefault(score, 0) - amount);
    }

    @Override
    public void setScore(@NotNull String score, int amount) {
        scores.put(score, amount);
        saveToDatabase(); // Save to database when score changes
    }

    @Override
    public int getScore(@NotNull String id) {
        return scores.getOrDefault(id, 0);
    }

    @Override
    public void addObjective(@NotNull ActiveObjective objective) {
        currentObjectives.add(objective);
        QuestsXL.debug(() -> player.getName() + " now has " + currentObjectives.size() + " objectives.");
    }

    public void send(@NotNull String msg) {
        MessageUtil.sendMessage(getPlayer(), msg);
    }

    public void addActive(@NotNull QQuest quest) {
        if (closed || hasQuest(quest) || !quest.getStages().getFirst().canStart(this)) return;
        ActiveQuest active = new ActiveQuest(this, quest);
        activeQuests.put(active, System.currentTimeMillis());
        refreshQuestWaypoints();
        active.start();
    }

    @Override
    public void clearObjectives() {
        removeObjectives(ignored -> true);
    }

    @Override
    public void removeObjective(@NotNull ActiveObjective objective) {
        plugin.getObjectiveEventManager().unregister(objective);
        currentObjectives.remove(objective);
        // Remove from database when objective is removed
        objective.removeFromDatabase();
    }

    public void removeActive(@NotNull ActiveQuest quest) {
        endQuest(quest, null, false);
    }

    public boolean finishQuest(@NotNull ActiveQuest quest, boolean rewarded) {
        return endQuest(quest, System.currentTimeMillis(), rewarded);
    }

    private boolean endQuest(ActiveQuest quest, Long completedAt, boolean rewarded) {
        Long startedAt = activeQuests.remove(quest);
        if (startedAt == null) return false;
        refreshQuestWaypoints();
        if (trackedQuest == quest) setTrackedQuest(null, 99);
        stopObjectives(quest.getQuest());
        if (completedAt == null) quest.getHeld().clear();
        if (completedAt != null) completedQuests.put(quest.getQuest(), completedAt);
        if (rewarded) plugin.getPendingRewards().completeQuest(this, quest.getQuest(), completedAt);
        else plugin.getDatabaseManager().endQuest(characterId, quest.getQuest(), completedAt);
        quest.report(completedAt == null ? QQuestProgressEvent.Step.DROPPED : QQuestProgressEvent.Step.COMPLETED, startedAt);
        return true;
    }

    private void stopObjectives(Completable owner) {
        for (ActiveObjective objective : new ArrayList<>(currentObjectives)) {
            if (objective.getCompletable() != owner) continue;
            plugin.getObjectiveEventManager().unregister(objective);
            currentObjectives.remove(objective);
        }
    }

    /**
     * Goes on with the new version of a quest.
     *
     * @param replacement null if the quest is gone. The progress stays saved in case that it comes back
     */
    public void replaceQuest(@NotNull QQuest old, @Nullable QQuest replacement) {
        Long completedAt = completedQuests.remove(old);
        if (completedAt != null && replacement != null) completedQuests.put(replacement, completedAt);
        ActiveQuest before = getActiveQuest(old);
        if (before == null) return;
        List<QuestRestore.Progress> progress = QuestRestore.capture(before);
        stopObjectives(old);
        Long startedAt = activeQuests.remove(before);
        ActiveQuest next = replacement == null ? null
                : new ActiveQuest(this, replacement, before.getCurrentStage().getId(), before.hasCompletedStage());
        if (trackedQuest == before) trackedQuest = next;
        if (displayed == before) displayed = next;
        if (next == null) {
            before.getHeld().clear();
            before.tellChanged();
        } else {
            activeQuests.put(next, startedAt);
            next.takeOver(before);
            QuestRestore.apply(next, progress);
            // Otherwise the end of the loading does it
            if (dataLoaded) next.resume();
        }
        refreshQuestWaypoints();
    }

    /** Takes the objectives that everybody has, after they have changed. */
    public void replaceGlobalObjectives(@Nullable GlobalObjectives old) {
        if (!dataLoaded || closed) return;
        if (old != null) stopObjectives(old);
        activateGlobalObjectives();
    }

    /** @param replacement null if the event is gone */
    public void replaceTrackedEvent(@NotNull QEvent old, @Nullable QEvent replacement) {
        if (trackedEvent == old) setTrackedEvent(replacement, replacement == null ? 0 : currentTrackedEventPriority);
    }

    private void refreshQuestWaypoints() {
        WaypointDisplays displays = plugin.getWaypointDisplays();
        if (displays != null) displays.refreshQuestPoints(player);
    }

    public @NotNull Map<ActiveQuest, Long> getActiveQuests() {
        return activeQuests;
    }

    public ActiveQuest getActiveQuest(QQuest quest) {
        for (ActiveQuest activeQuest : activeQuests.keySet()) {
            if (activeQuest.getQuest() == quest) {
                return activeQuest;
            }
        }
        return null;
    }

    public @NotNull Map<QQuest, Long> getCompletedQuests() {
        return completedQuests;
    }

    // Removes a quest without completing it
    /**
     * Drops the quest from this character's active and completed quests, as if it had never been started.
     * Returns false when there was nothing to reset.
     */
    public boolean resetQuest(@NotNull QQuest quest) {
        ActiveQuest active = getActiveQuest(quest);
        if (active != null) endQuest(active, null, false);
        boolean wasCompleted = completedQuests.remove(quest) != null;
        plugin.getDatabaseManager().resetQuest(characterId, quest);
        return active != null || wasCompleted;
    }

    public void removeQuest(QQuest quest) {
        ActiveQuest toRemove = getActiveQuest(quest);
        if (toRemove != null) {
            removeActive(toRemove);
        }
    }

    @Override
    public Set<ActiveObjective> getCurrentObjectives() {
        return currentObjectives;
    }

    @Override
    public boolean hasObjective(QObjective objective) {
        return currentObjectives.stream().anyMatch(o -> o.getObjective() == objective);
    }

    public boolean isInConversation() {
        return isInConversation;
    }

    public void setInConversation(boolean inConversation) {
        isInConversation = inConversation;
    }

    public void addChat(@NotNull Component chatComponent) {
        chatQueue.add(chatComponent);
    }

    public ActiveDialogue getActiveDialogue() {
        return activeDialogue;
    }

    public void setActiveDialogue(ActiveDialogue activeDialogue) {
        this.activeDialogue = activeDialogue;
    }

    public ActiveQuest getDisplayed() {
        return displayed;
    }

    public void setDisplayed(ActiveQuest displayed) {
        this.displayed = displayed;
    }

    public Location getCompassTarget() {
        return compassTarget;
    }

    public void setCompassTarget(Location compassTarget) {
        this.compassTarget = compassTarget;
    }

    public boolean isInRegion(@NotNull QRegion region) {
        // Asked from the position: the set only follows moves, and misses a login or a reload inside a region.
        // By block, like the enter and leave events
        return region.isInRegion(player.getLocation().toBlockLocation());
    }

    public @NotNull Set<QRegion> getRegions() {
        return currentRegions;
    }

    public boolean isFrozen() {
        return frozen;
    }

    public void setFrozen(boolean frozen) {
        this.frozen = frozen;
    }

    public void sendMessagesInQueue(boolean darkmode) {
        List<Component> messages = chatQueue.messages();
        if (messages.isEmpty()) {
            return;
        }
        if (darkmode) {
            for (int i = 0; i < 12; i++) {
                sendMarkedMessage(Component.empty());
            }
        }
        for (Component chatComponent : messages) {
            String original = PaperAdventure.asJsonString(chatComponent, Locale.ENGLISH).replaceAll("\"color\":\"blue\"", "\"color\":\"dark_gray\"");
            Matcher matcher = pattern.matcher(original);
            String output = matcher.replaceAll("\"color\": \"dark_gray\"");

            Component darkComponent = GsonComponentSerializer.gson().deserialize(output);
            sendMarkedMessage(darkmode ? darkComponent : chatComponent);
        }
    }

    /** Whether the player has read this text since they joined. */
    public boolean hasReadDialogueLine(@NotNull String text) {
        return readDialogueLines.contains(text);
    }

    public void markDialogueLineRead(@NotNull String text) {
        readDialogueLines.add(text);
    }

    public void clearDialogueRecollection() {
        dialogueRecollection.clear();
    }

    public void addDialogueRecollection(@NotNull String speaker, @NotNull String text) {
        dialogueRecollection.add(speaker + ": " + text);
    }

    /** Leaves a line in the chat that shows the whole dialogue on hover. */
    public void sendDialogueRecollection(@NotNull String speaker) {
        if (dialogueRecollection.isEmpty()) return;
        String label = player.locale().getLanguage().equals("de") ? "Gespräch mit " + speaker : "Conversation with " + speaker;
        player.sendMessage(Component.text(label, NamedTextColor.GRAY, TextDecoration.ITALIC)
                .hoverEvent(HoverEvent.showText(Component.text(String.join("\n", dialogueRecollection)))));
    }

    public void sendMarkedMessage(Component component) {
        player.sendMessage(component.append(Component.text("").clickEvent(ClickEvent.runCommand("qxl_marker"))));
    }

    public boolean hasQuest(@NotNull QQuest quest) {
        for (ActiveQuest q : activeQuests.keySet()) {
            if (q.getQuest() == quest) {
                return true;
            }
        }
        return false;
    }

    public @Nullable ActiveQuest getActive(@NotNull String name) {
        for (ActiveQuest q : activeQuests.keySet()) {
            if (q.getQuest().getName().equals(name)) {
                return q;
            }
        }
        return null;
    }

    public ActiveQuest getTrackedQuest() {
        return trackedQuest;
    }

    public void setTrackedQuest(QQuest trackedQuest, int priority) {
        if (trackedQuest == null) {
            this.trackedQuest = null;
            currentTrackedQuestPriority = 0;
            return;
        }
        if (priority < currentTrackedQuestPriority) {
            return;
        }
        for (ActiveQuest activeQuest : activeQuests.keySet()) {
            if (activeQuest.getQuest() == trackedQuest) {
                this.trackedQuest = activeQuest;
                currentTrackedQuestPriority = priority;
                return;
            }
        }
    }

    public @NotNull Player getPlayer() {
        return player;
    }

    public void sendMessage(Component component) {
        player.sendMessage(GlobalTranslator.render(component, player.locale()));
    }

    public QEvent getTrackedEvent() {
        return trackedEvent;
    }

    public PlayerExplorer getExplorer() {
        return explorer;
    }

    public void setTrackedEvent(QEvent trackedEvent, int priority) {
        if (priority < currentTrackedEventPriority && trackedEvent != null) {
            return;
        }
        this.trackedEvent = trackedEvent;
        currentTrackedEventPriority = priority;
    }

    public void setContentGuideText(Component component) {
        explorerContentGuide = component;
    }

    public Component getContentGuideText() {
        return explorerContentGuide;
    }

    public int getCurrentTrackedEventPriority() {
        return currentTrackedEventPriority;
    }

    public UUID getUUID() {
        return uuid;
    }

    /**
     * Gives experience through the level system, so it reaches the right account and shows level-ups.
     *
     * @return false if the currency is not an experience currency
     */
    public boolean giveExperience(String currency, long amount) {
        if (!java.util.Set.of("xp_character", "xp_alliance", "xp_exploration").contains(currency)) return false;
        var database = de.erethon.hecate.Hecate.getInstance().getDatabaseManager();
        if ("xp_character".equals(currency)) {
            var character = database.getCurrentCharacter(getPlayer());
            if (character != null) de.erethon.hecate.progression.LevelUtil.giveCharacterXp(character, amount);
            return true;
        }
        var account = database.getHPlayer(getPlayer());
        if (account == null) return true;
        if ("xp_alliance".equals(currency)) de.erethon.hecate.progression.LevelUtil.giveAllianceXp(account, amount);
        else de.erethon.hecate.progression.LevelUtil.giveWorldSeekerXp(account, amount);
        return true;
    }

    public int getCharacterLevel() {
        var character = de.erethon.hecate.Hecate.getInstance().getDatabaseManager().getCurrentCharacter(getPlayer());
        return character == null ? 1 : character.getLevel();
    }

    public UUID getCharacterId() {
        return characterId;
    }

    public boolean isDataLoaded() {
        return dataLoaded;
    }

    public Optional<String> getCurrentJobId() {
        return currentJobId;
    }

    public void setCurrentJobId(@Nullable String jobId) {
        currentJobId = Optional.ofNullable(jobId)
                .map(String::trim)
                .filter(id -> !id.isEmpty());
    }

    public static QPlayer get(Player player) {
        return QuestsXL.get().getDatabaseManager().getCurrentPlayer(player);
    }
}
