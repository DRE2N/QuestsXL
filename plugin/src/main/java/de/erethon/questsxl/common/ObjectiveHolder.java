package de.erethon.questsxl.common;

import de.erethon.questsxl.component.objective.ActiveObjective;
import de.erethon.questsxl.component.objective.QObjective;
import org.bukkit.Location;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.ArrayList;
import java.util.function.Predicate;

/**
 * Represents an object that can hold objectives.
 */
public interface ObjectiveHolder {
    void addObjective(@NotNull ActiveObjective objective);
    boolean hasObjective(@NotNull QObjective objective);
    Set<ActiveObjective> getCurrentObjectives();
    void removeObjective(@NotNull ActiveObjective objective);
    void clearObjectives();
    void progress(@Nullable Completable completable);
    Location getLocation();
    String getName();
    String getUniqueId();


    default ActiveObjective findObjective(QObjective objective) {
        for (ActiveObjective activeObjective : getCurrentObjectives()) {
            if (activeObjective.getObjective().equals(objective)) {
                return activeObjective;
            }
        }
        return null;
    }

    default void removeObjectives(Predicate<ActiveObjective> predicate) {
        for (ActiveObjective objective : new ArrayList<>(getCurrentObjectives())) {
            if (predicate.test(objective)) {
                removeObjective(objective);
            }
        }
    }
}
