package de.erethon.questsxl.livingworld.instancing;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.craftbukkit.CraftWorld;

import java.util.Collection;
import java.util.Map;

/**
 * Owns the physical-world side of virtual instance templates.
 *
 * <p>While a template is registered, its complete physical region is air. The template snapshot
 * remains the durable source of truth and is restored when the final template covering a position
 * is deleted.</p>
 */
final class InstancePhysicalWorld {

    private static final int UPDATE_FLAGS = Block.UPDATE_CLIENTS
            | Block.UPDATE_KNOWN_SHAPE
            | Block.UPDATE_SUPPRESS_DROPS
            | Block.UPDATE_SKIP_ON_PLACE
            | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;

    private InstancePhysicalWorld() {
    }

    static void clear(InstanceTemplate template) {
        requireMainThread();
        // These blocks have no snapshot, clearing them would destroy the shared world
        if (template.isEntitiesOnly()) return;
        ServerLevel level = level(template);
        if (level == null) {
            return;
        }

        BlockState air = Blocks.AIR.defaultBlockState();
        forEachPosition(template, pos -> {
            if (!level.getBlockState(pos).isAir() || level.getBlockEntity(pos) != null) {
                level.setBlock(pos, air, UPDATE_FLAGS);
            }
        });
    }

    static void restore(InstanceTemplate template, Collection<InstanceTemplate> remainingTemplates) {
        requireMainThread();
        if (template.isEntitiesOnly()) return;
        ServerLevel level = level(template);
        if (level == null) {
            return;
        }

        forEachPosition(template, pos -> {
            if (isCoveredByAnotherTemplate(template.getWorld(), pos, remainingTemplates)) {
                return;
            }
            BlockState state = template.getBlockState(pos);
            level.setBlock(pos, state == null ? Blocks.AIR.defaultBlockState() : state, UPDATE_FLAGS);
        });

        for (Map.Entry<BlockPos, CompoundTag> entry : template.getBaseBlockEntities().entrySet()) {
            BlockPos pos = entry.getKey();
            if (isCoveredByAnotherTemplate(template.getWorld(), pos, remainingTemplates)) {
                continue;
            }
            BlockState state = template.getBlockState(pos);
            BlockEntity blockEntity = BlockEntity.loadStatic(
                    pos, state, entry.getValue().copy(), level.registryAccess());
            if (blockEntity != null) {
                level.setBlockEntity(blockEntity);
            }
        }
    }

    static void overlaySnapshot(InstanceTemplate target, Collection<InstanceTemplate> existingTemplates) {
        for (InstanceTemplate existing : existingTemplates) {
            if (!sameWorld(target.getWorld(), existing.getWorld())) {
                continue;
            }
            existing.getBaseBlocks().forEach((pos, state) -> {
                if (target.containsPosition(pos)) {
                    target.getBaseBlocks().put(pos.immutable(), state);
                }
            });
            existing.getBaseBlockEntities().forEach((pos, nbt) -> {
                if (target.containsPosition(pos)) {
                    target.getBaseBlockEntities().put(pos.immutable(), nbt.copy());
                }
            });
        }
        target.invalidateBlockIndex();
    }

    static boolean contains(InstanceTemplate template, World world, BlockPos pos) {
        return sameWorld(template.getWorld(), world) && template.containsPosition(pos);
    }

    private static boolean isCoveredByAnotherTemplate(
            World world, BlockPos pos, Collection<InstanceTemplate> templates) {
        return templates.stream().anyMatch(template -> contains(template, world, pos));
    }

    private static ServerLevel level(InstanceTemplate template) {
        World world = template.getWorld();
        return world instanceof CraftWorld craftWorld ? craftWorld.getHandle() : null;
    }

    private static boolean sameWorld(World first, World second) {
        return first != null && first.equals(second);
    }

    private static void forEachPosition(InstanceTemplate template, java.util.function.Consumer<BlockPos> consumer) {
        for (int x = template.getMinBlockX(); x <= template.getMaxBlockX(); x++) {
            for (int y = template.getMinBlockY(); y <= template.getMaxBlockY(); y++) {
                for (int z = template.getMinBlockZ(); z <= template.getMaxBlockZ(); z++) {
                    consumer.accept(new BlockPos(x, y, z));
                }
            }
        }
    }

    private static void requireMainThread() {
        if (!Bukkit.isPrimaryThread()) {
            throw new IllegalStateException("Physical instance blocks may only be changed on the server thread");
        }
    }
}
