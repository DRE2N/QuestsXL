package de.erethon.questsxl.livingworld.instancing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import it.unimi.dsi.fastutil.shorts.Short2ObjectLinkedOpenHashMap;
import org.bukkit.util.BoundingBox;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;

class InstanceStateTest {

    @Test
    void templateBoundsIncludeBothSelectedCorners() {
        InstanceTemplate template = new InstanceTemplate("test", null, new BoundingBox(-4, 10, 20, 7, 12, 25));

        assertTrue(template.containsPosition(new BlockPos(-4, 10, 20)));
        assertTrue(template.containsPosition(new BlockPos(7, 12, 25)));
        assertFalse(template.containsPosition(new BlockPos(8, 12, 25)));
    }

    @Test
    void persistedRevisionDoesNotClearNewerChanges() {
        InstanceTemplate template = new InstanceTemplate("test", null, new BoundingBox(0, 0, 0, 1, 1, 1));
        InstancedArea instance = new InstancedArea("test_instance", template);

        instance.markModified();
        long firstSnapshot = instance.getRevision();
        instance.markModified();
        instance.markPersisted(firstSnapshot);

        assertTrue(instance.isDirty());
        instance.markPersisted(instance.getRevision());
        assertFalse(instance.isDirty());
    }

    @Test
    void sectionPacketKeepsEachStatePairedWithItsPosition() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        SectionPos section = SectionPos.of(3, 4, -2);
        Short2ObjectLinkedOpenHashMap<BlockState> updates = new Short2ObjectLinkedOpenHashMap<>();
        updates.put((short) 0x000, Blocks.STONE.defaultBlockState());
        updates.put((short) 0x111, Blocks.DIRT.defaultBlockState());
        updates.put((short) 0x222, Blocks.GLASS.defaultBlockState());
        updates.put((short) 0x333, Blocks.OAK_PLANKS.defaultBlockState());
        updates.put((short) 0x444, Blocks.BRICKS.defaultBlockState());

        java.util.Map<BlockPos, BlockState> decoded = new java.util.HashMap<>();
        InstancePacketHelper.createSectionBlocksUpdatePacket(section, updates)
                .runUpdates((position, state) -> decoded.put(position.immutable(), state));

        updates.forEach((packed, state) -> {
            BlockPos expectedPosition = new BlockPos(
                    section.minBlockX() + ((packed >> 8) & 15),
                    section.minBlockY() + (packed & 15),
                    section.minBlockZ() + ((packed >> 4) & 15));
            assertEquals(state, decoded.get(expectedPosition));
        });
    }

    @Test
    void savedBlockStatesSurviveTheRoundTrip() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        BlockState planks = Blocks.SPRUCE_PLANKS.defaultBlockState();
        BlockState stairs = Blocks.OAK_STAIRS.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST);

        for (BlockState state : new BlockState[]{planks, stairs}) {
            assertEquals(state, InstanceBlockCapture.decodeState(NbtOps.INSTANCE,
                    InstanceBlockCapture.encodeState(NbtOps.INSTANCE, state)));
        }
    }

    @Test
    void savesWithTheOldBlockNamesStillLoad() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        CompoundTag planks = new CompoundTag();
        planks.putString("Name", "minecraft:spruce_planks");
        CompoundTag stairs = new CompoundTag();
        stairs.putString("Name", "minecraft:oak_stairs");
        CompoundTag properties = new CompoundTag();
        properties.putString("facing", "west");
        stairs.put("Properties", properties);

        assertEquals(Blocks.SPRUCE_PLANKS.defaultBlockState(),
                InstanceBlockCapture.decodeState(NbtOps.INSTANCE, planks));
        assertEquals(Direction.WEST, InstanceBlockCapture.decodeState(NbtOps.INSTANCE, stairs)
                .getValue(BlockStateProperties.HORIZONTAL_FACING));
    }
}
