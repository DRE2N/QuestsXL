package de.erethon.questsxl.livingworld.instancing;

import de.erethon.papyrus.world.VirtualTerrainProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Exposes one instance's block overlay to Papyrus for mob physics, navigation, and line of sight.
 */
public final class InstanceVirtualTerrainProvider implements VirtualTerrainProvider {

    private final InstancedArea instance;

    InstanceVirtualTerrainProvider(InstancedArea instance) {
        this.instance = instance;
    }

    @Override
    public @Nullable BlockState getBlockState(BlockPos position) {
        if (!instance.isTerrainActive() || !instance.containsPosition(position)) {
            return null;
        }
        return instance.getEffectiveBlockState(position);
    }

    @Override
    public long getSectionRevision(long sectionKey) {
        return instance.getTerrainSectionRevision(sectionKey);
    }

    @Override
    public boolean isValid() {
        return instance.isTerrainActive();
    }
}
