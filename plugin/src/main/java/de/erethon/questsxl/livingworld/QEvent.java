package de.erethon.questsxl.livingworld;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.ExecutionContext;
import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.common.script.MacroProcessor;
import de.erethon.questsxl.common.QComponent;
import de.erethon.questsxl.common.script.QConfigLoader;
import de.erethon.questsxl.common.QRegistries;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.Scorable;
import de.erethon.questsxl.common.data.QDatabaseManager;
import de.erethon.questsxl.component.condition.QCondition;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.event.QEventCompleteEvent;
import de.erethon.questsxl.component.objective.ActiveObjective;
import de.erethon.questsxl.common.ObjectiveHolder;
import de.erethon.questsxl.component.objective.QObjective;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.common.Completable;
import de.erethon.questsxl.common.QStage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.*;

public class QEvent implements Completable, ObjectiveHolder, Scorable, QComponent, Quester, Explorable {

    private final QuestsXL plugin = QuestsXL.get();
    private final QDatabaseManager databaseManager = plugin.getDatabaseManager();

    private final File file;
    public YamlConfiguration cfg;
    private boolean isValid;
    private QComponent parent;

    private final String id;
    private QTranslatable displayName;
    private final List<QStage> stages = new ArrayList<>();
    private final List<QAction> updateActions = new ArrayList<>();
    private final List<QAction> startActions = new ArrayList<>();
    private final Set<QCondition> startConditions = new LinkedHashSet<>();

    private final Map<Integer, Set<QAction>> rewards = new LinkedHashMap<>();
    private boolean giveAllRewards = true;

    private final Set<ActiveObjective> currentObjectives = new HashSet<>();

    private String objectiveDisplayText;

    private int cooldown;

    private int range;
    private int canActivateRange;

    private EventState state;

    private final Map<String, Integer> scores = new HashMap<>();

    private Location centerLocation = null;

    private long timeLastCompleted;

    private QStage currentStage;

    // State - runtime stuff
    private final Set<QPlayer> playersInRange = new HashSet<>();
    private final Map<QPlayer, Integer> eventParticipation = new HashMap<>();
    private QPlayer lastInstigator;

    public QEvent(File file) {
        String fileName = file.getName();
        this.file = file;
        id = fileName.replace(".yml", "");
        cfg = YamlConfiguration.loadConfiguration(file);
        if (cfg.getKeys(false).isEmpty()) {
            QuestsXL.get().getErrors().add(new FriendlyError("Event: " + this.getName(), "Datei ungültig.", "Datei " + file.getName() + " ist ungültig.", "Wahrscheinlich falsche Einrückung."));
            isValid = false;
            return;
        }
        load();
    }

    @Override
    public String getName() {
        return id;
    }

    @Override
    public String getUniqueId() {
        return id;
    }

    @Override
    public void reward(QPlayer player) {
        reward();
    }

    @Override
    public void reward(Set<QPlayer> players) {
        reward();
    }

    public void reward() {
        // Build the full set of players to reward: participants + players in range with 0 participation
        Map<QPlayer, Integer> toReward = new HashMap<>(eventParticipation);
        for (QPlayer player : playersInRange) {
            toReward.putIfAbsent(player, 0);
        }
        for (Map.Entry<QPlayer, Integer> playerEntry : toReward.entrySet()) {
            new QEventCompleteEvent(playerEntry.getKey().getPlayer(), playerEntry.getKey(), this, playerEntry.getValue()).callEvent();
            if (giveAllRewards) {
                for (Map.Entry<Integer, Set<QAction>> reward : rewards.entrySet()) {
                    if (reward.getKey() <= playerEntry.getValue()) {
                        for (QAction action : reward.getValue()) {
                            runRewardAction(playerEntry, action);
                        }
                    }
                }
                continue;
            }
            int highestRewardKey = rewards.keySet().stream()
                    .filter(key -> key <= playerEntry.getValue())
                    .max(Integer::compareTo)
                    .orElse(-1);
            if (highestRewardKey != -1) {
                for (QAction action : rewards.get(highestRewardKey)) {
                    runRewardAction(playerEntry, action);
                }
            }
        }
    }

