package de.erethon.questsxl.component.objective;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.Completable;
import de.erethon.questsxl.common.ObjectiveHolder;
import de.erethon.questsxl.common.QStage;

import java.util.Objects;
import com.google.gson.JsonObject;
import de.erethon.questsxl.runtime.ComponentStateStore;
import de.erethon.questsxl.runtime.RuntimeScope;
import de.erethon.questsxl.runtime.RuntimeStateContext;
import de.erethon.questsxl.runtime.RuntimeStateSpec;
import java.util.UUID;

public class ActiveObjective {

    private final ObjectiveHolder holder;
    private final QObjective<?> objective;
    private final QStage stage;
    private final Completable completable;
    private boolean completed = false;
    private int progress = 0;
    private final ComponentStateStore stateStore = new ComponentStateStore();
    private final RuntimeScope runtimeScope = new RuntimeScope();
    private boolean active;
    private final UUID activationId;

    public ActiveObjective(ObjectiveHolder holder, Completable completable, QStage stage, QObjective<?> objective) {
        this(holder, completable, stage, objective, true);
    }

    private ActiveObjective(ObjectiveHolder holder, Completable completable, QStage stage, QObjective<?> objective, boolean start) {
        this(holder, completable, stage, objective, start, UUID.randomUUID());
    }

    private ActiveObjective(ObjectiveHolder holder, Completable completable, QStage stage, QObjective<?> objective,
                            boolean start, UUID activationId) {
        this.holder = holder;
        this.objective = objective;
        this.stage = stage;
        this.completable = completable;
        this.activationId = activationId;
        if (start) {
            start();
        }
    }

    public static ActiveObjective restoring(ObjectiveHolder holder, Completable completable, QStage stage, QObjective<?> objective) {
        return new ActiveObjective(holder, completable, stage, objective, false);
    }

    public static ActiveObjective restoring(ObjectiveHolder holder, Completable completable, QStage stage,
                                            QObjective<?> objective, UUID activationId) {
        return new ActiveObjective(holder, completable, stage, objective, false, activationId);
    }

    public void start() {
        if (active) return;
        active = true;
        initializeDeclaredState();
        objective.onStart(this);
    }

    public void resume(JsonObject persistedState) {
        if (active) return;
        stateStore.hydrate(persistedState);
        active = true;
        initializeDeclaredState();
        objective.onResume(this);
    }

    private void initializeDeclaredState() {
        objective.runtimeStateSpec().ifPresent(spec -> initialize(spec));
    }

    private <S> void initialize(RuntimeStateSpec<S> spec) {
        stateStore.state(objective, spec, new RuntimeStateContext(holder, runtimeScope));
    }

    public <S> S state(RuntimeStateSpec<S> spec) {
        return stateStore.state(objective, spec, new RuntimeStateContext(holder, runtimeScope));
    }

    public JsonObject serializeRuntimeState() {
        return stateStore.serializePersisted();
    }

    public RuntimeScope getRuntimeScope() {
        return runtimeScope;
    }

    public UUID getActivationId() {
        return activationId;
    }

    public String getComponentPath() {
        return (stage == null ? "global" : "stages." + stage.getId()) + "." + objective.componentPath();
    }

    public void stop() {
        if (!active) return;
        active = false;
        try {
            objective.onStop(this);
        } catch (RuntimeException exception) {
            QuestsXL.get().addRuntimeError(new de.erethon.questsxl.error.FriendlyError(getComponentPath(),
                    "Failed to stop objective", exception.getMessage(), "").addStacktrace(exception.getStackTrace()));
        } finally {
            runtimeScope.close();
            stateStore.clear();
        }
    }

    public void setCompleted(boolean completed) {
        this.completed = completed;
    }

    public ObjectiveHolder getHolder() {
        return holder;
    }

    public QObjective<?> getObjective() {
        return objective;
    }

    public boolean isRunning() {
        return active;
    }

    public boolean isCompleted() {
        return completed;
    }

    public QStage getStage() {
        return stage;
    }

    public Completable getCompletable() {
        return completable;
    }

    public void addProgress(int progress) {
        this.progress += progress;
    }

    public void removeProgress(int progress) {
        this.progress -= progress;
        if (this.progress < 0) {
            this.progress = 0;
        }
    }

    private Integer progressGoal;

    public void setProgressGoal(int goal) {
        if (goal < 1) throw new IllegalArgumentException("Objective goal must be positive.");
        progressGoal = goal;
    }

    public int getProgressGoal() {
        return progressGoal == null ? objective.getProgressGoal() : progressGoal;
    }

    public int getProgress() {
        return progress;
    }

    public void setProgress(int progress) {
        this.progress = progress;
    }

    public void saveToDatabase() {
        // Skip database operations for objectives without a stage (e.g., WorldInteraction objectives)
        if (stage == null || holder instanceof de.erethon.questsxl.livingworld.QEvent) {
            return;
        }
        var databaseManager = QuestsXL.get().getDatabaseManager();
        if (databaseManager != null) {
            databaseManager.saveObjectiveProgress(this);
        }
    }

    public void removeFromDatabase() {
        // Event run objectives are transient.
        if (stage == null || holder instanceof de.erethon.questsxl.livingworld.QEvent) {
            return;
        }
        var databaseManager = QuestsXL.get().getDatabaseManager();
        if (databaseManager != null) {
            databaseManager.removeObjectiveProgress(this);
        }
    }


    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ActiveObjective that = (ActiveObjective) o;
        return getHolder().getUniqueId().equals(that.getHolder().getUniqueId()) && objective.equals(that.objective);
    }

    @Override
    public int hashCode() {
        return Objects.hash(getHolder().getUniqueId(), objective);
    }

}
