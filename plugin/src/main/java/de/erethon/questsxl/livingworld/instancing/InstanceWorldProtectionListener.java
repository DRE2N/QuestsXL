package de.erethon.questsxl.livingworld.instancing;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.player.QPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;

/**
 * Keeps registered template regions physically empty. Instance participants only
 * interact with the virtual block state supplied by the packet/interaction layer.
 */
public final class InstanceWorldProtectionListener implements Listener {

    private final QuestsXL plugin;
    private final InstanceManager manager;

    public InstanceWorldProtectionListener(QuestsXL plugin, InstanceManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onBreak(BlockBreakEvent event) {
        InstancedArea instance = activeInstance(event.getPlayer());
        BlockPos pos = blockPosition(event.getBlock());
        if (!isTemplatePosition(event.getBlock(), pos)) return;

        event.setCancelled(true);
        InstancePacketHelper.sendBlockUpdate(event.getPlayer(), pos,
                instance != null && instance.containsPosition(pos)
                        ? instance.getEffectiveBlockState(pos)
                        : Blocks.AIR.defaultBlockState());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onPlace(BlockPlaceEvent event) {
        InstancedArea instance = activeInstance(event.getPlayer());
        BlockPos pos = blockPosition(event.getBlockPlaced());
        if (!isTemplatePosition(event.getBlockPlaced(), pos)) return;

        event.setCancelled(true);
        InstancePacketHelper.sendBlockUpdate(event.getPlayer(), pos,
                instance != null && instance.containsPosition(pos)
                        ? instance.getEffectiveBlockState(pos)
                        : Blocks.AIR.defaultBlockState());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getClickedBlock() == null) return;
        InstancedArea instance = activeInstance(event.getPlayer());
        BlockPos pos = blockPosition(event.getClickedBlock());
        if (!isTemplatePosition(event.getClickedBlock(), pos)) return;

        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
        event.setCancelled(true);
        InstancePacketHelper.sendBlockUpdate(event.getPlayer(), pos,
                instance != null && instance.containsPosition(pos)
                        ? instance.getEffectiveBlockState(pos)
                        : Blocks.AIR.defaultBlockState());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        BlockPos pos = blockPosition(event.getToBlock());
        if (isTemplatePosition(event.getToBlock(), pos)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        Block destination = event.getBlockClicked().getRelative(event.getBlockFace());
        if (isTemplatePosition(destination, blockPosition(destination))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onForm(BlockFormEvent event) {
        cancelProtectedChange(event, event.getBlock());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onGrow(BlockGrowEvent event) {
        cancelProtectedChange(event, event.getBlock());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent event) {
        cancelProtectedChange(event, event.getBlock());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent event) {
        cancelProtectedChange(event, event.getBlock());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        BlockPos pos = blockPosition(event.getBlock());
        if (isTemplatePosition(event.getBlock(), pos)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPhysics(BlockPhysicsEvent event) {
        BlockPos pos = blockPosition(event.getBlock());
        if (isTemplatePosition(event.getBlock(), pos)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (movesIntoTemplate(event.getBlocks(), event.getDirection())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (movesIntoTemplate(event.getBlocks(), event.getDirection())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(block -> isTemplatePosition(block, blockPosition(block)));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> isTemplatePosition(block, blockPosition(block)));
    }

    private InstancedArea activeInstance(Player player) {
        QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        return qPlayer == null ? null : manager.getActiveInstance(qPlayer);
    }

    private BlockPos blockPosition(Block block) {
        return new BlockPos(block.getX(), block.getY(), block.getZ());
    }

    private boolean isTemplatePosition(Block block, BlockPos pos) {
        return manager.getTemplates().stream()
                .anyMatch(template -> InstancePhysicalWorld.contains(template, block.getWorld(), pos));
    }

    private boolean movesIntoTemplate(
            java.util.List<Block> blocks, org.bukkit.block.BlockFace direction) {
        return blocks.stream().anyMatch(block -> {
            Block destination = block.getRelative(direction);
            return isTemplatePosition(block, blockPosition(block))
                    || isTemplatePosition(destination, blockPosition(destination));
        });
    }

    private void cancelProtectedChange(org.bukkit.event.Cancellable event, Block block) {
        if (isTemplatePosition(block, blockPosition(block))) {
            event.setCancelled(true);
        }
    }
}