    private void runRewardAction(Map.Entry<QPlayer, Integer> playerEntry, QAction action) {
        try {
            action.play(playerEntry.getKey());
        } catch (Exception e) {
            FriendlyError error = new FriendlyError("Event: " + id, "Failed to execute reward action", e.getMessage(), "Action: " + action.getClass().getSimpleName());
            error.addPlayer(playerEntry.getKey());
            error.addStacktrace(e.getStackTrace());
            QuestsXL.get().getErrors().add(error);
        }
    }

    @Override
    public List<QStage> getStages() {
        return stages;
    }

    public String getId() {
        return id;
    }

    public void setState(EventState state) {
        this.state = state;
        // Save state to database whenever it changes
        databaseManager.saveEventState(this);
    }

    public void update() {
        long currentTime = System.currentTimeMillis();
        switch (state) {
            case ACTIVE -> {
                playersInRange.clear();
                for (Player player : centerLocation.getNearbyPlayers(range)) {
                    if (!Bukkit.getOnlinePlayers().contains(player)) {
                        continue;
                    }
                    QPlayer qPlayer = databaseManager.getCurrentPlayer(player);
                    if (qPlayer != null && qPlayer.isDataLoaded()) {
                        playersInRange.add(qPlayer);
                    }
                }
                for (QAction action : updateActions) {
                    action.play(this);
                }
            }
            case NOT_STARTED -> {
                if (getCenterLocation().getNearbyPlayers(canActivateRange).isEmpty()) {
                    return; // No players in range
                }
                try (var frame = ExecutionContext.frame(this, this)) {
                    for (QCondition condition : startConditions) {
                        if (!condition.check(this)) {
                            return; // Conditions aren't met
                        }
                    }
                }
                if (timeLastCompleted > 0 && currentTime - timeLastCompleted < cooldown * 1000L) {
                    return; // Cooldown not over yet
                }
                startEvent();
                QuestsXL.log("Event " + getName() + " started with stage " + currentStage.getId() + " with " + getCurrentObjectives().size() + " objectives.");
            }
            case COMPLETED, FAILED -> {
                if (currentTime - timeLastCompleted > cooldown * 1000L) {
                    state = EventState.NOT_STARTED;
                }
            }
            case DISABLED -> {
                // Nothing to see here.
            }
        }
    }

    public void startFromAction(boolean skipConditions) {
        if ((state == EventState.DISABLED || state == EventState.ACTIVE) && !skipConditions) {
            return;
        }
        try (var frame = ExecutionContext.frame(this, this)) {
            for (QCondition condition : startConditions) {
                if (!condition.check(this) && !skipConditions) {
                    return;
                }
            }
        }
        startEvent();
        QuestsXL.log("Event " + getName() + " started from action.");
    }

    private void startEvent() {
        if (state == EventState.ACTIVE) {
            return;
        }
        stages.getFirst().start(this);
        currentStage = stages.getFirst();
        state = EventState.ACTIVE;
        for (QAction action : startActions) {
            action.play(this);
        }
    }

    public void stop(boolean failed) {
        QuestsXL.log("Event " + getName() + " stopped. Failed: " + failed);
        state = failed ? EventState.FAILED : EventState.COMPLETED;
        timeLastCompleted = System.currentTimeMillis();
        clearObjectives();
        playersInRange.clear();
        eventParticipation.clear();
        // Save state to database
        databaseManager.saveEventState(this);
    }

    public void progress() {
        QStage next = null;
        if (currentStage == null) {
            currentStage = stages.getFirst();
            return;
        }
        int currentIndex = stages.indexOf(currentStage);
        if (currentIndex >= 0 && currentIndex + 1 < stages.size()) {
            next = stages.get(currentIndex + 1);
        }
        if (next == null) {
            finish();
            return;
        }
        transitionTo(next);
        QuestsXL.log("Event " + getName() + " progressed to stage " + currentStage.getId());
    }

    public void finish() {
        QuestsXL.log("Event " + getName() + " finished.");
        reward();
        state = EventState.COMPLETED;
        timeLastCompleted = System.currentTimeMillis();
        clearObjectives();
        playersInRange.clear();
        eventParticipation.clear();
        // Save state to database
        databaseManager.saveEventState(this);
    }

