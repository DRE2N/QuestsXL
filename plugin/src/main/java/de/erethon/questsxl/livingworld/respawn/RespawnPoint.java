package de.erethon.questsxl.livingworld.respawn;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.common.script.QTranslatableConfig;
import de.erethon.questsxl.livingworld.Explorable;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.quest.QQuest;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Slab;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

enum UseMode {
    NEAREST,
    LAST,
}

public class RespawnPoint implements Explorable {

    /** How far a point is above the feet of whoever created it. */
    private static final double ABOVE_FEET = 1.5;
    /** How far a point is above the ground if there are steps below it. */
    static final float MARKER_HEIGHT = 2.5f;
    /** How far players arrive from the middle of the stone. Its steps end at 1.7. */
    private static final double[] ARRIVAL_DISTANCES = {2.5, 3.5};
    private static final int[] ARRIVAL_TURNS = {0, 90, -90, 180};
    private static final int[] ARRIVAL_HEIGHTS = {0, 1, -1, 2, -2, 3, -3};

    QuestsXL plugin = QuestsXL.get();

    String id;
    Location location;
    QTranslatable displayName;
    QTranslatable description;
    /** In milliseconds, for each player. */
    int cooldown;
    RespawnPointUnlockMode respawnPointUnlockMode;
    UseMode useMode;
    String useQuest;
    /** The set may not exist yet when the point is loaded, or no longer. */
    private String setId;

    public RespawnPoint(String id) {
        this.id = id;
    }

    public RespawnPoint(String id, Location location) {
        this.id = id;
        Location l = location.clone();
        l.setPitch(0);
        l.setYaw(Math.round(l.getYaw() / 90) * 90); // The steps have four sides
        l.add(0, ABOVE_FEET, 0);
        this.location = l;
    }

    // Explorable interface implementation
    @Override
    public String id() {
        return id;
    }

    @Override
    public QTranslatable displayName() {
        return (displayName != null ? displayName : QTranslatable.fromString(id)).orId(id);
    }

    @Override
    public Location location() {
        return location != null ? location.clone() : null;
    }

    @Override
    public QTranslatable description() {
        return description;
    }

    /** A place next to the stone may have the same ID, but players have to find both. */
    @Override
    public String key() {
        return "respawnPoint:" + id;
    }

    @Override
    public boolean countsForProgress() {
        return respawnPointUnlockMode == RespawnPointUnlockMode.NEAR || respawnPointUnlockMode == RespawnPointUnlockMode.ACTION;
    }

    /**
     * Checks if this respawn point should be visible to a player based on its unlock mode
     */
    public boolean isVisibleTo(QPlayer qPlayer) {
        return switch (respawnPointUnlockMode) {
            case NEAR, ACTION -> true; // Always visible for proximity-based unlock modes
            case QUEST -> {
                if (useQuest != null) {
                    QQuest quest = plugin.getQuestManager().getByName(useQuest);
                    yield quest != null && qPlayer.hasQuest(quest);
                }
                yield false;
            }
            default -> true;
        };
    }

    /**
     * Checks if this respawn point is unlocked for a player
     */
    public boolean isUnlockedFor(QPlayer qPlayer) {
        return switch (respawnPointUnlockMode) {
            case NEAR, ACTION -> qPlayer.getExplorer().hasExplored(this);
            case QUEST -> {
                if (useQuest != null) {
                    QQuest quest = plugin.getQuestManager().getByName(useQuest);
                    yield quest != null && qPlayer.hasQuest(quest);
                }
                yield false;
            }
            default -> false;
        };
    }

    /** Only about the cooldown, see {@link #isUnlockedFor(QPlayer)}. */
    public boolean canRespawn(QPlayer qPlayer) {
        return cooldown <= 0 || qPlayer.getExplorer().getLastUse(this) + cooldown <= System.currentTimeMillis();
    }

    /**
     * Remembers that the player goes to this point.
     *
     * @return where they arrive
     */
    public Location use(QPlayer qPlayer) {
        qPlayer.getExplorer().rememberUse(this);
        return arrival();
    }

