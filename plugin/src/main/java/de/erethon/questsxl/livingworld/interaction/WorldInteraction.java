package de.erethon.questsxl.livingworld.interaction;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.Completable;
import de.erethon.questsxl.common.ObjectiveHolder;
import de.erethon.questsxl.common.QComponent;
import de.erethon.questsxl.common.script.QConfigLoader;
import de.erethon.questsxl.common.QRegistries;
import de.erethon.questsxl.component.objective.ActiveObjective;
import de.erethon.questsxl.component.objective.QBaseObjective;
import de.erethon.questsxl.component.objective.QObjective;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A world interaction is a location-based objective holder that activates when players are nearby.
 * Unlike GlobalObjectives which are added to every player, WorldInteractions only register their
 * objectives when at least one player is in range.
 *
 * Example use cases:
 * - Levers that activate cranes
 * - Buttons that open doors
 * - Pressure plates that trigger traps
 * - Interactive objects in the world
 */
public class WorldInteraction implements ObjectiveHolder, QComponent {

    private final QuestsXL plugin = QuestsXL.get();

    private String id;
    private Location location;
    private double activationRadius = 32.0; // Default radius
    private boolean repeatable = true; // Default is repeatable
    private String source = "unknown";

    private final Set<QObjective> objectives = new LinkedHashSet<>();
    private final Set<ActiveObjective> activeObjectives = ConcurrentHashMap.newKeySet();
    private final Set<QPlayer> playersInRange = ConcurrentHashMap.newKeySet();
    private final Set<UUID> completedCharacters = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Map<ActiveObjective, Integer>> progressByCharacter = new ConcurrentHashMap<>();
    private final Map<UUID, Set<ActiveObjective>> completedObjectivesByCharacter = new ConcurrentHashMap<>();

    private boolean isActive = false;
    private QComponent parent;

    public WorldInteraction(String id, Location location, double activationRadius) {
        this.id = id;
        this.location = location;
        this.activationRadius = activationRadius;
    }

    /**
     * Constructor for loading from config
     */
    public WorldInteraction(String id, ConfigurationSection section, String source) {
        this.id = id;
        this.source = source;
        load(section);
    }

    private void load(ConfigurationSection section) {
        // Load location
        String worldName = section.getString("world", "Erethon");
        if (worldName == null) {
            throw new IllegalArgumentException("World must be specified for interaction " + id);
        }
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            throw new IllegalArgumentException("World " + worldName + " not found for interaction " + id);
        }

        double x = section.getDouble("x", 0);
        double y = section.getDouble("y", 64);
        double z = section.getDouble("z", 0);
        this.location = new Location(world, x, y, z);

        // Load activation radius
        this.activationRadius = section.getDouble("radius", 32.0);

        // Load repeatable flag
        this.repeatable = section.getBoolean("repeatable", true);

        // Load objectives
        objectives.addAll((Collection<? extends QObjective>) QConfigLoader.load(
                this, "objectives", section, QRegistries.OBJECTIVES, source));

        // Make all objectives persistent and repeatable for WorldInteractions
        // Persistent objectives are not removed after completion, allowing them to be triggered repeatedly
        for (QObjective objective : objectives) {
            if (objective instanceof QBaseObjective<?> baseObjective) {
                baseObjective.setPersistent(true);
            }
        }

