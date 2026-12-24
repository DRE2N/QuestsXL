package de.erethon.questsxl.livingworld.instancing;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.util.BoundingBox;

import java.util.HashMap;
import java.util.Map;

/**
 * Defines a region (world, pos1, pos2) with a "base" block snapshot.
 * Templates are the blueprints from which instances are created.
 */
public class InstanceTemplate {

    private final String id;
    private World world;
    private BoundingBox bounds;

    /**
     * Base block data stored by position.
     * Only non-air blocks are stored for efficiency.
     */
    private final Map<BlockPos, BlockState> baseBlocks = new HashMap<>();
    private final Map<Long, Map<BlockPos, BlockState>> baseBlocksByChunk = new HashMap<>();
    private int indexedBaseBlockCount = -1;

    /**
     * Block entities (chests, furnaces, etc.) stored by their position.
     * The CompoundTag contains the full NBT data for the block entity.
     */
    private final Map<BlockPos, CompoundTag> baseBlockEntities = new HashMap<>();

    /**
     * Whether this template is rentable via apartment signs/proximity.
     * Templates for quest regions should not be rentable.
     */
    private boolean rentable = false;
    /**
     * Instances only players and the mobs spawned for them. The blocks stay in the shared world and are neither
     * captured nor virtualised.
     */
    private boolean entitiesOnly = false;

    public InstanceTemplate(String id) {
        this.id = id;
    }

    public InstanceTemplate(String id, World world, BoundingBox bounds) {
        this.id = id;
        this.world = world;
        this.bounds = bounds;
    }

    /**
     * Captures the current world state within the bounds as the template's base state.
     * This should be called after the world region is set up as desired.
     */
    public void captureFromWorld() {
        if (world == null || bounds == null) {
            throw new IllegalStateException("World and bounds must be set before capturing");
        }

        baseBlocks.clear();
        baseBlockEntities.clear();
        invalidateBlockIndex();

        InstanceBlockCapture.captureRegion(world, bounds, baseBlocks, baseBlockEntities);
    }

    /**
     * Gets the block state at a specific position from the template.
     * Returns the cached block state if available, otherwise reads from world.
     * @param pos The block position
     * @return The block state, or null if not within template bounds
     */
    public BlockState getBlockState(BlockPos pos) {
        if (!containsPosition(pos)) {
            return null;
        }

        // First check if we have it cached
        BlockState cached = baseBlocks.get(pos);
        if (cached != null) {
            return cached;
        }

        // Air is intentionally omitted from the snapshot.
        return Blocks.AIR.defaultBlockState();
    }

    /**
     * Checks if this template replaces the block at a position. An entities-only template replaces none.
     */
    public boolean containsPosition(BlockPos pos) {
        return !entitiesOnly && isInArea(pos);
    }

    /**
     * Checks if a position is within this template's bounds, whether or not its blocks are instanced.
     * Use this for entity and player membership.
     */
    public boolean isInArea(BlockPos pos) {
        return bounds != null
                && pos.getX() >= getMinBlockX() && pos.getX() <= getMaxBlockX()
                && pos.getY() >= getMinBlockY() && pos.getY() <= getMaxBlockY()
                && pos.getZ() >= getMinBlockZ() && pos.getZ() <= getMaxBlockZ();
    }

    /**
     * Checks if a location is in this template's area, including the outermost blocks.
     */
    public boolean isInArea(Location location) {
        return world != null && world.equals(location.getWorld())
                && isInArea(new BlockPos(location.getBlockX(), location.getBlockY(), location.getBlockZ()));
    }

    /**
     * Gets all block positions that have cached states in this template.
     */
    public Iterable<BlockPos> getBlockPositions() {
        return baseBlocks.keySet();
    }

    // Getters and setters

    public String getId() {
        return id;
    }

    public World getWorld() {
        return world;
    }

    public void setWorld(World world) {
        this.world = world;
    }

    public BoundingBox getBounds() {
        return bounds;
    }

    public void setBounds(BoundingBox bounds) {
        this.bounds = bounds;
    }

    public Map<BlockPos, BlockState> getBaseBlocks() {
        return baseBlocks;
    }

    public Map<BlockPos, BlockState> getBaseBlocksInChunk(int chunkX, int chunkZ) {
        if (indexedBaseBlockCount != baseBlocks.size()) {
            baseBlocksByChunk.clear();
            baseBlocks.forEach((pos, state) -> baseBlocksByChunk
                    .computeIfAbsent(chunkKey(pos.getX() >> 4, pos.getZ() >> 4), ignored -> new HashMap<>())
                    .put(pos, state));
            indexedBaseBlockCount = baseBlocks.size();
        }
        return baseBlocksByChunk.getOrDefault(chunkKey(chunkX, chunkZ), Map.of());
    }

    public void invalidateBlockIndex() {
        indexedBaseBlockCount = -1;
        baseBlocksByChunk.clear();
    }

    private long chunkKey(int chunkX, int chunkZ) {
        return (chunkX & 0xffffffffL) | ((chunkZ & 0xffffffffL) << 32);
    }

    public Map<BlockPos, CompoundTag> getBaseBlockEntities() {
        return baseBlockEntities;
    }

    public boolean isEntitiesOnly() {
        return entitiesOnly;
    }

    public void setEntitiesOnly(boolean entitiesOnly) {
        this.entitiesOnly = entitiesOnly;
        if (entitiesOnly) {
            baseBlocks.clear();
            baseBlockEntities.clear();
            invalidateBlockIndex();
        }
    }

    public boolean isRentable() {
        return rentable;
    }

    public void setRentable(boolean rentable) {
        this.rentable = rentable;
    }

    /**
     * Gets the minimum block position of the template bounds.
     */
    public BlockPos getMinPos() {
        return new BlockPos(
            getMinBlockX(),
            getMinBlockY(),
            getMinBlockZ()
        );
    }

    /**
     * Gets the maximum block position of the template bounds.
     */
    public BlockPos getMaxPos() {
        return new BlockPos(
            getMaxBlockX(),
            getMaxBlockY(),
            getMaxBlockZ()
        );
    }

    public int getMinBlockX() { return (int) Math.floor(bounds.getMinX()); }
    public int getMinBlockY() { return (int) Math.floor(bounds.getMinY()); }
    public int getMinBlockZ() { return (int) Math.floor(bounds.getMinZ()); }
    public int getMaxBlockX() { return (int) Math.floor(bounds.getMaxX()); }
    public int getMaxBlockY() { return (int) Math.floor(bounds.getMaxY()); }
    public int getMaxBlockZ() { return (int) Math.floor(bounds.getMaxZ()); }
}
