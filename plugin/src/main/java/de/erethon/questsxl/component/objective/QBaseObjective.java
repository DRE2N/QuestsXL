package de.erethon.questsxl.component.objective;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.Quester;
import de.erethon.questsxl.common.script.QVariable;
import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.common.script.ExecutionContext;
import de.erethon.questsxl.common.ObjectiveHolder;
import de.erethon.questsxl.common.QComponent;
import de.erethon.questsxl.common.QStage;
import de.erethon.questsxl.common.script.QConfig;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.script.VariableProvider;
import de.erethon.questsxl.component.condition.QCondition;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.livingworld.EventParticipationProfile.Signal;
import de.erethon.questsxl.livingworld.interaction.WorldInteraction;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import de.erethon.questsxl.runtime.RuntimeStateSpec;

enum ActionScope {
    PLAYER,
    EVENT
}

public abstract class QBaseObjective<T extends Event> implements QObjective<T> {

    protected final QuestsXL plugin = QuestsXL.get();
    private QTranslatable displayText;
    private final Set<QAction> completeActions = new LinkedHashSet<>();
    private final Set<QAction> progressActions = new LinkedHashSet<>();
    private final Set<QCondition> conditions = new LinkedHashSet<>();
    private final Set<QAction> conditionFailActions = new LinkedHashSet<>();
    private final Set<QAction> failActions = new LinkedHashSet<>();
    private ActionScope completeScope = ActionScope.PLAYER;
    private ActionScope progressScope = ActionScope.PLAYER;
    private ActionScope conditionFailScope = ActionScope.PLAYER;
    private ActionScope failScope = ActionScope.PLAYER;
    private final Set<String> highlightedMobs = new HashSet<>();
    private final boolean failed = false;
    private boolean optional = false;
    private boolean persistent = false;
    private boolean isGlobal = false;
    private boolean isHidden = false;
    protected boolean shouldCancelEvent = false;

    private static final RuntimeStateSpec<ObjectiveRuntimeState> RUNTIME_STATE = RuntimeStateSpec.activation(
            "base-objective", ignored -> new ObjectiveRuntimeState());

    private QComponent parent;
    private String componentPath;

    protected int progressGoal = 1;

    /**
     * Checks for the conditions of this objective. If all conditions are met, the objective can be completed.
     *
     * @param holder the ObjectiveHolder to check the conditions for
     * @return true if the conditions are met
     */
    public boolean conditions(ObjectiveHolder holder, ObjectiveHolder instigator) {
        if (conditions.isEmpty()) {
            return true;
        }
        // Determine the quester for the ExecutionContext frame:
        // - For player-scoped checks (instigator is a player), use the player so player_* variables are available
        // - For event-scoped checks, use the event (with lastInstigator set if available)
        Quester frameQuester;
        if (instigator instanceof QPlayer qp) {
            // Use the player as frame quester so player_name etc. are available
            frameQuester = qp;
        } else if (holder instanceof Quester q) {
            frameQuester = q;
        } else {
            frameQuester = null;
        }
        try (var frame = frameQuester != null ? ExecutionContext.frame(frameQuester, this) : null) {
            for (QCondition condition : conditions) {
                if (holder instanceof QPlayer qPlayer) {
                    try {
                        if (!condition.check(qPlayer)) {
                            runtimeState(holder).variables.putAll(ExecutionContext.snapshotVariables());
                            condFail(qPlayer, instigator);
                            return false;
                        }
                        runtimeState(holder).variables.putAll(ExecutionContext.snapshotVariables());
                    } catch (Exception e) {
                        FriendlyError error = new FriendlyError("Condition check failed", "Condition check failed for " + qPlayer.getName(), e, "Condition: " + condition.getClass().getName());
                        error.addPlayer(qPlayer);
                        plugin.addRuntimeError(error);
                        return false;
                    }
                } else if (holder instanceof QEvent event) {
                    if (!condition.check(event)) {
                        runtimeState(holder).variables.putAll(ExecutionContext.snapshotVariables());
                        condFail(event, instigator);
                        return false;
                    }
                    runtimeState(holder).variables.putAll(ExecutionContext.snapshotVariables());
                }
            }
        }
        return true;
    }

    public boolean conditions(Player player) {
        QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        return conditions(qPlayer, qPlayer);
    }

