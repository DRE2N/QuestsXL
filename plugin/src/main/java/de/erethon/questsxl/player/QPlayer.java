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
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.component.objective.ActiveObjective;
import de.erethon.questsxl.component.objective.QObjective;
import de.erethon.questsxl.event.QQuestProgressEvent;
import de.erethon.questsxl.quest.ActiveQuest;
import de.erethon.questsxl.quest.QQuest;
import de.erethon.questsxl.livingworld.region.QRegion;
import io.papermc.paper.adventure.PaperAdventure;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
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
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class QPlayer implements ObjectiveHolder, Scorable, Quester {

    private final QuestsXL plugin = QuestsXL.get();

    UUID uuid;
    private final UUID characterId;
    Player player;
    ServerPlayer serverPlayer;

    private final ConcurrentHashMap<ActiveQuest, Long> activeQuests = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<QQuest, Long> completedQuests = new ConcurrentHashMap<>();
    private final Set<ActiveObjective> currentObjectives = new HashSet<>();
    private final List<Component> chatQueue = new CopyOnWriteArrayList<>();
    private final List<String> dialogueRecollection = new ArrayList<>();

    private final Set<QRegion> currentRegions = new HashSet<>();
    private final ConcurrentHashMap<String, Integer> scores = new ConcurrentHashMap<>();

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
        QuestsXL.log("Active: " + activeQuests.keySet().size());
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
        return characterId.toString();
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
                    for (ActiveQuest quest : List.copyOf(activeQuests.keySet())) {
                        if (quest.hasCompletedStage()) quest.retryStageTransition();
                        else quest.getCurrentStage().checkCompleted(this);
                    }
                    if (trackedQuest == null && activeQuests.size() == 1) {
                        setTrackedQuest(activeQuests.keySet().iterator().next().getQuest(), 0);
                    }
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
        QuestsXL.log(player.getName() + " now has " + currentObjectives.size() + " objectives.");
    }

    public void send(@NotNull String msg) {
        MessageUtil.sendMessage(getPlayer(), msg);
    }

    public void addActive(@NotNull QQuest quest) {
        if (closed || hasQuest(quest) || !quest.getStages().getFirst().canStart(this)) return;
        ActiveQuest active = new ActiveQuest(this, quest);
        activeQuests.put(active, System.currentTimeMillis());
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
        endQuest(quest, null);
    }

    public boolean finishQuest(@NotNull ActiveQuest quest) {
        return endQuest(quest, System.currentTimeMillis());
    }

    private boolean endQuest(ActiveQuest quest, Long completedAt) {
        Long startedAt = activeQuests.remove(quest);
        if (startedAt == null) return false;
        if (trackedQuest == quest) setTrackedQuest(null, 99);
        for (ActiveObjective objective : new ArrayList<>(currentObjectives)) {
            if (objective.getCompletable() == quest.getQuest()) {
                plugin.getObjectiveEventManager().unregister(objective);
                currentObjectives.remove(objective);
            }
        }
        if (completedAt != null) completedQuests.put(quest.getQuest(), completedAt);
        plugin.getDatabaseManager().endQuest(characterId, quest.getQuest(), completedAt);
        quest.report(completedAt == null ? QQuestProgressEvent.Step.DROPPED : QQuestProgressEvent.Step.COMPLETED, startedAt);
        return true;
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
        if (active != null) endQuest(active, null);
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
        return currentRegions.contains(region);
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
        if (chatQueue.isEmpty()) {
            return;
        }
        if (darkmode) {
            for (int i = 0; i < 12; i++) {
                sendMarkedMessage(Component.empty());
            }
        }
        for (Component chatComponent : chatQueue) {
            String original = PaperAdventure.asJsonString(chatComponent, Locale.ENGLISH).replaceAll("\"color\":\"blue\"", "\"color\":\"dark_gray\"");
            Matcher matcher = pattern.matcher(original);
            String output = matcher.replaceAll("\"color\": \"dark_gray\"");

            Component darkComponent = GsonComponentSerializer.gson().deserialize(output);
            sendMarkedMessage(darkmode ? darkComponent : chatComponent);
        }
    }

    public void endDialogueAndSendRecollection(String sender) {
        StringBuilder hoverText = new StringBuilder();
        for (String s : dialogueRecollection) {
            hoverText.append(s + "\n");
        }
        Component recollection = Component.text("Dialog mit " + sender + " beendet.", NamedTextColor.GRAY)
                .hoverEvent(HoverEvent.showText(Component.text(hoverText.toString())))
                .decorate(TextDecoration.ITALIC);
        player.sendMessage(recollection);
    }

    public void sendConversationMsg(@NotNull QTranslatable translatable, QTranslatable senderName, int id, int max, boolean hasMoreMessages) {
        renderConversationMsg(translatable, senderName, id, max, hasMoreMessages, true);
    }

    public void redrawConversationMsg(@NotNull QTranslatable translatable, QTranslatable senderName, int id, int max, boolean hasMoreMessages) {
        renderConversationMsg(translatable, senderName, id, max, hasMoreMessages, false);
    }

    private void renderConversationMsg(@NotNull QTranslatable translatable, QTranslatable senderName, int id, int max,
                                       boolean hasMoreMessages, boolean addToRecollection) {
        Component message = translatable.get();
        Component renderedMessage = GlobalTranslator.render(message, getPlayer().locale());
        renderedMessage = renderedMessage.colorIfAbsent(TextColor.color(220, 220, 220)); // A nice light gray

        sendMessagesInQueue(true);
        String plainSenderName = PlainTextComponentSerializer.plainText().serialize(GlobalTranslator.render(senderName.get(), getPlayer().locale()));
        sendMarkedMessage(Component.empty());
        sendMarkedMessage(Component.empty());
        sendMarkedMessage(Component.empty());
        Component skipButton = Component.empty();
        if (hasMoreMessages) {
            skipButton = miniMessage.deserialize(" <gray>[<yellow><click:run_command:'/q dialogue next'>>></click></yellow>]")
                    .append(Component.text("").clickEvent(ClickEvent.runCommand("qxl_marker")));
        }
        Component header = miniMessage.deserialize("<green>                      <b>" + plainSenderName + "<!b> <dark_gray> -  <gray>[" + id + "/" + max + "]");
        sendMarkedMessage(header.append(skipButton));
        sendMarkedMessage(Component.empty());
        sendMarkedMessage(renderedMessage);
        if (addToRecollection) {
            dialogueRecollection.add(plainSenderName + ": " + PlainTextComponentSerializer.plainText().serialize(renderedMessage));
        }
        sendMarkedMessage(Component.empty());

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

    public @NotNull List<Component> getChatQueue() {
        return chatQueue;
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