    public void setCurrentStage(int stageId) {
        QStage target = findStage(stageId).orElseThrow(() ->
                new IllegalArgumentException("Event " + id + " has no stage with id " + stageId));
        transitionTo(target);
    }

    public void restoreCurrentStage(int stageId) {
        currentStage = findStage(stageId).orElse(null);
    }

    private void transitionTo(QStage target) {
        clearObjectives();
        currentStage = target;
        target.start(this);
        databaseManager.saveEventState(this);
    }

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
    }

    @Override
    public int getScore(@NotNull String id) {
        return scores.getOrDefault(id, 0);
    }

    public EventState getState() {
        return state;
    }

    public Set<QPlayer> getPlayersInRange() {
        return playersInRange;
    }

    public Location getCenterLocation() {
        return centerLocation;
    }

    public void setCenterLocation(Location centerLocation) {
        this.centerLocation = centerLocation;
    }

    public void participate(@NotNull QPlayer player, int amount) {
        eventParticipation.put(player, eventParticipation.getOrDefault(player, 0) + amount);
        QuestsXL.log("Player " + player.getName() + " participated in event " + getName() + " with " + amount + " points. (Total: " + eventParticipation.get(player) + ")");
    }

    public int getEventParticipation(@NotNull QPlayer player) {
        if (!eventParticipation.containsKey(player)) {
            return 0;
        }
        return eventParticipation.get(player);
    }

    public Map<QPlayer, Integer> getParticipants() {
        return eventParticipation;
    }

    public Map<String, Integer> getScores() {
        return scores;
    }

    public long getTimeLastCompleted() {
        return timeLastCompleted;
    }

    public void setTimeLastCompleted(long timeLastCompleted) {
        this.timeLastCompleted = timeLastCompleted;
    }

    public void removePlayerOnDisconnect(QPlayer player) {
        playersInRange.remove(player); // Sometimes this seems necessary
    }

    public QPlayer getLastInstigator() {
        return lastInstigator;
    }

    public void setLastInstigator(QPlayer lastInstigator) {
        this.lastInstigator = lastInstigator;
    }

    @Override
    public QComponent getParent() {
        return null;
    }

    @Override
    public void setParent(QComponent parent) {
        // We are the top-level component, so we don't need to set a parent.
    }

    @Override
    public void load() {
        String source = file.getName();
        MacroProcessor.process(cfg, QuestsXL.get().getMacroRegistry());
        ConfigurationSection locationSection = cfg.getConfigurationSection("startLocation");

        // Load displayName
        if (cfg.contains("displayName")) {
            displayName = QTranslatable.fromString(cfg.getString("displayName"));
        }

        cooldown = cfg.getInt("cooldown", 0);
        range = cfg.getInt("range", 32);
        canActivateRange = cfg.getInt("canActivateRange", range);
        String worldName = locationSection.getString("world", "Erethon");
        double x = locationSection.getDouble("x");
        double y = locationSection.getDouble("y");
        double z = locationSection.getDouble("z");
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            throw new RuntimeException("The startLocation contains the world " + worldName + ", which does not exist.");
        }
        centerLocation = new Location(world, x, y, z);
        if (cfg.contains("startConditions")) {
            startConditions.addAll((Collection<? extends QCondition>) QConfigLoader.load(this, "startConditions", cfg, QRegistries.CONDITIONS, source));
            for (QCondition condition : startConditions) {
                condition.setParent(this);
            }
        }

        if (cfg.contains("onUpdate")) {
            updateActions.addAll((Collection<? extends QAction>) QConfigLoader.load(this, "onUpdate", cfg, QRegistries.ACTIONS, source));
            for (QAction action : updateActions) {
                action.setParent(this);
            }
        }

        if (cfg.contains("onStart")) {
            startActions.addAll((Collection<? extends QAction>) QConfigLoader.load(this, "onStart", cfg, QRegistries.ACTIONS, source));
            for (QAction action : startActions) {
                action.setParent(this);
            }
        }

        if (cfg.contains("rewards")) {
            ConfigurationSection rewardSection = cfg.getConfigurationSection("rewards");
            for (String key : rewardSection.getKeys(false)) {
                ConfigurationSection rewardEntry = rewardSection.getConfigurationSection(key);
                int id = Integer.parseInt(key);
                Set<QComponent> rewardSet = (Set<QComponent>) QConfigLoader.load(this, key, rewardSection, QRegistries.ACTIONS, source);
                if (rewardSet == null) {
                    continue;
                }
                Set<QAction> actionSet = new LinkedHashSet<>();
                for (QComponent loadable : rewardSet) {
                    if (loadable instanceof QAction action) {
                        actionSet.add(action);
                        action.setParent(this);
                    }
                }
                rewards.put(id, actionSet);
            }
        }
        giveAllRewards = cfg.getBoolean("giveAllRewards", true);

        ConfigurationSection stageSection = cfg.getConfigurationSection("stages");
        if (stageSection == null) {
            QuestsXL.log("Event " + id + " does not contain any stages!");
            return;
        }
        for (String key : stageSection.getKeys(false)) {
            ConfigurationSection stageS = stageSection.getConfigurationSection(key);
            if (stageS == null) {
                continue;
            }
            int id = Integer.parseInt(key);
            QStage stage = new QStage(this, id);
            stage.setParent(this);
            try {
                stage.load(this, stageS, source);
            } catch (Exception e) {
                QuestsXL.get().getErrors().add(new FriendlyError("Event: " + this.getName(), "Stage " + id + " konnte nicht geladen werden.", e.getMessage(), "...").addStacktrace(e.getStackTrace()));
            }
            stages.add(stage);
        }

        // Set default state - actual state will be loaded from database after this
        state = EventState.NOT_STARTED;
        timeLastCompleted = 0;
        currentStage = null;

        isValid = true;
        QuestsXL.log("Loaded event " + id + " with " + stages.size() + " stages at " + centerLocation.getWorld().getName() + " / " + centerLocation.getX() + " / " + centerLocation.getY() + " / " + centerLocation.getZ());

        // Load state from database after basic configuration is loaded
        databaseManager.loadEventState(this);
    }

    public boolean isValid() {
        return isValid;
    }

    @Override
    public void addObjective(@NotNull ActiveObjective objective) {
        currentObjectives.add(objective);
    }

    @Override
    public boolean hasObjective(@NotNull QObjective objective) {
        return currentObjectives.stream().anyMatch(o -> o.getObjective() == objective);
    }

    @Override
    public Set<ActiveObjective> getCurrentObjectives() {
        return currentObjectives;
    }

    @Override
    public void removeObjective(@NotNull ActiveObjective objective) {
        plugin.getObjectiveEventManager().unregister(objective);
        currentObjectives.remove(objective);
        objective.removeFromDatabase();
    }

    @Override
    public void clearObjectives() {
        removeObjectives(ignored -> true);

    }

    @Override
    public void progress(@Nullable Completable completable) {
        progress();
    }

    @Override
    public Location getLocation() {
        return centerLocation;
    }

    public int getRange() {
        return range;
    }

    public QStage getCurrentStage() {
        return currentStage;
    }

    public QPlayer getTopPlayer() {
        QPlayer top = null;
        int topScore = 0;
        for (Map.Entry<QPlayer, Integer> entry : eventParticipation.entrySet()) {
            if (entry.getValue() > topScore) {
                top = entry.getKey();
                topScore = entry.getValue();
            }
        }
        return top;
    }

    public String getObjectiveDisplayText() {
        return objectiveDisplayText;
    }

    public void setObjectiveDisplayText(String objectiveDisplayText) {
        this.objectiveDisplayText = objectiveDisplayText;
    }

    public YamlConfiguration getCfg() {
        return cfg;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public QTranslatable displayName() {
        return displayName;
    }

    public int getRemainingCooldownSeconds() {
        long currentTime = System.currentTimeMillis();
        long timeSinceCompletion = currentTime - timeLastCompleted;
        long cooldownMillis = cooldown * 1000L;
        if (timeSinceCompletion >= cooldownMillis) {
            return 0;
        }
        return (int) ((cooldownMillis - timeSinceCompletion) / 1000);
    }

    @Override
    public Location location() {
        return centerLocation;
    }
}