    /**
     * Player-owned objectives must only receive events caused by their owner. Event and
     * world-interaction objectives intentionally remain shared and accept every player.
     */
    protected QPlayer getRelevantPlayer(ActiveObjective active, Player player) {
        QPlayer eventPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        if (eventPlayer == null || eventPlayer.isClosed() || !eventPlayer.isDataLoaded()) {
            return null;
        }
        if (active.getHolder() instanceof QPlayer owner && owner != eventPlayer) {
            return null;
        }
        return eventPlayer;
    }

    /**
     * Checks if the objective is completed. If the objective is completed, the objective is removed from the current
     * stage and the next stage is progressed to.
     *
     * @param active the ActiveObjective to check
     * @param objective the QObjective to check
     * @param instigator the ObjectiveHolder that instigated the completion, e.g., the player that completed the objective
     */
    protected void checkCompletion(ActiveObjective active, QObjective<T> objective, ObjectiveHolder instigator) {
        checkCompletion(active, objective, instigator, null, null);
    }

    protected void checkCompletion(ActiveObjective active, QObjective<T> objective, ObjectiveHolder instigator,
                                   Signal signal, java.util.UUID entity) {
        if (!active.isRunning() || (active.isCompleted() && !persistent)) return;
        if (active.getHolder() instanceof QPlayer owner && instigator instanceof QPlayer player && owner != player) return;
        if (active.getHolder() instanceof QEvent event && event.isIncident()
                && instigator != event && (!(instigator instanceof QPlayer player) || !event.acceptsParticipant(player))) {
            return;
        }
        if (active.getHolder() instanceof WorldInteraction interaction
                && instigator instanceof QPlayer player) {
            if (!interaction.canComplete(player)) {
                return;
            }
            if (interaction.isCompleted(player, active)) {
                return;
            }
            interaction.addProgress(player, active, 1);
            progress(active.getHolder(), instigator);
            QuestsXL.debug(() -> "Progress: " + interaction.getProgress(player, active) + " Goal: " + progressGoal + " Scope: " + progressScope);

            if (interaction.getProgress(player, active) >= progressGoal) {
                complete(active.getHolder(), objective, instigator);
            }
            return;
        }
        if (active.getHolder() instanceof QEvent event) {
            if (signal != null) {
                if (instigator != event && (!(instigator instanceof QPlayer player) || !event.acceptsSignalFrom(player))) return;
                if (!event.acceptSignal(active, signal, entity, instigator)) return;
            }
            event.setLastInstigator(instigator instanceof QPlayer player ? player : null);
            event.creditProgress(instigator);
        }
        active.addProgress(1);
        if (active.getHolder() instanceof QEvent event) {
            event.withObjectiveInstigator(instigator, () -> progress(active.getHolder(), instigator));
        } else {
            progress(active.getHolder(), instigator);
        }
        if (!active.isRunning()) return;
        QuestsXL.debug(() -> "Progress: " + active.getProgress() + " Goal: " + active.getProgressGoal() + " Scope: " + progressScope);

        // Save progress to database
        active.saveToDatabase();

        if (active.getProgress() >= active.getProgressGoal()) {
            complete(active.getHolder(), objective, instigator);
        }
    }

    /**
     * Checks if the objective is completed, using the holder (QEvent) as the instigator.
     * This is useful when non-player entities trigger objective progression (e.g., wolves killing villagers).
     *
     * @param active the ActiveObjective to check
     * @param objective the QObjective to check
     */
    protected void checkCompletion(ActiveObjective active, QObjective<T> objective) {
        checkCompletion(active, objective, active.getHolder());
    }

