package de.erethon.questsxl.livingworld;

import de.erethon.questsxl.livingworld.explorables.LootChest;
import de.erethon.questsxl.livingworld.explorables.PointOfInterest;
import org.bukkit.Location;

import java.util.*;
import java.util.function.Consumer;

public class Exploration {

    private final Set<ExplorationSet> sets = new HashSet<>();
    private final Set<PointOfInterest> pointsOfInterest = new HashSet<>();
    private final Set<LootChest> lootChests = new HashSet<>();
    private final Set<Explorable> standaloneExplorables = new HashSet<>();

    /**
     * Clears all exploration data. Used for proper reload handling.
     */
    public void clearAll() {
        sets.clear();
        pointsOfInterest.clear();
        lootChests.clear();
        standaloneExplorables.clear();
    }

    /** Atomically replaces authored exploration definitions after a successful parse/link pass. */
    public void replaceContent(Collection<ExplorationSet> newSets,
                               Collection<PointOfInterest> newPointsOfInterest,
                               Collection<LootChest> newLootChests) {
        sets.clear();
        pointsOfInterest.clear();
        lootChests.clear();
        standaloneExplorables.clear();
        sets.addAll(newSets);
        pointsOfInterest.addAll(newPointsOfInterest);
        lootChests.addAll(newLootChests);
    }

    public void addSet(ExplorationSet set) {
        if (set != null) {
            sets.add(set);
        }
    }

    public void removeSet(ExplorationSet set) {
        if (set != null) {
            sets.remove(set);
        }
    }

    public Set<ExplorationSet> getSets() {
        return new HashSet<>(sets);
    }

    public void addPointOfInterest(PointOfInterest poi) {
        if (poi != null) {
            pointsOfInterest.add(poi);
        }
    }

    public void removePointOfInterest(PointOfInterest poi) {
        if (poi != null) {
            pointsOfInterest.remove(poi);
        }
    }

    public Set<PointOfInterest> getPointsOfInterest() {
        return new HashSet<>(pointsOfInterest);
    }

    public PointOfInterest getPointOfInterest(Location loc) {
        for (PointOfInterest poi : pointsOfInterest) {
            if (poi.location().getWorld() != loc.getWorld()) {
                continue;
            }
            if (poi.location().distanceSquared(loc) < 1) {
                return poi;
            }
        }
        return null;
    }

    public PointOfInterest getPointOfInterest(String id) {
        for (PointOfInterest poi : pointsOfInterest) {
            if (poi.id().equals(id)) {
                return poi;
            }
        }
        return null;
    }

    public void addLootChest(LootChest chest) {
        if (chest != null) {
            lootChests.add(chest);
        }
    }

    public void removeLootChest(LootChest chest) {
        if (chest != null) {
            lootChests.remove(chest);
        }
    }

    public Set<LootChest> getLootChests() {
        return new HashSet<>(lootChests);
    }

    public LootChest getLootChest(String id) {
        for (LootChest chest : lootChests) {
            if (chest.id().equals(id)) {
                return chest;
            }
        }
        return null;
    }

    public ExplorationSet getSet(String id) {
        for (ExplorationSet set : sets) {
            if (set.id().equals(id)) {
                return set;
            }
        }
        return null;
    }

    public ExplorationSet getClosestSet(Location location) {
        ExplorationSet closest = null;
        double distance = Double.MAX_VALUE;
        for (ExplorationSet set : sets) {
            Location avgLoc = set.averageLocation();
            if (avgLoc == null) continue; // Skip sets with no entries
            if (avgLoc.getWorld() != location.getWorld()) continue;
            double d = avgLoc.distanceSquared(location);
            if (d < distance) {
                distance = d;
                closest = set;
            }
        }
        return closest;
    }

    public Set<String> getPointOfInterestIDs() {
        Set<String> ids = new HashSet<>();
        for (PointOfInterest poi : pointsOfInterest) {
            ids.add(poi.id());
        }
        return ids;
    }

    public Set<String> getSetIDs() {
        Set<String> ids = new HashSet<>();
        for (ExplorationSet set : sets) {
            ids.add(set.id());
        }
        return ids;
    }

    public Set<String> getLootChestIDs() {
        Set<String> ids = new HashSet<>();
        for (LootChest chest : lootChests) {
            ids.add(chest.id());
        }
        return ids;
    }

    // New methods for standalone explorables (including respawn points that implement Explorable directly)
    public void addStandaloneExplorable(Explorable explorable) {
        if (explorable != null) {
            standaloneExplorables.add(explorable);
        }
    }

    public void removeStandaloneExplorable(Explorable explorable) {
        if (explorable != null) {
            standaloneExplorables.remove(explorable);
        }
    }

    public Set<Explorable> getStandaloneExplorables() {
        return new HashSet<>(standaloneExplorables);
    }

    public Explorable getStandaloneExplorable(String id) {
        for (Explorable explorable : standaloneExplorables) {
            if (explorable.id().equals(id)) {
                return explorable;
            }
        }
        return null;
    }

    /**
     * Gets all explorables (from sets and standalone) for proximity checks and content guide
     */
    public Set<Explorable> getAllExplorables() {
        Set<Explorable> allExplorables = new HashSet<>();

        // Add all explorables from sets
        for (ExplorationSet set : sets) {
            allExplorables.addAll(set.entries());
        }

        // Add standalone explorables
        allExplorables.addAll(standaloneExplorables);

        return allExplorables;
    }

    /** Everything that belongs to a set, without copying. The action must not add or remove places. */
    void forEachInSets(Consumer<Explorable> action) {
        for (ExplorationSet set : sets) {
            set.entries().forEach(action);
        }
    }

    /** Everything outside of the sets, without copying. The action must not add or remove places. */
    void forEachStandalone(Consumer<Explorable> action) {
        standaloneExplorables.forEach(action);
    }

    public ExplorationSet getSetContaining(Explorable explorable) {
        if (explorable == null) {
            return null;
        }
        for (ExplorationSet set : sets) {
            if (set.entries().contains(explorable)) {
                return set;
            }
        }
        return null;
    }
}
