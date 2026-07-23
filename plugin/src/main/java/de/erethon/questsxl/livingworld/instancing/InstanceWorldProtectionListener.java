package de.erethon.questsxl.livingworld.instancing;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.player.QPlayer;
import net.minecraft.core.BlockPos;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;

/**
 * Last-line protection against physical world mutations if a packet handler is
 * temporarily missing or being replaced during a reload.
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
        if (instance == null || !instance.containsPosition(pos)) return;

        event.setCancelled(true);
        InstancePacketHelper.sendBlockUpdate(event.getPlayer(), pos, instance.getEffectiveBlockState(pos));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onPlace(BlockPlaceEvent event) {
        InstancedArea instance = activeInstance(event.getPlayer());
        BlockPos pos = blockPosition(event.getBlockPlaced());
        if (instance == null || !instance.containsPosition(pos)) return;

        event.setCancelled(true);
        InstancePacketHelper.sendBlockUpdate(event.getPlayer(), pos, instance.getEffectiveBlockState(pos));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getClickedBlock() == null) return;
        InstancedArea instance = activeInstance(event.getPlayer());
        BlockPos pos = blockPosition(event.getClickedBlock());
        if (instance == null || !instance.containsPosition(pos)) return;

        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
        event.setCancelled(true);
        InstancePacketHelper.sendBlockUpdate(event.getPlayer(), pos, instance.getEffectiveBlockState(pos));
    }

    private InstancedArea activeInstance(Player player) {
        QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        return qPlayer == null ? null : manager.getActiveInstance(qPlayer);
    }

    private BlockPos blockPosition(Block block) {
        return new BlockPos(block.getX(), block.getY(), block.getZ());
    }
}