    /**
     * Completes an objective. Completing removes it from the current stage (if not persistent) and progresses
     * to the next stage (if available).
     * Objective completion will also execute success actions, if any.
     * @param holder the holder that completed the objective
     * @param obj the objective that was completed.
     */
    protected void complete(ObjectiveHolder holder, QObjective<T> obj, ObjectiveHolder instigator) {
        QuestsXL.debug(() -> "Checking for completion for " + holder.getName());
        Set<ActiveObjective> activeObjectives = holder.getCurrentObjectives();
        Set<ActiveObjective> toRemove = new HashSet<>();
        QStage stageToCheck = null;
        boolean matched = false;
        // Create a copy to avoid ConcurrentModificationException when checkCompleted modifies the set
        for (ActiveObjective activeObjective : new HashSet<>(activeObjectives)) {
            QuestsXL.debug(() -> "Active: Objective: " + activeObjective.getObjective().getClass().getName() + " Holder: " + activeObjective.getHolder().getName() + " | Objective: " + obj.getClass().getName() + " Holder: " + holder.getName());
            if (activeObjective.isRunning() && activeObjective.getObjective() == obj && activeObjective.getHolder() == holder) {
                if (holder instanceof WorldInteraction interaction && instigator instanceof QPlayer player) {
                    interaction.setCompleted(player, activeObjective);
                } else {
                    activeObjective.setCompleted(true);
                }
                matched = true;
                // Save completion status to database
                activeObjective.saveToDatabase();
                QuestsXL.debug(() -> "Completed " + obj.getClass().getName());
                if (activeObjective.getStage() != null) {
                    stageToCheck = activeObjective.getStage();
                }
                if (!persistent) {
                    toRemove.add(activeObjective);
                }
            }
        }
        if (!matched) return;
        for (ActiveObjective activeObjective : toRemove) {
            plugin.getObjectiveEventManager().unregister(activeObjective);
        }
        // Run onComplete actions first, then progress the stage so next stage's onStart fires after.
        if (completeScope == ActionScope.PLAYER) {
            runActions(completeActions, instigator, holder);
        } else if (completeScope == ActionScope.EVENT) {
            if (holder instanceof QEvent event) {
                event.withObjectiveInstigator(instigator, () -> runActions(completeActions, holder, holder));
            } else {
                runActions(completeActions, holder, holder);
            }
        }
        if (stageToCheck != null) {
            stageToCheck.checkCompleted(holder);
        } else if (holder instanceof WorldInteraction interaction && instigator instanceof QPlayer player) {
            interaction.progress(player);
        } else {
            holder.progress(null);
        }
    }

    public void progress(ObjectiveHolder holder, ObjectiveHolder instigator) {
        if (progressScope == ActionScope.PLAYER) {
            runActions(progressActions, instigator, holder);
        }
        else if (progressScope == ActionScope.EVENT) {
            runActions(progressActions, holder, holder);
        }
    }


    private void condFail(ObjectiveHolder holder, ObjectiveHolder instigator) {
        if (conditionFailScope == ActionScope.PLAYER) {
            runActions(conditionFailActions, instigator, holder);
        }
        else if (conditionFailScope == ActionScope.EVENT) {
            runActions(conditionFailActions, holder, holder);
        }
    }

    /**
     * @param holder the ObjectiveHolder to run the actions for
     * @param obj the QObjective that failed
     */
    public void fail(ObjectiveHolder holder, QObjective<T> obj, ObjectiveHolder instigator) {
        Set<ActiveObjective> activeObjectives = holder.getCurrentObjectives();
        Set<ActiveObjective> toRemove = new HashSet<>();
        for (ActiveObjective objective : activeObjectives) {
            if (objective.getObjective().equals(obj) && objective.getHolder().equals(holder)) {
                if (!persistent) {
                    toRemove.add(objective);
                }
            }
        }
        for (ActiveObjective objective : toRemove) {
            activeObjectives.remove(objective);
        }
        if (failScope == ActionScope.PLAYER) {
            runActions(failActions, instigator, holder);
        }
        else if (failScope == ActionScope.EVENT) {
            runActions(failActions, holder, holder);
        }
    }

    private void runActions(Set<QAction> actions, ObjectiveHolder instigator, ObjectiveHolder stateHolder) {
        Map<String, QVariable> conditionVariables = runtimeState(stateHolder).variables;
        for (QAction action : actions) {
            if (instigator instanceof QPlayer player) {
                try {
                    ExecutionContext.push(player, this);
                    // Publish cached condition variables first
                    if (!conditionVariables.isEmpty()) {
                        ExecutionContext.publishVariables(conditionVariables);
                    }
                    if (this instanceof VariableProvider provider) {
                        ExecutionContext.publishVariables(provider.provideVariables(player));
                    }
                    try {
                        action.play(player);
                    } finally {
                        ExecutionContext.pop();
                    }
                } catch (Exception e) {
                    FriendlyError error = new FriendlyError(instigator.getName(), "Failed to run action for " + player.getName(), e.getMessage(), "Action: " + action.getClass().getName());
                    error.addPlayer(player);
                    error.addStacktrace(e.getStackTrace());
                    QuestsXL.get().getErrors().add(error);
                }
            }
            else if (instigator instanceof QEvent event) {
                try {
                    ExecutionContext.push(event, this);
                    // Publish cached condition variables first
                    if (!conditionVariables.isEmpty()) {
                        ExecutionContext.publishVariables(conditionVariables);
                    }
                    if (this instanceof VariableProvider provider) {
                        ExecutionContext.publishVariables(provider.provideVariables(event));
                    }
                    try {
                        action.play(event);
                    } finally {
                        ExecutionContext.pop();
                    }
                } catch (Exception e) {
                    FriendlyError error = new FriendlyError(instigator.getName(), "Failed to run action for " + event.getName(), e.getMessage(), "Action: " + action.getClass().getName());
                    error.addStacktrace(e.getStackTrace());
                    QuestsXL.get().getErrors().add(error);
                }
            }
        }
    }

