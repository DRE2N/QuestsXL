package de.erethon.questsxl.livingworld.respawn;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.livingworld.Explorable;
import de.erethon.questsxl.livingworld.Exploration;
import de.erethon.questsxl.livingworld.ExplorationSet;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class RespawnPointManager {

    /** How close to the middle of an exploration set a new point has to be to join it, in blocks. */
    private static final double NEW_POINT_SET_RANGE = 100;

    QuestsXL plugin = QuestsXL.get();

    List<RespawnPoint> points = new ArrayList<>();

    /** The points only become places to discover with {@link #link()}, once the exploration sets are there. */
    public RespawnPointManager(File file) {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        for (String key : config.getKeys(false)) {
            RespawnPoint point = new RespawnPoint(key);
            point.load(config.getConfigurationSection(key));
            points.add(point);
        }
    }

    /** Puts every point into its exploration set, or next to the sets if it has none. */
    public void link() {
        Exploration exploration = plugin.getExploration();
        for (ExplorationSet set : exploration.getSets()) {
            set.entries().removeIf(RespawnPoint.class::isInstance);
        }
        for (Explorable explorable : exploration.getStandaloneExplorables()) {
            if (explorable instanceof RespawnPoint) exploration.removeStandaloneExplorable(explorable);
        }
        points.forEach(this::link);
    }

    private void link(RespawnPoint point) {
        if (!isExplorable(point)) return;
        ExplorationSet set = findSet(point.getSetId());
        if (set != null) {
            set.addExplorable(point);
            if (set.entries().contains(point)) return;
            plugin.getLogger().warning("Waypoint " + point.getId() + " is in no exploration set, because " + set.id() + " already has a place with this ID.");
        } else if (point.getSetId() != null) {
            plugin.getLogger().warning("Waypoint " + point.getId() + " is in no exploration set, because there is no set " + point.getSetId() + ".");
        }
        plugin.getExploration().addStandaloneExplorable(point);
    }

    private void unlink(RespawnPoint point) {
        for (ExplorationSet set : plugin.getExploration().getSets()) {
            if (set.entries().contains(point)) set.removeExplorable(point);
        }
        plugin.getExploration().removeStandaloneExplorable(point);
    }

    /** Moves a point to another set. Players keep it if they have found it. */
    public void assign(RespawnPoint point, ExplorationSet set) {
        unlink(point);
        point.setSetId(set.id());
        link(point);
        for (QPlayer player : plugin.getDatabaseManager().getPlayers()) {
            if (player.isDataLoaded()) player.getExplorer().moveToItsSet(point);
        }
        save();
    }

    private static boolean isExplorable(RespawnPoint point) {
        return point.getUnlockMode() == RespawnPointUnlockMode.NEAR || point.getUnlockMode() == RespawnPointUnlockMode.ACTION;
    }

    private @Nullable ExplorationSet findSet(@Nullable String id) {
        for (ExplorationSet set : plugin.getExploration().getSets()) {
            if (set.id().equalsIgnoreCase(id)) return set;
        }
        return null;
    }

    private @Nullable ExplorationSet findSetNearby(Location location) {
        ExplorationSet closest = plugin.getExploration().getClosestSet(location);
        return closest != null && closest.averageLocation().distance(location) <= NEW_POINT_SET_RANGE ? closest : null;
    }

    public void save() {
        YamlConfiguration configuration = new YamlConfiguration();
        for (RespawnPoint point : points) {
            configuration.set(String.valueOf(point.getId()), point.save());
        }
        try {
            configuration.save(QuestsXL.RESPAWNS);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /** Adds a new point. It joins the exploration set around it. */
    public void addRespawnPoint(RespawnPoint point) {
        points.add(point);
        if (isExplorable(point) && point.getSetId() == null) {
            ExplorationSet set = findSetNearby(point.location());
            if (set != null) point.setSetId(set.id());
        }
        link(point);
    }

    public void removeRespawnPoint(RespawnPoint point) {
        points.remove(point);
        unlink(point);
        plugin.getWaypointDisplays().remove(point);
    }

    public RespawnPoint getRespawnPoint(String id) {
        for (RespawnPoint point : points) {
            if (point.getId().equals(id)) {
                return point;
            }
        }
        return null;
    }

    public List<RespawnPoint> getRespawnPoints() {
        return new ArrayList<>(points);
    }

    /**
     * Gets the best respawn point for a player based on their death location.
     * Rules:
     * 1. If the last used respawn point has UseMode.LAST, use that
     * 2. Otherwise, use the nearest unlocked respawn point to the death location
     *
     * @param qPlayer        The player who died
     * @param deathLocation The location where the player died
     * @return The best respawn point, or null if no unlocked respawn points are available
     */
    public RespawnPoint getBestRespawnPoint(de.erethon.questsxl.player.QPlayer qPlayer, org.bukkit.Location deathLocation) {
        RespawnPoint lastUsed = qPlayer.getExplorer().getLastRespawnPoint();
        if (lastUsed != null && lastUsed.getUseMode() == UseMode.LAST &&
                qPlayer.getExplorer().isRespawnPointUnlocked(lastUsed) &&
                lastUsed.canRespawn(qPlayer)) {
            return lastUsed;
        }

        RespawnPoint nearestRespawnPoint = null;
        double nearestDistance = Double.MAX_VALUE;

        for (RespawnPoint respawnPoint : points) {
            if (!qPlayer.getExplorer().isRespawnPointUnlocked(respawnPoint) || !respawnPoint.canRespawn(qPlayer)) {
                continue;
            }
            if (deathLocation.getWorld() == null
                    || !deathLocation.getWorld().equals(respawnPoint.getLocation().getWorld())) continue;

            double distance = deathLocation.distance(respawnPoint.getLocation());
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearestRespawnPoint = respawnPoint;
            }
        }

        return nearestRespawnPoint;
    }
}
