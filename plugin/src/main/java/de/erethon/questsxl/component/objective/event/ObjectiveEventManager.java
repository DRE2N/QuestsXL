package de.erethon.questsxl.component.objective.event;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.component.objective.ActiveObjective;
import de.erethon.questsxl.component.objective.QObjective;
import de.erethon.questsxl.event.CommandTriggerEvent;
import de.erethon.questsxl.event.QEventCompleteEvent;
import de.erethon.questsxl.event.QQuestCompleteEvent;
import de.erethon.questsxl.event.QRegionEnterEvent;
import de.erethon.questsxl.event.QRegionLeaveEvent;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.hecate.events.CombatModeEnterEvent;
import de.erethon.hephaestus.events.HJobCraftItemEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerEvent;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.EventExecutor;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import de.erethon.questsxl.error.FriendlyError;

public class ObjectiveEventManager {

    private final QuestsXL plugin;
    private final Map<Class<? extends Event>, CentralizedListener<?>> centralListeners = new ConcurrentHashMap<>();
    private final Set<ActiveObjective> activeObjectives = ConcurrentHashMap.newKeySet();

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
     * to multiple QObjectives. Objectives of players who have no part in the event are skipped.
     */
    @SuppressWarnings("unchecked")
    private static class CentralizedListener<T extends Event> implements Listener, EventExecutor {
        private final ObjectiveIndex handlers = new ObjectiveIndex();
        private final Set<ObjectiveErrorKey> reportedErrors = ConcurrentHashMap.newKeySet();

        @Override
        public void execute(@NotNull Listener listener, @NotNull Event event) {
            T specificEvent = (T) event;
            handlers.forEach(participants(event), activeObjective -> check(activeObjective, specificEvent));
        }

        private void check(ActiveObjective activeObjective, T event) {
            if (!activeObjective.isRunning()) return;
            if (activeObjective.getStage() != null && activeObjective.getHolder() instanceof QPlayer player
                    && (!player.isDataLoaded() || player.isClosed())) return;
            QObjective<T> qObjective = (QObjective<T>) activeObjective.getObjective();
            try {
                qObjective.check(activeObjective, event);
            } catch (Exception e) {
                ObjectiveErrorKey errorKey = new ObjectiveErrorKey(
                        activeObjective.getComponentPath(),
                        qObjective.getClass().getName(),
                        event.getClass().getName(),
                        e.getClass().getName(),
                        e.getMessage());
                if (!reportedErrors.add(errorKey)) {
                    return;
                }
                FriendlyError error = new FriendlyError(activeObjective.getComponentPath(),
                        "Objective check failed for " + event.getEventName(),
                        e, "Objective: " + qObjective.getClass().getSimpleName());
                QuestsXL.get().addRuntimeError(error);
            }
        }

        void addHandler(ActiveObjective objective) {
            handlers.add(owner(objective), objective);
        }

        void removeHandler(ActiveObjective objective) {
            handlers.remove(owner(objective), objective);
        }

        private static UUID owner(ActiveObjective objective) {
            return objective.getHolder() instanceof QPlayer player ? player.getUUID() : null;
        }

        boolean isEmpty() {
            return handlers.isEmpty();
        }
    }

    /**
     * The accounts of the players whose own objectives an event can count for. Events of other plugins that are no
     * {@link PlayerEvent} return null: they reach every objective, which then has to check the player itself.
     */
    private static Collection<UUID> participants(Event event) {
        return switch (event) {
            case PlayerDeathEvent death -> {
                Player killer = death.getEntity().getKiller();
                UUID victim = death.getEntity().getUniqueId();
                yield killer == null || killer == death.getEntity() ? List.of(victim) : List.of(victim, killer.getUniqueId());
            }
            case PlayerEvent player -> of(player.getPlayer());
            case BlockBreakEvent block -> of(block.getPlayer());
            case EntityBreedEvent breeding -> of(breeding.getBreeder());
            // Mobs take damage all the time, and only the one who is hit can have an objective for it
            case EntityDamageEvent damage -> of(damage.getEntity());
            case EntityPickupItemEvent pickup -> of(pickup.getEntity());
            case CraftItemEvent craft -> of(craft.getWhoClicked());
            case InventoryCloseEvent close -> of(close.getPlayer());
            case QRegionEnterEvent region -> of(region.getPlayer());
            case QRegionLeaveEvent region -> of(region.getPlayer());
            case QQuestCompleteEvent quest -> of(quest.getPlayer());
            case QEventCompleteEvent completed -> of(completed.getPlayer());
            case CommandTriggerEvent command -> of(command.getPlayer());
            case CombatModeEnterEvent combat -> of(combat.getPlayer());
            case HJobCraftItemEvent craft -> of(craft.getPlayer());
            default -> null;
        };
    }

    private static Collection<UUID> of(Entity player) {
        return player == null ? List.of() : List.of(player.getUniqueId());
    }

    private record ObjectiveErrorKey(String componentPath, String objectiveType, String eventType,
                                     String exceptionType, String message) {
    }
}