    private ObjectiveRuntimeState runtimeState(ObjectiveHolder holder) {
        ActiveObjective active = holder.findObjective(this);
        return active == null ? new ObjectiveRuntimeState() : active.state(RUNTIME_STATE);
    }

    /** Stores event-derived variables on this concrete activation. */
    protected final void setRuntimeVariables(ActiveObjective active, Map<String, QVariable> variables) {
        active.state(RUNTIME_STATE).variables.clear();
        active.state(RUNTIME_STATE).variables.putAll(variables);
    }

    private static final class ObjectiveRuntimeState {
        private final Map<String, QVariable> variables = new HashMap<>();
    }

    /**
     * @return if the objective has failed
     */
    @Override
    public boolean isFailed() {
        return failed;
    }

    /**
     * @return if the objective is optional. Optional objectives are not needed for stage completion.
     */
    @Override
    public boolean isOptional() {
        return optional;
    }

    /**
     * @return if the objective is persistent. Persistent objectives are not removed after completion.
     */
    @Override
    public boolean isPersistent() {
        return persistent;
    }

    /**
     * Sets whether the objective is persistent. Persistent objectives are not removed after completion.
     * @param persistent true if the objective should be persistent
     */
    public void setPersistent(boolean persistent) {
        this.persistent = persistent;
    }

    /**
     * @return a set of actions that are run when the objective is completed.
     */
    @Override
    public Set<QAction> getCompleteActions() {
        return completeActions;
    }

    /**
     * @return a set of actions that are run when the objective has failed.
     */
    @Override
    public Set<QAction> getFailActions() {
        return failActions;
    }

    /** Whether players have to click this NPC to make progress. */
    protected boolean wantsClickOn(org.bukkit.entity.Entity entity) {
        return false;
    }