        QuestsXL.log("Loaded interaction '" + id + "' at " + location + " with " + objectives.size() + " objectives");
    }

    /**
     * Activates this interaction, registering all objectives with the event manager.
     * This should be called when the first player enters range.
     */
    public void activate() {
        if (isActive) {
            return;
        }

        isActive = true;

        // Create active objectives for this interaction
        for (QObjective objective : objectives) {
            ActiveObjective active = new ActiveObjective(this, null, null, objective);
            activeObjectives.add(active);
            plugin.getObjectiveEventManager().register(active);
        }

        QuestsXL.log("Activated interaction: " + id);
    }

    /**
     * Deactivates this interaction, unregistering all objectives.
     * This should be called when the last player leaves range.
     */
    public void deactivate() {
        if (!isActive) {
            return;
        }

        isActive = false;

        // Unregister and clear all active objectives
        for (ActiveObjective active : activeObjectives) {
            plugin.getObjectiveEventManager().unregister(active);
        }
        activeObjectives.clear();

        QuestsXL.log("Deactivated interaction: " + id);
    }

    /**
     * Called when a player enters the activation radius
     */
    public void onPlayerEnter(QPlayer player) {
        UUID characterId = plugin.getDatabaseManager().getCurrentCharacterId(player.getPlayer());
        if (characterId == null) {
            return;
        }
        // Check if the interaction is non-repeatable and already completed by this player
        if (!repeatable) {
            if (completedCharacters.contains(characterId)
                    || plugin.getDatabaseManager().hasCompletedInteraction(characterId, id)) {
                QuestsXL.log("Player " + player.getName() + " has already completed non-repeatable interaction: " + id);
                return;
            }
        }

        boolean wasEmpty = playersInRange.isEmpty();
        playersInRange.add(player);

        // Activate if this is the first player
        if (wasEmpty) {
            activate();
        }
    }

    /**
     * Called when a player leaves the activation radius
     */
    public void onPlayerLeave(QPlayer player) {
        playersInRange.remove(player);

        // Deactivate if no players remain
        if (playersInRange.isEmpty()) {
            deactivate();
        }
    }

    /**
     * Checks if a player is within activation radius
     */
    public boolean isPlayerInRange(QPlayer player) {
        Location playerLoc = player.getLocation();
        if (!playerLoc.getWorld().equals(location.getWorld())) {
            return false;
        }
        return playerLoc.distanceSquared(location) <= activationRadius * activationRadius;
    }

    // Getters

    public String getId() {
        return id;
    }

    public Location getLocation() {
        return location;
    }

    public double getActivationRadius() {
        return activationRadius;
    }

    public Set<QPlayer> getPlayersInRange() {
        return playersInRange;
    }

    public boolean isActive() {
        return isActive;
    }

    public Set<QObjective> getObjectives() {
        return objectives;
    }

    public boolean isRepeatable() {
        return repeatable;
    }

    public boolean canComplete(QPlayer player) {
        if (repeatable) {
            return true;
        }
        UUID characterId = plugin.getDatabaseManager().getCurrentCharacterId(player.getPlayer());
        return characterId != null && (!completedCharacters.contains(characterId)
                && !plugin.getDatabaseManager().hasCompletedInteraction(characterId, id));
    }

    public void addProgress(QPlayer player, ActiveObjective objective, int amount) {
        UUID characterId = plugin.getDatabaseManager().getCurrentCharacterId(player.getPlayer());
        if (characterId == null) {
            return;
        }
        progressByCharacter
                .computeIfAbsent(characterId, ignored -> new ConcurrentHashMap<>())
                .merge(objective, amount, Integer::sum);
    }

    public int getProgress(QPlayer player, ActiveObjective objective) {
        UUID characterId = plugin.getDatabaseManager().getCurrentCharacterId(player.getPlayer());
        if (characterId == null) {
            return 0;
        }
        return progressByCharacter.getOrDefault(characterId, Map.of()).getOrDefault(objective, 0);
    }

    public void setCompleted(QPlayer player, ActiveObjective objective) {
        if (repeatable) {
            return;
        }
        UUID characterId = plugin.getDatabaseManager().getCurrentCharacterId(player.getPlayer());
        if (characterId == null) {
            return;
        }
        completedObjectivesByCharacter
                .computeIfAbsent(characterId, ignored -> ConcurrentHashMap.newKeySet())
                .add(objective);
    }

    public boolean isCompleted(QPlayer player, ActiveObjective objective) {
        if (repeatable) {
            return false;
        }
        UUID characterId = plugin.getDatabaseManager().getCurrentCharacterId(player.getPlayer());
        if (characterId == null) {
            return false;
        }
        return completedObjectivesByCharacter.getOrDefault(characterId, Set.of()).contains(objective);
    }

    // ObjectiveHolder implementation

    @Override
    public void addObjective(@NotNull ActiveObjective objective) {
        activeObjectives.add(objective);
    }

    @Override
    public boolean hasObjective(@NotNull QObjective objective) {
        return objectives.contains(objective);
    }

    @Override
    public Set<ActiveObjective> getCurrentObjectives() {
        return activeObjectives;
    }

    @Override
    public void removeObjective(@NotNull ActiveObjective objective) {
        activeObjectives.remove(objective);
    }

    @Override
    public void clearObjectives() {
        for (ActiveObjective active : activeObjectives) {
            plugin.getObjectiveEventManager().unregister(active);
        }
        activeObjectives.clear();
    }

    @Override
    public void progress(@Nullable Completable completable) {
        // WorldInteractions don't have stages or progression
        // Objectives complete and can be repeated

        // However, if this interaction is non-repeatable, we need to check if all objectives
        // are completed and mark it as completed for all players in range
        if (!repeatable) {
            checkAndMarkCompletion();
        }
    }

    /**
     * Checks if all objectives are completed and marks the interaction as completed
     * for all players in range (for non-repeatable interactions only)
     */
    private void checkAndMarkCompletion() {
        for (QPlayer player : new HashSet<>(playersInRange)) {
            checkAndMarkCompletion(player);
        }
    }

    public void progress(QPlayer player) {
        if (!repeatable) {
            checkAndMarkCompletion(player);
        }
    }

    /**
     * Checks if all objectives are completed for one character and marks only that
     * character as completed.
     */
    private void checkAndMarkCompletion(QPlayer player) {
        UUID characterId = plugin.getDatabaseManager().getCurrentCharacterId(player.getPlayer());
        if (characterId == null || completedCharacters.contains(characterId)) {
            return;
        }

        Set<ActiveObjective> completedObjectives = completedObjectivesByCharacter.getOrDefault(characterId, Set.of());
        boolean allCompleted = true;
        for (ActiveObjective active : activeObjectives) {
            if (!completedObjectives.contains(active)) {
                allCompleted = false;
                break;
            }
        }

        if (allCompleted) {
            if (completedCharacters.add(characterId)) {
                plugin.getDatabaseManager().markInteractionCompleted(characterId, id);
                playersInRange.remove(player);
                progressByCharacter.remove(characterId);
                completedObjectivesByCharacter.remove(characterId);
                QuestsXL.log("Marked non-repeatable interaction " + id + " as completed for player " + player.getName());
            }
            if (playersInRange.isEmpty()) {
                deactivate();
            }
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
    public QComponent getParent() {
        return parent;
    }

    @Override
    public void setParent(QComponent parent) {
        this.parent = parent;
    }

    @Override
    public String id() {
        return id;
    }
}

