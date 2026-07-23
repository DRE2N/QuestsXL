package de.erethon.questsxl.component.objective;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import de.erethon.questsxl.common.Completable;
import de.erethon.questsxl.common.ObjectiveHolder;
import de.erethon.questsxl.common.QComponent;
import de.erethon.questsxl.common.QStage;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.component.condition.QCondition;
import de.erethon.questsxl.runtime.RuntimeStateCodec;
import de.erethon.questsxl.runtime.RuntimeStateSpec;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActiveObjectiveLifecycleTest {

    @Test
    void restoreHydratesStateBeforeResumeWithoutCallingFreshStart() {
        TestObjective objective = new TestObjective();
        TestHolder holder = new TestHolder();
        ActiveObjective restored = ActiveObjective.restoring(holder, null, null, objective);
        JsonObject state = new JsonObject();
        state.add("extension::extension-state", new JsonPrimitive(17));

        restored.resume(state);

        assertEquals(0, objective.starts);
        assertEquals(1, objective.resumes);
        assertEquals(17, objective.valueSeenOnResume);
    }

    @Test
    void holderRemovesMatchingObjectivesThroughLifecycleMethod() {
        TestHolder holder = new TestHolder();
        ActiveObjective first = ActiveObjective.restoring(holder, null, null, new TestObjective());
        ActiveObjective second = ActiveObjective.restoring(holder, null, null, new TestObjective());
        holder.addObjective(first);
        holder.addObjective(second);

        holder.removeObjectives(objective -> objective == first);

        assertEquals(Set.of(second), holder.getCurrentObjectives());
        assertTrue(holder.removed.contains(first));
    }

    @Test
    void stageIsNotCompleteWhenRequiredObjectiveIsMissing() {
        TestHolder holder = new TestHolder();
        TestObjective objective = new TestObjective();
        QStage stage = new QStage(null, 7);
        stage.getGoals().add(objective);

        assertFalse(stage.isCompleted(holder));

        ActiveObjective active = ActiveObjective.restoring(holder, null, stage, objective);
        holder.addObjective(active);
        assertFalse(stage.isCompleted(holder));

        active.setCompleted(true);
        assertTrue(stage.isCompleted(holder));
    }

    private static final class TestObjective implements QObjective<Event> {
        private final RuntimeStateSpec<State> state = RuntimeStateSpec.persisted("extension-state", ignored -> new State(),
                new RuntimeStateCodec<>() {
                    @Override public JsonElement encode(State value) { return new JsonPrimitive(value.value); }
                    @Override public State decode(JsonElement value) {
                        State state = new State();
                        state.value = value.getAsInt();
                        return state;
                    }
                });
        private int starts;
        private int resumes;
        private int valueSeenOnResume;

        @Override public Optional<RuntimeStateSpec<State>> runtimeStateSpec() { return Optional.of(state); }
        @Override public void onStart(ActiveObjective active) { starts++; }
        @Override public void onResume(ActiveObjective active) { resumes++; valueSeenOnResume = active.state(state).value; }
        @Override public Class<Event> getEventType() { return Event.class; }
        @Override public void check(ActiveObjective activeObjective, Event event) { }
        @Override public boolean isOptional() { return false; }
        @Override public boolean isFailed() { return false; }
        @Override public boolean isPersistent() { return false; }
        @Override public boolean isHidden() { return false; }
        @Override public Set<QAction> getCompleteActions() { return Set.of(); }
        @Override public Set<QAction> getFailActions() { return Set.of(); }
        @Override public Set<QAction> getConditionFailActions() { return Set.of(); }
        @Override public Set<QCondition> getConditions() { return Set.of(); }
        @Override public int getProgressGoal() { return 1; }
        @Override public void setGlobal(boolean global) { }
        @Override public boolean isGlobal() { return false; }
        @Override public QTranslatable getDisplayText(Player player) { return null; }
        @Override public QComponent getParent() { return null; }
        @Override public void setParent(QComponent parent) { }
        @Override public String id() { return "extension"; }
    }

    private static final class State { private int value; }

    private static final class TestHolder implements ObjectiveHolder {
        private final Set<ActiveObjective> objectives = new LinkedHashSet<>();
        private final Set<ActiveObjective> removed = new LinkedHashSet<>();
        @Override public void addObjective(ActiveObjective objective) { objectives.add(objective); }
        @Override public boolean hasObjective(QObjective objective) { return objectives.stream().anyMatch(a -> a.getObjective() == objective); }
        @Override public Set<ActiveObjective> getCurrentObjectives() { return objectives; }
        @Override public void removeObjective(ActiveObjective objective) { removed.add(objective); objectives.remove(objective); }
        @Override public void clearObjectives() { objectives.clear(); }
        @Override public void progress(Completable completable) { }
        @Override public Location getLocation() { return null; }
        @Override public String getName() { return "holder"; }
        @Override public String getUniqueId() { return "holder"; }
    }
}
