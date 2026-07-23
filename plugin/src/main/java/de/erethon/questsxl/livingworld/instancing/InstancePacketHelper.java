package de.erethon.questsxl.livingworld.instancing;

import it.unimi.dsi.fastutil.shorts.Short2ObjectLinkedOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;

/**
 * Helper class for sending instance-related packets to players.
 */
public class InstancePacketHelper {

    /**
     * Sends a block update packet to a player.
     *
     * @param player The player to send to
     * @param pos The block position
     * @param state The block state to show
     */
    public static void sendBlockUpdate(Player player, BlockPos pos, BlockState state) {
        ServerPlayer serverPlayer = ((CraftPlayer) player).getHandle();
        ClientboundBlockUpdatePacket packet = new ClientboundBlockUpdatePacket(pos, state);
        serverPlayer.connection.send(packet);
    }

    /**
     * Sends a block update packet using Bukkit Location.
     */
    public static void sendBlockUpdate(Player player, org.bukkit.Location location, BlockState state) {
        BlockPos pos = new BlockPos(location.getBlockX(), location.getBlockY(), location.getBlockZ());
        sendBlockUpdate(player, pos, state);
    }

    /**
     * Sends multiple block updates efficiently.
     *
     * @param player The player
     * @param updates Map of positions to block states
     */
    public static void sendMultiBlockUpdate(Player player, java.util.Map<BlockPos, BlockState> updates) {
        ServerPlayer serverPlayer = ((CraftPlayer) player).getHandle();

        // Group updates by chunk section for efficient sending
        java.util.Map<SectionPos, java.util.List<java.util.Map.Entry<BlockPos, BlockState>>> bySection =
                new java.util.HashMap<>();

        for (var entry : updates.entrySet()) {
            SectionPos sectionPos = SectionPos.of(entry.getKey());
            bySection.computeIfAbsent(sectionPos, k -> new java.util.ArrayList<>()).add(entry);
        }

        // Send updates for each section
        for (var sectionEntry : bySection.entrySet()) {
            SectionPos sectionPos = sectionEntry.getKey();
            var sectionUpdates = sectionEntry.getValue();

            if (sectionUpdates.size() == 1) {
                // Single block update
                var update = sectionUpdates.get(0);
                sendBlockUpdate(player, update.getKey(), update.getValue());
            } else {
                // Multiple block update
                sendSectionBlocksUpdate(serverPlayer, sectionPos, sectionUpdates);
            }
        }
    }

    /**
     * Sends a section blocks update packet for multiple blocks in the same section.
     */
    private static void sendSectionBlocksUpdate(
            ServerPlayer player,
            SectionPos sectionPos,
            java.util.List<java.util.Map.Entry<BlockPos, BlockState>> updates
    ) {
        // Create and send ClientboundSectionBlocksUpdatePacket
        Short2ObjectLinkedOpenHashMap<BlockState> statesByPosition =
                new Short2ObjectLinkedOpenHashMap<>(updates.size());

        for (int i = 0; i < updates.size(); i++) {
            var entry = updates.get(i);
            BlockPos pos = entry.getKey();

            // Calculate local position within section
            int localX = pos.getX() & 15;
            int localY = pos.getY() & 15;
            int localZ = pos.getZ() & 15;
            short localPosition = (short) (localX << 8 | localZ << 4 | localY);
            statesByPosition.put(localPosition, entry.getValue());
        }

        net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket packet =
                createSectionBlocksUpdatePacket(sectionPos, statesByPosition);

        player.connection.send(packet);
    }

    static net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket createSectionBlocksUpdatePacket(
            SectionPos sectionPos, Short2ObjectLinkedOpenHashMap<BlockState> statesByPosition) {
        return new net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket(
                sectionPos, statesByPosition);
    }

    /**
     * Checks if a player has a chunk loaded.
     */
    public static boolean hasChunkLoaded(Player player, int chunkX, int chunkZ) {
        ServerPlayer serverPlayer = ((CraftPlayer) player).getHandle();
        ChunkPos chunkPos = new ChunkPos(chunkX, chunkZ);
        return serverPlayer.getChunkTrackingView().contains(chunkPos);
    }

    /**
     * Gets the Bukkit block data string for a block state (for debugging).
     */
    public static String blockStateToString(BlockState state) {
        return state.toString();
    }
}

