package de.erethon.questsxl.component.objective.event;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.component.objective.ActiveObjective;
import de.erethon.questsxl.component.objective.QObjective;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.EventExecutor;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import de.erethon.questsxl.error.FriendlyError;

public class ObjectiveEventManager {

    private final QuestsXL plugin;
    private final Map<Class<? extends Event>, CentralizedListener<?>> centralListeners = new ConcurrentHashMap<>();
    private final Set<ActiveObjective> activeObjectives = new CopyOnWriteArraySet<>();

    public ObjectiveEventManager(QuestsXL plugin) {
        this.plugin = plugin;
    }

    /**
     * Activates an objective, registering its required event listener.
     *
     * @param objective The active objective instance.
     */
    public void register(ActiveObjective objective) {
        activeObjectives.add(objective);
        QObjective<?> qObjective = objective.getObjective();
        Class<? extends Event> eventType = qObjective.getEventType();
        if (eventType == null) {
            return; // Impossible objective or similar case
        }

        CentralizedListener<?> central = centralListeners.computeIfAbsent(eventType, key -> {
            CentralizedListener newCentralListener = new CentralizedListener<>();
            Bukkit.getPluginManager().registerEvent(
                    key,
                    newCentralListener,
                    org.bukkit.event.EventPriority.NORMAL,
                    newCentralListener,
                    plugin,
                    key == PlayerDeathEvent.class // A death that was prevented is none
            );
            return newCentralListener;
        });

        central.addHandler(objective);
    }

    /**
     * Deactivates an objective, unregistering its event listener.
     *
     * @param objective The active objective instance to remove.
     */
    public void unregister(ActiveObjective objective) {
        activeObjectives.remove(objective);
        QObjective<?> qObjective = objective.getObjective();
        Class<? extends Event> eventType = qObjective.getEventType();
        if (eventType == null) {
            objective.stop();
            return;
        }
        CentralizedListener<?> central = centralListeners.get(eventType);

        if (central != null) {
            central.removeHandler(objective);
            if (central.isEmpty()) {
                HandlerList.unregisterAll(central);
                centralListeners.remove(eventType);
            }
        }
        objective.stop();
    }
    /**
     * Unregisters all objectives and their associated event listeners.
     */
    public void unregisterAll() {
        activeObjectives.forEach(ActiveObjective::stop);
        activeObjectives.clear();
        centralListeners.values().forEach(HandlerList::unregisterAll);
        centralListeners.clear();
    }

    /**
     * A private, generic, centralized listener that dispatches a specific Event type
     * to multiple QObjectives.
     */
    @SuppressWarnings("unchecked")
    private static class CentralizedListener<T extends Event> implements Listener, EventExecutor {
        private final Set<ActiveObjective> handlers = new CopyOnWriteArraySet<>();
        private final Set<ObjectiveErrorKey> reportedErrors = ConcurrentHashMap.newKeySet();

        @Override
        public void execute(@NotNull Listener listener, @NotNull Event event) {
            T specificEvent = (T) event;

            for (ActiveObjective activeObjective : handlers) {
                if (!activeObjective.isRunning()) continue;
                if (activeObjective.getStage() != null && activeObjective.getHolder() instanceof QPlayer player
                        && (!player.isDataLoaded() || player.isClosed())) continue;
                QObjective<T> qObjective = (QObjective<T>) activeObjective.getObjective();
                try {
                    qObjective.check(activeObjective, specificEvent);
                } catch (Exception e) {
                    ObjectiveErrorKey errorKey = new ObjectiveErrorKey(
                            activeObjective.getComponentPath(),
                            qObjective.getClass().getName(),
                            event.getClass().getName(),
                            e.getClass().getName(),
                            e.getMessage());
                    if (!reportedErrors.add(errorKey)) {
                        continue;
                    }
                    FriendlyError error = new FriendlyError(activeObjective.getComponentPath(),
                            "Objective check failed for " + event.getEventName(),
                            e.getMessage(), "Objective: " + qObjective.getClass().getSimpleName());
                    error.addStacktrace(e.getStackTrace());
                    QuestsXL.get().addRuntimeError(error);
                }
            }
        }

        void addHandler(ActiveObjective objective) {
            handlers.add(objective);
        }

        void removeHandler(ActiveObjective objective) {
            handlers.remove(objective);
        }

        boolean isEmpty() {
            return handlers.isEmpty();
        }
    }

    private record ObjectiveErrorKey(String componentPath, String objectiveType, String eventType,
                                     String exceptionType, String message) {
    }
}
