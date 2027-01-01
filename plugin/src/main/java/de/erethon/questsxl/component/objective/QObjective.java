package de.erethon.questsxl.component.objective;

import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.common.QComponent;
import de.erethon.questsxl.common.ObjectiveHolder;
import de.erethon.questsxl.common.script.QLocation;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.component.condition.QCondition;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;

import java.util.Set;

public interface QObjective<T extends Event> extends QComponent {

    /**
     * Returns the specific Event class that this objective needs to listen to.
     * This is called once when the objective is activated and is necessary
     * to work around Java's type erasure.
     *
     * @return The class of the event.
     */
    Class<T> getEventType();

    /**
     * The core logic of the objective. This is called by the ObjectiveEventManager
     * when the relevant event occurs. The event parameter is strongly-typed, so
     * no casting is needed.
     *
     * @param activeObjective The specific instance of the objective being checked (contains player, progress, etc.).
     * @param event The Bukkit event that was triggered.
     */
    void check(ActiveObjective activeObjective, T event);

    boolean isOptional();
    boolean isFailed();
    boolean isPersistent();
    boolean isHidden();
    Set<QAction> getCompleteActions();
    Set<QAction> getFailActions();
    Set<QAction> getConditionFailActions();
    Set<QCondition> getConditions();
    int getProgressGoal();

    /** Where the content guide leads players who track this objective, null if it should not give a place away. */
    default QLocation guideLocation() {
        return null;
    }

    /** What the content guide calls the way to this objective, null for the name of the event. */
    default QTranslatable guideName() {
        return null;
    }

    /** Whether the content guide may lead to a mob of the event while this objective is open. */
    default boolean leadsTo(org.bukkit.entity.Entity entity) {
        return false;
    }

    /**
     * Whether an NPC is highlighted for players with this objective.
     *
     * @param ready whether the conditions of the objective are met
     */
    default boolean highlights(org.bukkit.entity.Entity entity, boolean ready) {
        return false;
    }

    /** False if {@link #highlights} is false for every entity, so that nobody has to look for one. */
    default boolean canHighlight() {
        return true;
    }

    void setGlobal(boolean global);
    boolean isGlobal();

    QTranslatable getDisplayText(Player player);

    default void onStart(ActiveObjective active) {
        onStart(active.getHolder());
    }

    /** Legacy hook retained for third-party components. New components should use the activation-aware hook. */
    @Deprecated
    default void onStart(ObjectiveHolder holder) {
    }

    /** Called only when persisted state has already been hydrated. */
    default void onResume(ActiveObjective active) {
    }

    default void onStop(ActiveObjective active) {}

}