    /** Whether a kind of objective decides about NPCs itself. Most do not, also those of other plugins. */
    private static final ClassValue<Boolean> CHOOSES_NPCS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                for (Class<?> current = type; current != null && current != QBaseObjective.class; current = current.getSuperclass()) {
                    for (java.lang.reflect.Method method : current.getDeclaredMethods()) {
                        if (method.getName().equals("wantsClickOn") || method.getName().equals("highlights")) return true;
                    }
                }
                return false;
            } catch (LinkageError unreadable) {
                return true; // Then it is asked for every NPC, as before
            }
        }
    };

    @Override
    public boolean canHighlight() {
        return !highlightedMobs.isEmpty() || CHOOSES_NPCS.get(getClass());
    }

    /** The other NPCs help to meet the conditions, so they are of no interest after that. */
    @Override
    public boolean highlights(org.bukkit.entity.Entity entity, boolean ready) {
        if (ready && wantsClickOn(entity)) return true;
        return (!ready || conditions.isEmpty()) && !highlightedMobs.isEmpty() && entity instanceof de.erethon.papyrus.entities.CustomMob mob
                && mob.getPapyrusId() != null && highlightedMobs.contains(mob.getPapyrusId().toLowerCase(java.util.Locale.ROOT));
    }

    @Override
    public QTranslatable guideName() {
        return displayText;
    }

    /**
     * @return the text that is displayed to the player.
     */
    @Override
    public QTranslatable getDisplayText(Player player) {
        if (displayText != null) {
            return displayText;
        }
        return getDefaultDisplayText(player);
    }

    /**
     * Generates the default display text for this objective type.
     * This should be overridden by specific objective implementations to provide
     * meaningful default text when no custom display text is configured.
     *
     * @return the default translatable display text for this objective
     */
    protected abstract QTranslatable getDefaultDisplayText(Player player);

    /**
     * @return a set of conditions that are checked. Conditions are checked per player.
     */
    public Set<QCondition> getConditions() {
        return conditions;
    }

    /**
     * @return a set of actions that are run when the conditions are not met.
     */
    @Override
    public Set<QAction> getConditionFailActions() {
        return conditionFailActions;
    }

    /**
     * @return if the objective is global, e.g. does not require a Quest or Event.
     */
    @Override
    public boolean isGlobal() {
        return isGlobal;
    }

    @Override
    public void setGlobal(boolean global) {
        isGlobal = global;
    }

    /**
     * @return if the objective is hidden from the player.
     */
    @Override
    public boolean isHidden() {
        return isHidden;
    }

    /**
     * @return the progress goal of the objective.
     */
    @Override
    public int getProgressGoal() {
        return progressGoal;
    }

    @Override
    public QComponent getParent() {
        return parent;
    }

    @Override
    public String id() {
        return this.getClass().getSimpleName();
    }

    @Override
    public void setParent(QComponent parent) {
        this.parent = parent;
    }

    @Override
    public String componentPath() {
        return componentPath == null ? id() : componentPath;
    }

    @Override
    public void setComponentPath(String path) {
        this.componentPath = path;
    }

    @Override
    public void load(QConfig cfg) {
        if (cfg.contains("display")) {
            displayText = QTranslatable.fromString(cfg.getString("display"));
        }
        if (cfg.contains("hidden")) {
            isHidden = cfg.getBoolean("hidden", false);
        }
        if (cfg.contains("highlight")) {
            for (String mob : cfg.getStringArray("highlight")) highlightedMobs.add(mob.trim().toLowerCase(java.util.Locale.ROOT));
        }
        if (cfg.contains("cancel")) {
            shouldCancelEvent = cfg.getBoolean("cancel");
        }
        if (cfg.contains("conditions")) {
            conditions.addAll(cfg.getConditions(this, "conditions"));
            QuestsXL.get().getLogger().fine("Loaded conditions for " + this.getClass().getSimpleName() + ": " + conditions.size());
        }
        if (cfg.contains("scopeProgress")) {
            progressScope = ActionScope.valueOf(cfg.getString("scopeProgress").toUpperCase());
        } else {
            QComponent topParent = findTopParent();
            if (topParent instanceof QEvent) {
                progressScope = ActionScope.EVENT;
            } else {
                progressScope = ActionScope.PLAYER;
            }
        }
        if (cfg.contains("onProgress")) {
            progressActions.addAll(cfg.getActions(this, "onProgress"));
            QuestsXL.get().getLogger().fine("Loaded progress actions for " + this.getClass().getSimpleName() + ": " + progressActions.size());
        }
        if (cfg.contains("scopeConditionFail")) {
            conditionFailScope = ActionScope.valueOf(cfg.getString("scopeConditionFail").toUpperCase());
        } else {
            if (findTopParent() instanceof QEvent) {
                conditionFailScope = ActionScope.EVENT;
            } else {
                conditionFailScope = ActionScope.PLAYER;
            }
        }
        if (cfg.contains("onConditionFail")) {
            conditionFailActions.addAll(cfg.getActions(this, "onConditionFail"));
        }
        if (cfg.contains("scopeFail")) {
            failScope = ActionScope.valueOf(cfg.getString("scopeFail").toUpperCase());
        } else {
            if (findTopParent() instanceof QEvent) {
                failScope = ActionScope.EVENT;
            } else {
                failScope = ActionScope.PLAYER;
            }
        }
        if (cfg.contains("onFail")) {
            failActions.addAll(cfg.getActions(this, "onFail"));
        }
        if (cfg.contains("scopeComplete")) {
            completeScope = ActionScope.valueOf(cfg.getString("scopeComplete").toUpperCase());
        } else {
            if (findTopParent() instanceof QEvent) {
                completeScope = ActionScope.EVENT;
            } else {
                completeScope = ActionScope.PLAYER;
            }
        }
        if (cfg.contains("onComplete")) {
            completeActions.addAll(cfg.getActions(this, "onComplete"));
        }
        if (cfg.contains("optional")) {
            optional = cfg.getBoolean("optional");
        }
        if (cfg.contains("persistent")) {
            persistent = cfg.getBoolean("persistent");
        }
        if (cfg.contains("global")) {
            isGlobal = cfg.getBoolean("global");
        }
        if (cfg.contains("goal")) {
            progressGoal = cfg.getInt("goal");
        }
    }

    @Override
    public void onStart(ObjectiveHolder player) {

    }
}
