package de.erethon.questsxl.common.script;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.location.NamedLocation;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;

/**
 * @author Malfrador
 * Utility class for relative and DXL-Dungeon locations
 */
public class QLocation {

    private final QuestsXL plugin = QuestsXL.get();
    //private final DungeonsAPI dungeonsAPI = plugin.getDungeonsAPI();

    private String worldID;
    private String dungeonID;
    private String reference;
    private double x;
    private double y;
    private double z;
    private float yaw;
    private float pitch;
    private boolean hasRotation;
    private boolean isRelative = false;
    private double randomXZ = 0;
    private double randomY = 0;

    public QLocation(World world, double x, double y, double z) {
        this.worldID = world.getName();
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public QLocation(String worldID, double x, double y, double z) {
        this.worldID = worldID;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public QLocation(World world, double x, double y, double z, boolean isRelative) {
        this.worldID = world.getName();
        this.x = x;
        this.y = y;
        this.z = z;
        this.isRelative = isRelative;
    }

    public QLocation(String worldID, double x, double y, double z, boolean isRelative) {
        this.worldID = worldID;
        this.x = x;
        this.y = y;
        this.z = z;
        this.isRelative = isRelative;
    }

    public QLocation(boolean dungeon, String dungeonID, double x, double y, double z) {
        this.dungeonID = dungeonID;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public QLocation(boolean dungeon, String dungeonID, double x, double y, double z, boolean isRelative) {
        this.dungeonID = dungeonID;
        this.x = x;
        this.y = y;
        this.z = z;
        this.isRelative = isRelative;
    }

    public QLocation(QLineConfig section) {
        reference = section.getString("ref");
        registerReference(section.getName());
        worldID = section.contains("world") ? section.getString("world") : section.getString("w");
        if (section.contains("d")) {
            dungeonID = section.getString("d");
        }
        randomXZ = section.getDouble("randomxz", 0);
        randomY = section.getDouble("randomy", 0);
        hasRotation = section.contains("yaw") || section.contains("pitch");
        yaw = (float) section.getDouble("yaw", 0);
        pitch = (float) section.getDouble("pitch", 0);
        if (section.getString("x") == null || section.getString("y") == null || section.getString("z") == null) {
            if (reference != null && !reference.isBlank()) {
                return;
            }
            plugin.getErrors().add(new FriendlyError("QLocation", "Invalid location configuration", "Missing x, y, or z in configuration section.", "Section: " + section.getName()));
            return;
        }
        if (section.getString("x").contains("~")) {
            isRelative = true;
            x = Double.parseDouble(section.getString("x").replace("~", ""));
            y = Double.parseDouble(section.getString("y").replace("~", ""));
            z = Double.parseDouble(section.getString("z").replace("~", ""));
            return;
        }
        x = section.getDouble("x");
        y = section.getDouble("y");
        z = section.getDouble("z");
    }

    public QLocation(ConfigurationSection section) {
        if (section == null) {
            plugin.getErrors().add(new FriendlyError("QLocation", "Invalid location configuration", "Missing location configuration section.", "Section: null"));
            return;
        }
        reference = section.getString("ref");
        registerReference(section.getCurrentPath());
        worldID = section.contains("world") ? section.getString("world") : section.getString("w");
        if (section.contains("d")) {
            dungeonID = section.getString("d");
        }
        randomXZ = section.getDouble("randomxz", 0);
        randomY = section.getDouble("randomy", 0);
        hasRotation = section.contains("yaw") || section.contains("pitch");
        yaw = (float) section.getDouble("yaw", 0);
        pitch = (float) section.getDouble("pitch", 0);
        if (section.getString("x") == null || section.getString("y") == null || section.getString("z") == null) {
            if (reference != null && !reference.isBlank()) {
                return;
            }
            plugin.getErrors().add(new FriendlyError("QLocation", "Invalid location configuration", "Missing x, y, or z in configuration section.", "Section: " + section.getName()));
            return;
        }
        if (section.getString("x").contains("~")) {
            isRelative = true;
            x = Double.parseDouble(section.getString("x").replace("~", ""));
            y = Double.parseDouble(section.getString("y").replace("~", ""));
            z = Double.parseDouble(section.getString("z").replace("~", ""));
            return;
        }
        x = section.getDouble("x");
        y = section.getDouble("y");
        z = section.getDouble("z");
    }

    /**
     * @param location the Bukkit location
     * @return A Bukkit location, relative to the given location if the QLocation is relative
     */
    public Location get(Location location) {
        double x = this.x;
        double y = this.y;
        double z = this.z;
        if (randomXZ != 0 || randomY != 0) {
            x += Math.random() * randomXZ - randomXZ / 2;
            y += Math.random() * randomY - randomY / 2;
            z += Math.random() * randomXZ - randomXZ / 2;
        }
        Location referenceLocation = null;
        if (reference != null && !reference.isBlank()) {
            if (plugin == null || plugin.getNamedLocationRegistry() == null) {
                throw new IllegalStateException("Named location registry is unavailable while resolving '" + reference + "'.");
            }
            referenceLocation = plugin.getNamedLocationRegistry().resolve(reference).toBukkitLocation();
        }
        if (referenceLocation != null) {
            Location resolved = referenceLocation.add(x, y, z);
            if (worldID != null) {
                World override = Bukkit.getWorld(worldID);
                if (override == null) {
                    throw new IllegalStateException("QLocation references unloaded world '" + worldID + "'.");
                }
                resolved.setWorld(override);
            }
            if (hasRotation) {
                resolved.setYaw(yaw);
                resolved.setPitch(pitch);
            }
            return resolved;
        }
        if (isRelative) {
            if (location == null) {
                throw new IllegalArgumentException("Relative QLocation requires a base location.");
            }
            Location resolved = location.clone().add(x, y, z);
            if (hasRotation) {
                resolved.setYaw(yaw);
                resolved.setPitch(pitch);
            }
            return resolved;
        }
        World world;
        if (worldID == null) {
            if (location == null) {
                throw new IllegalArgumentException("QLocation without a world requires a base location.");
            }
            world = location.getWorld();
        } else {
            world = Bukkit.getWorld(worldID);
        }
        if (world == null) {
            throw new IllegalStateException("QLocation references an unloaded world.");
        }
        return new Location(world, x, y, z, yaw, pitch);
    }

    private void registerReference(String source) {
        if (reference == null || reference.isBlank() || plugin == null
                || plugin.getNamedLocationRegistry() == null) {
            return;
        }
        try {
            plugin.getNamedLocationRegistry().registerReference(reference);
        } catch (IllegalArgumentException exception) {
            plugin.getErrors().add(new FriendlyError("QLocation", "Invalid named location reference",
                    exception.getMessage(), "Section: " + source));
        }
    }

    /**
     * @param location the Bukkit location
     * @return true if the given location is equal to the QLocation. If the QLocation is a dungeon location, it will return true if the given location is in the same dungeon.
     */
    public boolean equals(Location location) {
        if (reference != null && !reference.isBlank()) {
            Location resolved = get(location);
            return resolved.getWorld() != null
                    && resolved.getWorld().equals(location.getWorld())
                    && resolved.getX() == location.getX()
                    && resolved.getY() == location.getY()
                    && resolved.getZ() == location.getZ();
        }
        if (location.getWorld().getName().equals(worldID) && location.getX() == x && location.getY() == y && location.getZ() == z) {
            return true;
        }
        // Wartet auf ein DXL Update
        /*Game game = dungeonsAPI.getGame(location.getWorld());
        if (location.getX() == x && location.getY() == y && location.getZ() == z && game != null && game.getDungeon().getName().equals(dungeonID)) {
            return true;
        }*/
        return false;
    }

    /**
     * @param location the Bukkit location
     * @return true if the given location shares the same world as the QLocation.
     */
    public boolean sameWorld(Location location) {
        if (reference != null && !reference.isBlank()) {
            Location resolved = get(location);
            return resolved.getWorld() != null && resolved.getWorld().equals(location.getWorld());
        }
        if (worldID == null) {
            return true; // If no world is specified, assume same world
        }
        return location.getWorld().getName().equals(worldID);
    }

    public double getX() {
        return x;
    }

    public double getX(Location location) {
        return get(location).getX();
    }

    public double getY() {
        return y;
    }

    public double getY(Location location) {
        return get(location).getY();
    }

    public double getZ() {
        return z;
    }

    public double getZ(Location location) {
        return get(location).getZ();
    }

    public String getWorldID() {
        return worldID;
    }

    public String getDungeonID() {
        return dungeonID;
    }

    public String getReference() {
        return reference;
    }

    /** Whether this is the same place for everyone, every time. */
    public boolean isFixed() {
        return !isRelative && randomXZ == 0 && randomY == 0;
    }

    public boolean isRelative() {
        return isRelative;
    }

    public void setX(double x) {
        this.x = x;
    }

    public void setY(double y) {
        this.y = y;
    }

    public void setZ(double z) {
        this.z = z;
    }

    public void setWorldID(String worldID) {
        this.worldID = worldID;
    }

    public void setDungeonID(String dungeonID) {
        this.dungeonID = dungeonID;
    }

    public void setRelative(boolean relative) {
        isRelative = relative;
    }

    public static QLocation fromBukkitLocation(Location location) {
        return new QLocation(location.getWorld(), location.getX(), location.getY(), location.getZ());
    }

    @Override
    public String toString() {
        return x + " / " + y + " / " + z;
    }
}
