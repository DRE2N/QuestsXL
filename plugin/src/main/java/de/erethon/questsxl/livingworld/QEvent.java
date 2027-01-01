package de.erethon.questsxl.livingworld;

import de.erethon.hecate.hint.Hint;
import de.erethon.hecate.hint.Hints;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.ExecutionContext;
import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.common.script.MacroProcessor;
import de.erethon.questsxl.common.QComponent;
import de.erethon.questsxl.common.script.QConfigLoader;
import de.erethon.questsxl.common.script.QLocation;
import de.erethon.questsxl.common.QRegistries;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.Scorable;
import de.erethon.questsxl.common.data.QDatabaseManager;
import de.erethon.questsxl.component.condition.QCondition;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.component.objective.ActiveObjective;
import de.erethon.questsxl.common.ObjectiveHolder;
import de.erethon.questsxl.component.objective.QObjective;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.location.NamedLocation;
import de.erethon.questsxl.common.Completable;
import de.erethon.questsxl.common.QStage;
import de.erethon.questsxl.runtime.RuntimeScope;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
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

    private final String source;
    private final Location incidentCenter;
    public YamlConfiguration cfg;
    private boolean isValid;
    private QComponent parent;

    private final String id;
    private QTranslatable displayName;
    private String author;
    private final List<QStage> stages = new ArrayList<>();
    private final List<QAction> updateActions = new ArrayList<>();
    private final List<QAction> startActions = new ArrayList<>();
    private final List<QAction> finishActions = new ArrayList<>();
    private final List<QAction> failActions = new ArrayList<>();
    private final Set<QCondition> startConditions = new LinkedHashSet<>();

    private final EventRewards rewards = new EventRewards();

    private final Set<ActiveObjective> currentObjectives = new HashSet<>();

    private String objectiveDisplayText;

    private int cooldown;
    private int timeoutSeconds;
    private long runStartedAt;

    private EventSelector.Purpose purpose = EventSelector.Purpose.WORLD;

    private int range;
    private int canActivateRange;
    private boolean autoStart;

    private EventState state;

    private final Map<String, Integer> scores = new HashMap<>();

    private Location centerLocation = null;
    private QLocation centerDefinition;

    private long timeLastCompleted;

    private QStage currentStage;

    // State - runtime stuff
    private final Set<QPlayer> playersInRange = new HashSet<>();
    /** Characters who were in range at any time of this run. */
    private final Map<UUID, EventVisit> visits = new LinkedHashMap<>();
    private final Map<UUID, Integer> eventParticipation = new HashMap<>();
    private boolean creditProgress;
    private int assumedPlayers;
    private final Map<UUID, Long> supportedAt = new HashMap<>();
    private final Map<UUID, Runnable> ownedMobs = new LinkedHashMap<>();
    private RuntimeScope stageTasks;
    private RuntimeScope runTasks;
    private EventParticipationProfile participationProfile = EventParticipationProfile.NONE;
    private final EventSignals signals = new EventSignals();
    private boolean playtest;
    private final EventRunTrace trace = new EventRunTrace();
    private UUID runId;
    private QStage completedStage;
    private boolean ready;
    private boolean retired;
    private boolean ending;
    private boolean starting;
    private Set<QPlayer> objectiveContributors;
    private QPlayer lastInstigator;

    public QEvent(File file) {
        this(file.getName().replaceFirst("\\.ya?ml$", ""), file.getName(),
                YamlConfiguration.loadConfiguration(file), null);
    }

    /** Creates an event from an already prepared configuration, such as one variant of a shared event file. */
    public static QEvent fromConfiguration(String id, String source, YamlConfiguration configuration) {
        return new QEvent(id, source, configuration, null);
    }

    public static QEvent incident(String id, YamlConfiguration configuration, Location center) {
        return new QEvent(id, id, configuration, center.clone());
    }

    private QEvent(String id, String source, YamlConfiguration configuration, Location incidentCenter) {
        this.id = id;
        this.source = source;
        this.incidentCenter = incidentCenter;
        cfg = configuration;
        if (cfg.getKeys(false).isEmpty()) {
            QuestsXL.get().getErrors().add(new FriendlyError("Event: " + id, "Datei ungültig.",
                    "Datei " + source + " ist ungültig.", "Wahrscheinlich falsche Einrückung."));
            return;
        }
        load();
        if (isIncident()) {
            ready = isValid;
        }
    }

    public void setPlaytest(boolean playtest) {
        this.playtest = playtest;
    }

    /** Runs the event for its authors. Nobody is rewarded, and quests, event chains and statistics don't notice it. */
    public boolean startPlaytest() {
        if (state == EventState.ACTIVE || isIncident()) return false;
        playtest = true;
        if (startEvent(true, true)) return true;
        playtest = false;
        return false;
    }

    public void stopPlaytest() {
        if (!playtest || isIncident()) return;
        if (state == EventState.ACTIVE) setState(EventState.NOT_STARTED);
        playtest = false;
        // Otherwise the event would start for real while its author is still standing there.
        timeLastCompleted = System.currentTimeMillis();
    }

    /** Lets a playtest be as hard as for a larger party. */
    public void setAssumedPlayers(int players) {
        assumedPlayers = players;
    }

    public int getAssumedPlayers() {
        return assumedPlayers;
    }

    public boolean isPlaytest() {
        return playtest;
    }

    public boolean isIncident() {
        return incidentCenter != null;
    }

    private void saveState() {
        if (!isIncident()) {
            databaseManager.saveEventState(this);
        }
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
        rewards.dispatch(this);
    }

    @Override
    public List<QStage> getStages() {
        return stages;
    }

    public String getId() {
        return id;
    }

    public void setState(EventState state) {
        switch (state) {
            case ACTIVE -> forceStart();
            case COMPLETED -> stop(false);
            case FAILED -> stop(true);
            case DISABLED, NOT_STARTED -> {
                if (!ready || retired || ending) return;
                if (this.state == EventState.ACTIVE) {
                    if (!playtest) plugin.getEventManager().chains().interrupted(this);
                    plugin.getEventManager().recordRun(this, "interrupted");
                }
                this.state = state;
                timeLastCompleted = 0;
                resetRun();
                saveState();
            }
        }
    }

    public void restoreState(EventState savedState, long completedAt) {
        if (retired) return;
        // An interrupted encounter is restarted cleanly. Only outcomes and cooldowns survive.
        state = savedState == EventState.ACTIVE ? EventState.NOT_STARTED : savedState;
        timeLastCompleted = completedAt;
        ready = true;
    }

    public void retire() {
        retired = true;
        if (isIncident() && state == EventState.ACTIVE) state = EventState.DISABLED;
        resetRun();
    }

    public void update() {
        if (!ready || retired || ending || state == EventState.DISABLED) return;
        if (state == EventState.ACTIVE) {
            if (timeoutSeconds > 0 && System.currentTimeMillis() - runStartedAt >= timeoutSeconds * 1000L) {
                stop(true);
                return;
            }
            refreshPlayersInRange();
            playActions(updateActions, stageTasks);
            if (state == EventState.ACTIVE && completedStage == currentStage) progress();
            return;
        }
        if (isIncident() || !cooldownElapsed()) return;
        if (state != EventState.NOT_STARTED) {
            state = EventState.NOT_STARTED;
            saveState();
        }
        if (autoStart && plugin.getEventManager().chains().permitsAutoStart(this) && hasNearbyParticipants()) {
            startFromAction(false);
        }
    }

    public boolean startFromAction(boolean skipConditions) {
        return startEvent(skipConditions, false);
    }

    public boolean hasNearbyParticipants() {
        Location center = getCenterLocation();
        return !center.getNearbyPlayers(canActivateRange, player -> inRange(player, center, canActivateRange)).isEmpty();
    }

    public boolean startFromChain() {
        return state != EventState.DISABLED && startEvent(false, true);
    }

    public boolean forceStart() {
        return startEvent(true, true);
    }

    private boolean startEvent(boolean skipConditions, boolean force) {
        if (!ready || retired || starting || ending || state == EventState.ACTIVE
                || (!force && (state == EventState.DISABLED || !cooldownElapsed()))) return false;
        if (plugin.getEventManager().isHeld() && !playtest) return false;
        if (!plugin.getEventManager().chains().permitsStart(this)
                || !plugin.getEventManager().getIncidentManager().permitsFixedStart(this)) return false;
        starting = true;
        try {
            return beginRun(skipConditions, force);
        } finally {
            starting = false;
        }
    }

    private boolean beginRun(boolean skipConditions, boolean force) {
        visits.clear();
        refreshPlayersInRange();
        QStage first = stages.getFirst();
        if (!skipConditions) {
            try (var frame = ExecutionContext.rebind(this, this)) {
                for (QCondition condition : startConditions) {
                    if (!condition.check(this)) return false;
                }
            }
        }
        if (!force && !first.canStart(this)) return false;
        state = EventState.ACTIVE;
        runId = UUID.randomUUID();
        runStartedAt = System.currentTimeMillis();
        trace.begin(runId);
        rewards.resetDispatches();
        if (!playtest) plugin.getEventManager().chains().started(this);
        timeLastCompleted = 0;
        currentStage = first;
        stageTasks = new RuntimeScope();
        runTasks = new RuntimeScope();
        saveState();
        if (playActions(startActions, stageTasks)) activateStage(first);
        return true;
    }

    private boolean cooldownElapsed() {
        return timeLastCompleted == 0 || System.currentTimeMillis() - timeLastCompleted >= cooldown * 1000L;
    }

    private boolean inRange(Player player, Location center, double distance) {
        return (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE)
                && player.getLocation().distanceSquared(center) <= distance * distance
                && (!isIncident() || isPublicParticipant(player));
    }

    private boolean isPublicParticipant(Player player) {
        QPlayer character = databaseManager.getCurrentPlayer(player);
        return character != null && plugin.getInstanceManager().getOccupiedInstance(character) == null;
    }

    private void refreshPlayersInRange() {
        playersInRange.clear();
        Location center = getCenterLocation();
        for (Player player : center.getNearbyPlayers(range, candidate -> inRange(candidate, center, range))) {
            QPlayer qPlayer = databaseManager.getCurrentPlayer(player);
            if (qPlayer != null && qPlayer.isDataLoaded() && !qPlayer.isClosed()) {
                playersInRange.add(qPlayer);
                int stage = currentStage == null ? 0 : Math.max(0, stages.indexOf(currentStage));
                visits.computeIfAbsent(qPlayer.getCharacterId(), ignored -> new EventVisit(System.currentTimeMillis(), stage)).see(System.currentTimeMillis(), stage);
                if (state == EventState.ACTIVE) Hints.show(player, Hint.EVENT);
            }
        }
    }

    public boolean stop(boolean failed) {
        return stop(failed, () -> {});
    }

    public boolean stop(boolean failed, Runnable afterOutcome) {
        if (state != EventState.ACTIVE || ending || retired) return false;
        ending = true;
        boolean tested = playtest;
        state = failed ? EventState.FAILED : EventState.COMPLETED;
        trace.add("outcome", failed ? "Failed" : "Succeeded");
        timeLastCompleted = System.currentTimeMillis();
        if (stageTasks != null) stageTasks.close();
        clearObjectives();
        saveState();
        try {
            try {
                afterOutcome.run();
            } catch (RuntimeException exception) {
                reportActionError("outcome callback", exception);
            }
            playActions(failed ? failActions : finishActions, null);
            if (!failed) reward();
        } finally {
            plugin.getEventManager().recordRun(this, failed ? "failed" : "completed");
            resetRun();
            ending = false;
            if (!tested) plugin.getEventManager().chains().finished(this, failed);
            else if (!isIncident()) playtest = false;
        }
        return true;
    }

    public void completeStage(QStage stage) {
        if (!isCurrentStage(stage) || completedStage == stage) return;
        completedStage = stage;
        trace.add("stage", "Completed stage " + stage.getId());
        if (stages.getLast() == stage) {
            stop(false, () -> stage.runCompleteActions(this));
        } else {
            stageTasks.close();
            stageTasks = new RuntimeScope();
            stage.runCompleteActions(this);
            if (isCurrentStage(stage)) progress();
        }
    }

    public void progress() {
        if (state != EventState.ACTIVE || currentStage == null) return;
        int index = stages.indexOf(currentStage);
        if (index >= 0 && index + 1 < stages.size()) transitionTo(stages.get(index + 1));
        else stop(false);
    }

    public boolean setCurrentStage(int stageId) {
        QStage target = findStage(stageId).orElseThrow(() ->
                new IllegalArgumentException("Event " + id + " has no stage with id " + stageId));
        return transitionTo(target);
    }

    private boolean transitionTo(QStage target) {
        if (state != EventState.ACTIVE || target == currentStage || !target.canStart(this)) return false;
        stageTasks.close();
        clearObjectives();
        currentStage = target;
        completedStage = null;
        objectiveDisplayText = null;
        stageTasks = new RuntimeScope();
        activateStage(target);
        return true;
    }

    private void activateStage(QStage target) {
        trace.add("stage", "Entered stage " + target.getId());
        if (!target.start(this)) {
            if (isCurrentStage(target)) stop(true);
            return;
        }
        target.checkCompleted(this);
    }

    public boolean isCurrentStage(QStage stage) {
        return !retired && state == EventState.ACTIVE && currentStage == stage;
    }

    public EventRunTrace getTrace() {
        return trace;
    }

    public EventRunTrace.Snapshot inspectRun() {
        List<EventRunTrace.Progress> progress = currentObjectives.stream()
                .map(active -> new EventRunTrace.Progress(active.getComponentPath(), active.getProgress(),
                        active.getProgressGoal(), active.isCompleted()))
                .sorted(Comparator.comparing(EventRunTrace.Progress::objective))
                .toList();
        List<EventRunTrace.Credit> credit = getParticipants().entrySet().stream()
                .map(entry -> new EventRunTrace.Credit(entry.getKey().getName(), entry.getValue()))
                .sorted(Comparator.comparing(EventRunTrace.Credit::player))
                .toList();
        int queued = (stageTasks == null ? 0 : stageTasks.queuedTasks())
                + currentObjectives.stream().mapToInt(active -> active.getRuntimeScope().queuedTasks()).sum();
        return trace.snapshot(id, state, currentStage == null ? null : currentStage.getId(),
                playtest, getRemainingCooldownSeconds(), playersInRange.size(), ownedMobs.size(), queued, progress, credit);
    }

    public RuntimeScope getStageTasks() {
        return stageTasks;
    }

    /** Lasts through all stages, null while the event is not running. */
    public RuntimeScope getRunTasks() {
        return runTasks;
    }

    public UUID getRunId() {
        return runId;
    }

    public long getRunStartedAt() {
        return runStartedAt;
    }

    public boolean ownMob(UUID mobId, Runnable cleanup) {
        if (state != EventState.ACTIVE || retired) return false;
        ownedMobs.put(mobId, cleanup);
        return true;
    }

    public void interruptRun(UUID interruptedRun) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (interruptedRun.equals(runId) && state == EventState.ACTIVE) setState(EventState.NOT_STARTED);
        });
    }

    public Set<UUID> getOwnedMobIds() {
        return Set.copyOf(ownedMobs.keySet());
    }

    public void forgetMob(UUID mobId) {
        ownedMobs.remove(mobId);
    }

    public boolean acceptSignal(ActiveObjective objective, EventParticipationProfile.Signal kind, UUID entity,
                                ObjectiveHolder instigator) {
        return signals.award(this, participationProfile, objective, kind, entity, instigator);
    }

    /** @return what the last run paid, by character */
    public Map<UUID, EventRewards.Payout> getPayouts() {
        return rewards.payouts();
    }

    public EventSelector.Purpose getPurpose() {
        return purpose;
    }

    public int getRewardTiersPaid() {
        return rewards.dispatches();
    }

    public Set<QPlayer> getActionContributors() {
        return objectiveContributors == null ? Set.copyOf(playersInRange) : objectiveContributors;
    }

    /** Everyone who helps with an objective takes part, without a scoring profile. */
    public void setCreditProgress(boolean creditProgress) {
        this.creditProgress = creditProgress;
    }

    public void creditProgress(ObjectiveHolder instigator) {
        if (!creditProgress) return;
        if (objectiveContributors != null) objectiveContributors.forEach(player -> participate(player, 1));
        else if (instigator instanceof QPlayer player) participate(player, 1);
    }

    /** Someone was healed. Keeping others in the fight is taking part as well. */
    public void creditSupport(QPlayer healer, QPlayer healed) {
        int points = Math.max(participationProfile.points(EventParticipationProfile.Signal.SUPPORT), creditProgress ? 1 : 0);
        if (points == 0 || state != EventState.ACTIVE || healer.equals(healed) || !eventParticipation.containsKey(healed.getCharacterId()) || !acceptsSignalFrom(healer)) return;
        long now = System.currentTimeMillis();
        if (now - supportedAt.getOrDefault(healer.getCharacterId(), 0L) < EventParticipationProfile.SUPPORT_SECONDS * 1000L) return;
        supportedAt.put(healer.getCharacterId(), now);
        participate(healer, points, EventParticipationProfile.Signal.SUPPORT);
    }

    public void withObjectiveInstigator(ObjectiveHolder instigator, Runnable action) {
        if (objectiveContributors != null) action.run();
        else withObjectiveContributors(instigator instanceof QPlayer player ? Set.of(player) : Set.of(), action);
    }

    public void withObjectiveContributors(Set<QPlayer> contributors, Runnable action) {
        Set<QPlayer> previous = objectiveContributors;
        objectiveContributors = contributors;
        try {
            action.run();
        } finally {
            objectiveContributors = previous;
        }
    }

    private void resetRun() {
        if (runId != null && state != EventState.COMPLETED && state != EventState.FAILED) {
            trace.add("outcome", "Interrupted and cleared");
        }
        if (stageTasks != null) stageTasks.close();
        stageTasks = null;
        clearObjectives();
        if (runTasks != null) runTasks.close();
        runTasks = null;
        runId = null;
        signals.clear();
        List<Runnable> cleanupActions = List.copyOf(ownedMobs.values());
        ownedMobs.clear();
        for (Runnable cleanup : cleanupActions) {
            try {
                cleanup.run();
            } catch (RuntimeException exception) {
                reportActionError("mob cleanup", exception);
            }
        }
        currentStage = null;
        completedStage = null;
        lastInstigator = null;
        objectiveDisplayText = null;
        playersInRange.clear();
        eventParticipation.clear();
        supportedAt.clear();
        scores.clear();
    }

    private boolean playActions(List<QAction> actions, RuntimeScope scope) {
        for (QAction action : actions) {
            if (scope != null && scope.isClosed()) return false;
            try (var frame = ExecutionContext.rebind(this, this)) {
                action.play(this);
            } catch (RuntimeException exception) {
                reportActionError(action.getClass().getSimpleName(), exception);
            }
        }
        return scope == null || !scope.isClosed();
    }

    private void reportActionError(String action, RuntimeException exception) {
        trace.add("error", action + ": " + exception.getMessage());
        plugin.addRuntimeError(new FriendlyError("Event: " + id, "Failed to execute " + action,
                exception.getMessage(), "").addStacktrace(exception.getStackTrace()));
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
        if (isIncident()) return incidentCenter.clone();
        return plugin.getNamedLocationRegistry().get(NamedLocation.eventId(id, "center"))
                .map(NamedLocation::toBukkitLocation)
                .orElseGet(() -> centerDefinition == null ? centerLocation : centerDefinition.get(centerLocation));
    }

    public void setCenterLocation(Location centerLocation) {
        this.centerLocation = centerLocation;
    }

    public boolean acceptsSignalFrom(QPlayer player) {
        Location center = getCenterLocation();
        return player != null && player.isDataLoaded() && !player.isClosed()
                && center.getWorld().equals(player.getPlayer().getWorld())
                && inRange(player.getPlayer(), center, range);
    }

    public boolean acceptsParticipant(QPlayer player) {
        return !isIncident() || acceptsSignalFrom(player);
    }

    public void participate(@NotNull QPlayer player, int amount) {
        participate(player, amount, null);
    }

    /** @param signal what the character did, null for a task of the event */
    public void participate(@NotNull QPlayer player, int amount, EventParticipationProfile.Signal signal) {
        if (state != EventState.ACTIVE || player.isClosed() || !player.isDataLoaded()
                || !acceptsParticipant(player)) return;
        int total = eventParticipation.merge(player.getCharacterId(), amount, Integer::sum);
        EventVisit visit = visits.get(player.getCharacterId());
        if (visit != null) visit.count(signal);
        trace.add("credit", player.getName() + " received " + amount + " participation (" + total + " total)");
    }

    public int getParticipation(UUID character) {
        return eventParticipation.getOrDefault(character, 0);
    }

    public int getEventParticipation(@NotNull QPlayer player) {
        return eventParticipation.getOrDefault(player.getCharacterId(), 0);
    }

    /** @return the characters who were in range at any time of the current run */
    public Set<UUID> getPresentInRun() {
        return Set.copyOf(visits.keySet());
    }

    /** @return what everyone did who was in range at any time of the current run, by character */
    public Map<UUID, EventVisit> getVisits() {
        return java.util.Collections.unmodifiableMap(visits);
    }

    /** @return the characters who contributed to the current run, also those who are offline by now */
    public Set<UUID> getContributors() {
        return Set.copyOf(eventParticipation.keySet());
    }

    /** @return the participation of {@link #getContributors} */
    Map<UUID, Integer> getContributions() {
        return Map.copyOf(eventParticipation);
    }

    public Map<QPlayer, Integer> getParticipants() {
        Map<QPlayer, Integer> onlineParticipants = new LinkedHashMap<>();
        eventParticipation.forEach((characterId, score) -> {
            QPlayer player = databaseManager.getLoadedCharacter(characterId);
            if (player != null) onlineParticipants.put(player, score);
        });
        return onlineParticipants;
    }

    /** Whether its saved state is known. */
    boolean isReady() {
        return ready;
    }

    public long getTimeLastCompleted() {
        return timeLastCompleted;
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
        var macros = QuestsXL.get().getMacroRegistry();
        MacroProcessor.process(cfg, macros);
        de.erethon.questsxl.content.QxlDocuments.prepare(cfg, macros.getTemplates());
        participationProfile = plugin.getEventManager().participationProfile(cfg.getString("participationProfile"));
        ConfigurationSection locationSection = cfg.getConfigurationSection("startLocation");

        // Load displayName
        if (cfg.contains("displayName")) {
            displayName = QTranslatable.fromString(cfg.getString("displayName"));
        }

        author = cfg.getString("author");
        if (author != null && author.isBlank()) author = null;
        purpose = EventSelector.Purpose.byName(cfg.getString("purpose"));
        cooldown = cfg.getInt("cooldown", 0);
        timeoutSeconds = cfg.getInt("timeoutSeconds", 0);
        range = cfg.getInt("range", 32);
        canActivateRange = cfg.getInt("canActivateRange", range);
        autoStart = cfg.getBoolean("autoStart", true);
        if (!isIncident()) {
            if (locationSection == null) {
                throw new RuntimeException("Event " + id + " is missing startLocation.");
            }
            World defaultWorld = Bukkit.getWorld("Erethon");
            if (defaultWorld == null) {
                throw new RuntimeException("The default event world Erethon is not loaded.");
            }
            centerDefinition = new QLocation(locationSection);
            centerLocation = centerDefinition.get(new Location(defaultWorld, 0, 0, 0));
        }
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

        rewards.load(this, cfg, source);
        if (cfg.contains("onFinish")) finishActions.addAll((Collection<? extends QAction>) QConfigLoader.load(this, "onFinish", cfg, QRegistries.ACTIONS, source));
        if (cfg.contains("onFail")) failActions.addAll((Collection<? extends QAction>) QConfigLoader.load(this, "onFail", cfg, QRegistries.ACTIONS, source));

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
                throw new IllegalArgumentException("Failed to load stage " + id + " in event " + this.id, e);
            }
            stages.add(stage);
        }

        if (stages.isEmpty()) throw new IllegalArgumentException("Event " + id + " must have at least one stage.");

        // Set default state before the manager reads the persisted outcome.
        state = EventState.NOT_STARTED;
        timeLastCompleted = 0;
        currentStage = null;

        isValid = true;
        if (isIncident()) return;
        Location resolvedCenter = getCenterLocation();
        QuestsXL.debug(() -> "Loaded event " + id + " with " + stages.size() + " stages at " + resolvedCenter.getWorld().getName() + " / " + resolvedCenter.getX() + " / " + resolvedCenter.getY() + " / " + resolvedCenter.getZ());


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
        return getCenterLocation();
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
        for (Map.Entry<QPlayer, Integer> entry : getParticipants().entrySet()) {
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

    /** Community author credited for this event, or null for team-written content. */
    public String author() {
        return author;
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
        return getCenterLocation();
    }
}
