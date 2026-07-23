package de.erethon.questsxl.livingworld.instancing;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.player.QPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundBlockChangedAckPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;

/** Main-thread simulation for player-driven changes to virtual instance blocks. */
public final class InstanceInteractionService {

    private final QuestsXL plugin;
    private final InstanceManager manager;

    public InstanceInteractionService(QuestsXL plugin, InstanceManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public void handleUse(InstancedArea instance, QPlayer qPlayer, ServerboundUseItemOnPacket packet) {
        Player player = qPlayer.getPlayer();
        if (!player.isOnline() || manager.getActiveInstance(qPlayer) != instance) return;

        BlockHitResult hit = packet.getHitResult();
        BlockPos clicked = hit.getBlockPos();
        BlockState clickedState = instance.getEffectiveBlockState(clicked);
        if (instance.containsPosition(clicked) && clickedState != null) {
            if (VirtualBlockEntityFactory.createForBlockState(clicked, clickedState) != null) {
                openContainer(instance, qPlayer, clicked);
                acknowledge(qPlayer, packet.getSequence());
                return;
            }
            if (toggleInteractiveState(instance, clicked, clickedState)) {
                acknowledge(qPlayer, packet.getSequence());
                return;
            }
        }

        placeBlock(instance, qPlayer, packet);
        acknowledge(qPlayer, packet.getSequence());
    }

    public void breakBlock(InstancedArea instance, QPlayer qPlayer, BlockPos pos, long elapsedMillis, int sequence) {
        Player player = qPlayer.getPlayer();
        if (!player.isOnline() || manager.getActiveInstance(qPlayer) != instance || !instance.containsPosition(pos)) return;
        BlockState state = instance.getEffectiveBlockState(pos);
        if (state == null || state.isAir()) {
            acknowledge(qPlayer, sequence);
            return;
        }

        ServerPlayer serverPlayer = ((CraftPlayer) player).getHandle();
        ServerLevel level = ((CraftWorld) player.getWorld()).getHandle();
        if (player.getGameMode() != GameMode.CREATIVE) {
            float progress = state.getDestroyProgress(serverPlayer, level, pos);
            if (progress <= 0.0F) {
                InstancePacketHelper.sendBlockUpdate(player, pos, state);
                acknowledge(qPlayer, sequence);
                return;
            }
            long expectedMillis = Math.max(50L, (long) Math.ceil(1.0F / progress) * 50L);
            if (elapsedMillis + 100L < expectedMillis) {
                InstancePacketHelper.sendBlockUpdate(player, pos, state);
                acknowledge(qPlayer, sequence);
                return;
            }
        }

        BlockPos lootPos = pairedLootPosition(state, pos);
        BlockState lootState = instance.containsPosition(lootPos) ? instance.getEffectiveBlockState(lootPos) : state;
        List<ItemStack> drops = player.getGameMode() == GameMode.CREATIVE
                ? List.of() : calculateDrops(serverPlayer, level, lootPos, lootState);
        VirtualBlockEntity blockEntity = instance.removeBlockEntity(pos);
        if (blockEntity != null && player.getGameMode() != GameMode.CREATIVE) {
            Inventory inventory = blockEntity.getOrCreateInventory();
            if (inventory != null) {
                for (ItemStack content : inventory.getContents()) {
                    if (content != null && !content.getType().isAir()) drops.add(content.clone());
                }
            }
        }

        instance.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        sendUpdate(instance, pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        removePairedHalf(instance, state, pos);

        Location center = new Location(player.getWorld(), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        for (ItemStack drop : drops) {
            manager.getDropService().spawnDrop(instance, center, drop,
                    new Vector((Math.random() - 0.5) * 0.1, 0.15, (Math.random() - 0.5) * 0.1));
        }
        if (player.getGameMode() == GameMode.SURVIVAL) {
            player.damageItemStack(EquipmentSlot.HAND, 1);
        }
        acknowledge(qPlayer, sequence);
    }

    private void placeBlock(InstancedArea instance, QPlayer qPlayer, ServerboundUseItemOnPacket packet) {
        ServerPlayer player = ((CraftPlayer) qPlayer.getPlayer()).getHandle();
        net.minecraft.world.item.ItemStack held = player.getItemInHand(packet.getHand());
        if (!(held.getItem() instanceof BlockItem blockItem)) return;

        BlockHitResult hit = packet.getHitResult();
        BlockPos clicked = hit.getBlockPos();
        BlockState clickedState = instance.getEffectiveBlockState(clicked);
        BlockPos target = clickedState != null && clickedState.canBeReplaced() ? clicked : clicked.relative(hit.getDirection());
        if (!instance.containsPosition(target)) return;

        VirtualPlacementContext context = new VirtualPlacementContext(player, packet.getHand(), held, hit, target,
                clicked.equals(target));
        BlockState placed = blockItem.getBlock().getStateForPlacement(context);
        if (placed == null) return;

        boolean mergingSlab = blockItem.getBlock() instanceof SlabBlock && clickedState != null
                && clickedState.getBlock() == blockItem.getBlock() && clickedState.hasProperty(BlockStateProperties.SLAB_TYPE)
                && clickedState.getValue(BlockStateProperties.SLAB_TYPE) != SlabType.DOUBLE;
        if (mergingSlab) {
            placed = clickedState.setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE)
                    .setValue(BlockStateProperties.WATERLOGGED, false);
            target = clicked;
        }

        BlockState replacedState = instance.getEffectiveBlockState(target);
        if (!mergingSlab && replacedState != null && !replacedState.canBeReplaced()) return;

        List<Placement> placements = collectPlacements(instance, target, placed);
        BlockPos finalTarget = target;
        if (placements.isEmpty() || placements.stream().anyMatch(p -> !instance.containsPosition(p.pos())
                || !instance.getEffectiveBlockState(p.pos()).canBeReplaced() && !p.pos().equals(finalTarget))) {
            return;
        }
        for (Placement placement : placements) {
            instance.setBlock(placement.pos(), placement.state());
            sendUpdate(instance, placement.pos(), placement.state());
        }
        if (qPlayer.getPlayer().getGameMode() != GameMode.CREATIVE) {
            held.shrink(1);
        }
    }

    private List<Placement> collectPlacements(InstancedArea instance, BlockPos pos, BlockState state) {
        List<Placement> placements = new ArrayList<>();
        placements.add(new Placement(pos, state));
        if (state.getBlock() instanceof DoorBlock || state.getBlock() instanceof DoublePlantBlock) {
            BlockPos upper = pos.above();
            if (!instance.containsPosition(upper) || !instance.getEffectiveBlockState(upper).canBeReplaced()) return List.of();
            placements.add(new Placement(upper, state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER)));
        } else if (state.getBlock() instanceof BedBlock && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            BlockPos head = pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING));
            if (!instance.containsPosition(head) || !instance.getEffectiveBlockState(head).canBeReplaced()) return List.of();
            placements.add(new Placement(head, state.setValue(BlockStateProperties.BED_PART, BedPart.HEAD)));
        }
        return placements;
    }

    private void removePairedHalf(InstancedArea instance, BlockState state, BlockPos pos) {
        BlockPos other = null;
        if ((state.getBlock() instanceof DoorBlock || state.getBlock() instanceof DoublePlantBlock)
                && state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            other = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos.above();
        } else if (state.getBlock() instanceof BedBlock && state.hasProperty(BlockStateProperties.BED_PART)) {
            Direction direction = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            other = state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD ? pos.relative(direction.getOpposite()) : pos.relative(direction);
        }
        if (other != null && instance.containsPosition(other)) {
            instance.setBlock(other, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            sendUpdate(instance, other, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
    }

    private BlockPos pairedLootPosition(BlockState state, BlockPos pos) {
        if ((state.getBlock() instanceof DoorBlock || state.getBlock() instanceof DoublePlantBlock)
                && state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            return pos.below();
        }
        if (state.getBlock() instanceof BedBlock && state.hasProperty(BlockStateProperties.BED_PART)
                && state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) {
            return pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite());
        }
        return pos;
    }

    private boolean toggleInteractiveState(InstancedArea instance, BlockPos pos, BlockState state) {
        if (state.hasProperty(BlockStateProperties.OPEN)) {
            BlockState changed = state.cycle(BlockStateProperties.OPEN);
            instance.setBlock(pos, changed);
            sendUpdate(instance, pos, changed);
            return true;
        }
        if (state.hasProperty(BlockStateProperties.POWERED)) {
            BlockState changed = state.cycle(BlockStateProperties.POWERED);
            instance.setBlock(pos, changed);
            sendUpdate(instance, pos, changed);
            return true;
        }
        return false;
    }

    private void openContainer(InstancedArea instance, QPlayer qPlayer, BlockPos pos) {
        VirtualBlockEntity entity = instance.getOrCreateBlockEntity(pos);
        if (entity != null && entity.getOrCreateInventory() != null) {
            qPlayer.getPlayer().openInventory(entity.getOrCreateInventory());
        }
    }

    private List<ItemStack> calculateDrops(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
        List<ItemStack> result = new ArrayList<>();
        net.minecraft.world.item.ItemStack tool = player.getMainHandItem();
        for (net.minecraft.world.item.ItemStack drop : Block.getDrops(state, level, pos, null, player, tool)) {
            result.add(CraftItemStack.asBukkitCopy(drop));
        }
        return result;
    }

    private void sendUpdate(InstancedArea instance, BlockPos pos, BlockState state) {
        for (QPlayer participant : instance.getParticipants()) {
            InstancePacketHelper.sendBlockUpdate(participant.getPlayer(), pos, state);
        }
    }

    private void acknowledge(QPlayer player, int sequence) {
        ((CraftPlayer) player.getPlayer()).getHandle().connection.send(new ClientboundBlockChangedAckPacket(sequence));
    }

    private record Placement(BlockPos pos, BlockState state) { }

    private static final class VirtualPlacementContext extends BlockPlaceContext {
        private final BlockPos target;
        private final boolean replacing;

        private VirtualPlacementContext(ServerPlayer player, InteractionHand hand, net.minecraft.world.item.ItemStack stack,
                                        BlockHitResult hit, BlockPos target, boolean replacing) {
            super(player, hand, stack, hit);
            this.target = target;
            this.replacing = replacing;
            this.replaceClicked = replacing;
        }

        @Override public BlockPos getClickedPos() { return target; }
        @Override public boolean canPlace() { return true; }
        @Override public boolean replacingClickedOnBlock() { return replacing; }
    }
}
