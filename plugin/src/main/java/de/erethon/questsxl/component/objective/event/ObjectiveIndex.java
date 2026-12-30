package de.erethon.questsxl.component.objective.event;

import de.erethon.questsxl.component.objective.ActiveObjective;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Consumer;

/**
 * The active objectives of one event type, by the player who owns them. Events and world interactions own objectives
 * that every player can work on, those are shared. Safe to use from any thread, as chat events are asynchronous.
 */
final class ObjectiveIndex {

    private final Map<UUID, Set<ActiveObjective>> owned = new ConcurrentHashMap<>();
    private final Set<ActiveObjective> shared = new CopyOnWriteArraySet<>();

    /** @param owner the account of the player, null for a shared objective */
    void add(@Nullable UUID owner, ActiveObjective objective) {
        if (owner == null) {
            shared.add(objective);
            return;
        }
        owned.compute(owner, (key, objectives) -> {
            Set<ActiveObjective> result = objectives == null ? new CopyOnWriteArraySet<>() : objectives;
            result.add(objective);
            return result;
        });
    }

    void remove(@Nullable UUID owner, ActiveObjective objective) {
        if (owner == null) {
            shared.remove(objective);
            return;
        }
        owned.computeIfPresent(owner, (key, objectives) -> {
            objectives.remove(objective);
            return objectives.isEmpty() ? null : objectives;
        });
    }

    boolean isEmpty() {
        return owned.isEmpty() && shared.isEmpty();
    }

    /**
     * Visits the shared objectives and those of the given players. The action may add and remove objectives.
     *
     * @param players accounts that take part in the event, null to visit the objectives of all players
     */
    void forEach(@Nullable Collection<UUID> players, Consumer<ActiveObjective> action) {
        shared.forEach(action);
        if (players == null) {
            owned.values().forEach(objectives -> objectives.forEach(action));
            return;
        }
        for (UUID player : players) {
            Set<ActiveObjective> objectives = owned.get(player);
            if (objectives != null) objectives.forEach(action);
        }
    }
}
