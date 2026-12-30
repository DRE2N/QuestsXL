package de.erethon.questsxl.livingworld.explorables;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.common.QComponent;
import de.erethon.questsxl.common.script.ExecutionContext;
import de.erethon.questsxl.common.script.QLineConfig;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.script.QTranslatableConfig;
import de.erethon.questsxl.component.condition.QCondition;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.livingworld.Explorable;
import de.erethon.questsxl.livingworld.ExplorationSet;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
* Represents a point of interest in the world that can be discovered by players.
* Points of interest can have actions and conditions attached to them that are run
* when a player discovers the POI.
 */
public class PointOfInterest implements QComponent, Explorable {

    private String id;
    private QTranslatable displayName;
    private QTranslatable flavourText;
    private ExplorationSet set;
    private Location location;
    private double radius = 3;

    private Map<Integer, List<QAction>> rewardActions = new HashMap<>();
    private final Set<QCondition> conditions = new LinkedHashSet<>();

    public PointOfInterest() {
        // Default constructor for QLineConfig parsing
    }

    public PointOfInterest(String id, Location location, double radius) {
        this.id = id;
        this.location = location;
        this.displayName = QTranslatable.fromString("<missing translation>");
        this.flavourText = QTranslatable.fromString("<missing translation>");
        this.radius = radius;
    }

    /**
     * Attempts to discover the POI for the given player.
     * Checks if the player is close enough to the POI and if all conditions are met.
     * @param player The player attempting to discover the POI
     * @return true if the player discovered the POI
     */
    public boolean attemptDiscovery(QPlayer player) {
        if (!isInRange(player.getLocation())) { // Just in case its forgotten elsewhere
            return false;
        }
        try (var frame = ExecutionContext.frame(player, this)) {
            for (QCondition condition : conditions) {
                if (!condition.check(player)) {
                    return false;
                }
            }
        }
        if (set == null || !player.getExplorer().completeExplorable(set, this, System.currentTimeMillis())) {
            return false;
        }
        player.getPlayer().playSound(location, Sound.ENTITY_PLAYER_LEVELUP, 0.66f, 2);
        for (List<QAction> actions : rewardActions.values()) {
            for (QAction action : actions) {
                action.play(player);
            }
        }
        return true;
    }

    public boolean isInRange(Location player) {
        return player.getWorld() == location.getWorld() && player.distance(location) <= radius;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public QTranslatable displayName() {
        return displayName.orId(id);
    }

    @Override
    public QTranslatable description() {
        return flavourText.isMissing() ? null : flavourText;
    }

    @Override
    public Location location() {
        return location;
    }

    public void setSet(ExplorationSet set) {
        this.set = set;
    }

    public void setDisplayName(QTranslatable displayName) {
        this.displayName = displayName;
    }

    public void setFlavourText(QTranslatable flavourText) {
        this.flavourText = flavourText;
    }

    public QTranslatable getFlavourText() {
        return flavourText;
    }

    public static PointOfInterest fromQLineConfig(QLineConfig section) {
        return fromQLineConfig(section, id -> QuestsXL.get().getExploration().getSet(id));
    }

    public static PointOfInterest fromQLineConfig(QLineConfig section, Function<String, ExplorationSet> setResolver) {
        try {
            PointOfInterest poi = new PointOfInterest();
            poi.id = section.getName();
            poi.set = setResolver.apply(section.getString("parentSet"));
            if (poi.set == null) {
                throw new IllegalArgumentException("Parent set not found");
            }
            poi.displayName = QTranslatableConfig.fromQLine(section, "displayName", "qxl.poi." + poi.id + ".displayName", "<missing translation>");
            poi.flavourText = QTranslatableConfig.fromQLine(section, "flavourText", "qxl.poi." + poi.id + ".flavourText", "<missing translation>");
            double x = section.getDouble("location.x");
            double y = section.getDouble("location.y");
            double z = section.getDouble("location.z");
            World world = Bukkit.getWorld(section.getString("location.world", "Erethon"));
            poi.location = new Location(world, x, y, z);
            poi.radius = section.getDouble("radius", 3);
            return poi;
        } catch (Exception e) {
            FriendlyError error = new FriendlyError("POI" + section.getName(), "Error while parsing from QLineConfig", e.getMessage(), "Check the configuration for errors");
            error.addStacktrace(e.getStackTrace());
            QuestsXL.get().addRuntimeError(error);
            return null;
        }
    }

    public QLineConfig toQLineConfig() {
        QLineConfig cfg = new QLineConfig();
        cfg.setName(id); // Set the ID as the name
        try {
            cfg.set("parentSet", set.id());
            QTranslatableConfig.toQLine(cfg, "displayName", displayName);
            QTranslatableConfig.toQLine(cfg, "flavourText", flavourText);
            cfg.set("location.x", location.getX());
            cfg.set("location.y", location.getY());
            cfg.set("location.z", location.getZ());
            cfg.set("location.world", location.getWorld().getName());
            cfg.set("radius", radius);
        } catch (Exception e) {
            FriendlyError error = new FriendlyError("POI" + id, "Error while saving to QLineConfig", e.getMessage(), "...");
            error.addStacktrace(e.getStackTrace());
            QuestsXL.get().addRuntimeError(error);
        }
        return cfg;
    }

    @Override
    public QComponent getParent() {
        return null;
    }

    @Override
    public void setParent(QComponent parent) {
        // We are the top-level component, so we don't need to set a parent.
    }
}
