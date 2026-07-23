package de.erethon.questsxl.listener;

import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Tracks blocks placed by players for the lifetime of the current server session.
 * This allows block-breaking objectives to reject blocks recycled by players.
 */
public class PlayerPlacedBlockTracker implements Listener {

    private final Set<BlockPosition> playerPlacedBlocks = new HashSet<>();

    public boolean isPlayerPlaced(Block block) {
        return playerPlacedBlocks.contains(BlockPosition.of(block));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        playerPlacedBlocks.add(BlockPosition.of(event.getBlockPlaced()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        playerPlacedBlocks.remove(BlockPosition.of(event.getBlock()));
    }

    private record BlockPosition(UUID worldId, int x, int y, int z) {

        private static BlockPosition of(Block block) {
            return new BlockPosition(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
        }
    }
}