    /**
     * A free place next to the stone, in front of it if possible. Players look away from the stone. Loads the chunk.
     */
    public Location arrival() {
        World world = location.getWorld();
        double x = location.getBlockX() + 0.5, z = location.getBlockZ() + 0.5;
        int ground = (int) Math.floor(groundHeight());
        for (double distance : ARRIVAL_DISTANCES) {
            for (int turn : ARRIVAL_TURNS) {
                double angle = Math.toRadians(location.getYaw() + turn);
                double atX = x - Math.sin(angle) * distance, atZ = z + Math.cos(angle) * distance;
                for (int height : ARRIVAL_HEIGHTS) {
                    Block feet = world.getBlockAt((int) Math.floor(atX), ground + height, (int) Math.floor(atZ));
                    if (isFree(feet) && isFree(feet.getRelative(BlockFace.UP)) && !feet.getRelative(BlockFace.DOWN).isPassable()) {
                        double floor = feet.getRelative(BlockFace.DOWN).getBoundingBox().getMaxY();
                        return new Location(world, atX, floor, atZ, location.getYaw() + turn, 0);
                    }
                }
            }
        }
        return location();
    }

    private static boolean isFree(Block block) {
        return block.isPassable() && !block.isLiquid();
    }

    /** Where the stone stands. The map has steps of slabs at most points, which the stone covers. */
    double groundHeight() {
        double feet = location.getY() - ABOVE_FEET;
        Block below = location.getWorld().getBlockAt(location.getBlockX(), (int) Math.ceil(feet) - 1, location.getBlockZ());
        boolean steps = below.getBlockData() instanceof Slab middle && middle.getType() == Slab.Type.DOUBLE
                && below.getRelative(BlockFace.NORTH).getBlockData() instanceof Slab;
        return steps ? below.getY() : feet;
    }

    public String getId() {
        return id;
    }

    public Location getLocation() {
        return location;
    }

    public boolean isInRange(Location player, double range) {
        return location != null && location.getWorld() != null && location.getWorld() == player.getWorld()
                && location.distanceSquared(player) <= range * range;
    }

    public QTranslatable getDisplayName() {
        return displayName;
    }

    public UseMode getUseMode() {
        return useMode;
    }

    public String getUseQuest() {
        return useQuest;
    }

    public int getCooldown() {
        return cooldown;
    }

    /** The set this point should be in, null if none. */
    public @Nullable String getSetId() {
        return setId;
    }

    public RespawnPointUnlockMode getUnlockMode() {
        return respawnPointUnlockMode;
    }

    public void setDisplayName(QTranslatable displayName) {
        this.displayName = displayName;
    }

    public void setDescription(QTranslatable description) {
        this.description = description;
    }

    public QTranslatable getDescription() {
        return description;
    }

    public void setLocation(Location location) {
        this.location = location;
    }

    public void setUseMode(UseMode useMode) {
        this.useMode = useMode;
    }

    public void setUseQuest(String useQuest) {
        this.useQuest = useQuest;
    }

    public void setCooldown(int cooldown) {
        this.cooldown = cooldown;
    }

    /** Use {@link RespawnPointManager#assign} to move a point that is already in the world. */
    void setSetId(@Nullable String setId) {
        this.setId = setId;
    }


    public void setUnlockMode(RespawnPointUnlockMode respawnPointUnlockMode) {
        this.respawnPointUnlockMode = respawnPointUnlockMode;
    }

    public ConfigurationSection save() {
        YamlConfiguration configuration = new YamlConfiguration();
        configuration.set("location", location);
        QTranslatableConfig.toSection(configuration, "displayName", displayName);
        QTranslatableConfig.toSection(configuration, "description", description);
        configuration.set("cooldown", cooldown);
        configuration.set("unlockMode", respawnPointUnlockMode.name());
        if (useMode == null) {
            useMode = UseMode.NEAREST;
        }
        configuration.set("useMode", useMode.name());
        configuration.set("quest", useQuest);
        configuration.set("set", setId);
        return configuration;
    }

    public void load(ConfigurationSection section) {
        location = section.getLocation("location");
        displayName = QTranslatableConfig.fromSection(section, "displayName", "qxl.respawn." + id + ".displayName", id);
        description = QTranslatableConfig.fromSection(section, "description", "qxl.respawn." + id + ".description", null);
        cooldown = section.getInt("cooldown", 0);
        respawnPointUnlockMode = RespawnPointUnlockMode.valueOf(section.getString("unlockMode", "NEAR"));
        useMode = UseMode.valueOf(section.getString("useMode", "NEAREST"));
        useQuest = section.getString("quest", null);
        String set = section.getString("set", "").trim();
        setId = set.isEmpty() ? null : set;
    }
}
