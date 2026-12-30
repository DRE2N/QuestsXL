package de.erethon.questsxl.livingworld.instancing;

import de.erethon.questsxl.QuestsXL;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.block.state.BlockState;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;
import org.bukkit.util.BoundingBox;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Helper class for persisting instance data to the database.
 */
public class InstancePersistence {

    private static final ExecutorService executor = Executors.newFixedThreadPool(2);

    public record InstanceSaveSnapshot(
            long revision,
            UUID characterId,
            String templateId,
            byte[] modifiedBlocks,
            byte[] blockEntities,
            byte[] droppedItems
    ) { }

    public static CompletableFuture<InstanceDao.TemplateData> fetchTemplateData(InstanceDao dao, String templateId) {
        return CompletableFuture.supplyAsync(() -> dao.getTemplateData(templateId), executor);
    }

    public static CompletableFuture<List<String>> fetchAllTemplateIds(InstanceDao dao) {
        return CompletableFuture.supplyAsync(dao::getAllTemplateIds, executor);
    }

    public static CompletableFuture<List<InstanceDao.RentalRow>> fetchActiveRentals(
            InstanceDao dao, UUID characterId, Instant now) {
        return CompletableFuture.supplyAsync(() -> dao.getActiveRentals(characterId, now), executor);
    }

    public static CompletableFuture<Instant> fetchRentalExpiry(
            InstanceDao dao, UUID characterId, String templateId) {
        return CompletableFuture.supplyAsync(() -> dao.getRentalExpiry(characterId, templateId), executor);
    }

    public static CompletableFuture<Boolean> saveRental(
            InstanceDao dao, UUID characterId, String templateId, Instant expiry) {
        return CompletableFuture.supplyAsync(() -> {
            dao.upsertRental(characterId, templateId, expiry);
            return true;
        }, executor);
    }

    /** Materializes registry-backed template data; callers must invoke this on the server thread. */
    public static InstanceTemplate materializeTemplate(String templateId, InstanceDao.TemplateData data) {
        if (data == null) return null;
        World world = Bukkit.getWorld(data.worldName);
        if (world == null) {
            throw new IllegalStateException("World '" + data.worldName + "' for template '" + templateId + "' is not loaded");
        }
        InstanceTemplate template = new InstanceTemplate(templateId, world, new BoundingBox(
                data.minX, data.minY, data.minZ, data.maxX, data.maxY, data.maxZ));
        template.setRentable(data.rentable);
        template.setEntitiesOnly(data.entitiesOnly);
        if (data.blockData != null && data.blockData.length > 0) {
            template.getBaseBlocks().putAll(InstanceBlockCapture.deserializeBlockData(data.blockData));
        }
        if (data.blockEntities != null && data.blockEntities.length > 0) {
            template.getBaseBlockEntities().putAll(InstanceBlockCapture.deserializeBlockEntities(data.blockEntities));
        }
        return template;
    }

    public static CompletableFuture<InstanceDao.InstanceStateData> fetchInstanceData(
            InstanceDao dao, UUID characterId, String templateId) {
        return CompletableFuture.supplyAsync(() -> dao.getInstanceState(characterId, templateId), executor);
    }

    /** Materializes registry/Bukkit-backed instance data; callers must invoke this on the server thread. */
    public static InstancedArea materializeInstance(UUID characterId, String templateId,
                                                     InstanceTemplate template, InstanceDao.InstanceStateData data) {
        if (data == null) return null;
        String instanceId = templateId + "_" + characterId.toString().substring(0, 8);
        InstancedArea instance = new InstancedArea(instanceId, template, characterId);
        if (data.modifiedBlocks != null && data.modifiedBlocks.length > 0) {
            deserializeModifiedBlocks(data.modifiedBlocks)
                    .forEach((pos, state) -> instance.setBlock(pos, state, false));
        }
        if (data.blockEntities != null && data.blockEntities.length > 0) {
            deserializeBlockEntities(data.blockEntities)
                    .forEach((pos, entity) -> instance.setBlockEntity(pos, entity, false));
        }
        if (data.droppedItems != null && data.droppedItems.length > 0) {
            deserializeDrops(data.droppedItems, template.getWorld()).forEach(instance::addDrop);
        }
        instance.setDirty(false);
        return instance;
    }

    /**
     * Saves a template to the database asynchronously.
     */
    public static CompletableFuture<Void> saveTemplate(InstanceDao dao, InstanceTemplate template) {
        World world = template.getWorld();
        BoundingBox bounds = template.getBounds();
        byte[] blockData = InstanceBlockCapture.serializeBlockData(new HashMap<>(template.getBaseBlocks()));
        byte[] blockEntities = InstanceBlockCapture.serializeBlockEntities(new HashMap<>(template.getBaseBlockEntities()));
        boolean rentable = template.isRentable();
        boolean entitiesOnly = template.isEntitiesOnly();
        return CompletableFuture.runAsync(() -> {
                dao.upsertTemplate(
                        template.getId(),
                        world.getName(),
                        (int) bounds.getMinX(),
                        (int) bounds.getMinY(),
                        (int) bounds.getMinZ(),
                        (int) bounds.getMaxX(),
                        (int) bounds.getMaxY(),
                        (int) bounds.getMaxZ(),
                        blockData,
                        blockEntities,
                        rentable,
                        entitiesOnly
                );

                // Store chunk coverage for apartment auto-load
                dao.deleteTemplateChunks(template.getId());
                int minChunkX = (int) Math.floor(bounds.getMinX()) >> 4;
                int maxChunkX = (int) Math.floor(bounds.getMaxX()) >> 4;
                int minChunkZ = (int) Math.floor(bounds.getMinZ()) >> 4;
                int maxChunkZ = (int) Math.floor(bounds.getMaxZ()) >> 4;
                for (int cx = minChunkX; cx <= maxChunkX; cx++) {
                    for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                        dao.insertTemplateChunk(template.getId(), world.getName(), cx, cz);
                    }
                }

                QuestsXL.log("Saved template '" + template.getId() + "' to database");
        }, executor);
    }

    /** Captures Bukkit/NMS-backed state. Callers must invoke this on the server thread. */
    public static InstanceSaveSnapshot captureInstanceState(InstancedArea instance) {
        instance.syncAllBlockEntities();
        for (VirtualInstanceDrop drop : instance.getDrops().values()) {
            drop.captureEntityState();
        }

        long revision = instance.getRevision();
        UUID characterId = instance.getOwnerCharacterId();
        String templateId = instance.getTemplate().getId();
        byte[] modifiedBlocks = serializeModifiedBlocks(new HashMap<>(instance.getModifiedBlocks()));
        byte[] blockEntities = serializeBlockEntities(new HashMap<>(instance.getBlockEntities()));
        byte[] droppedItems = serializeDrops(new ArrayList<>(instance.getDrops().values()));

        return new InstanceSaveSnapshot(revision, characterId, templateId,
                modifiedBlocks, blockEntities, droppedItems);
    }

    /** Persists an immutable snapshot; this method performs database I/O only. */
    public static CompletableFuture<Long> saveInstanceState(InstanceDao dao, InstanceSaveSnapshot snapshot) {
        return CompletableFuture.supplyAsync(() -> {
                if (snapshot.characterId() == null) {
                    return snapshot.revision();
                }

                dao.upsertInstanceState(snapshot.characterId(), snapshot.templateId(),
                        snapshot.modifiedBlocks(), snapshot.blockEntities(), snapshot.droppedItems());

                QuestsXL.debug(() -> "Saved instance state for character " + snapshot.characterId() +
                        " template " + snapshot.templateId());
                return snapshot.revision();
        }, executor);
    }

    public static CompletableFuture<Void> deleteTemplate(InstanceDao dao, String templateId) {
        return CompletableFuture.runAsync(() -> dao.deleteTemplateAndDependents(templateId), executor);
    }

    // ==================== Serialization Methods ====================

    private static byte[] serializeModifiedBlocks(Map<BlockPos, BlockState> blocks) {
        // Reuse the block capture serialization which uses Codecs
        return InstanceBlockCapture.serializeBlockData(blocks);
    }

    private static Map<BlockPos, BlockState> deserializeModifiedBlocks(byte[] data) {
        // Reuse the block capture deserialization which uses Codecs
        return InstanceBlockCapture.deserializeBlockData(data);
    }

    private static byte[] serializeBlockEntities(Map<BlockPos, VirtualBlockEntity> entities) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             GZIPOutputStream gzos = new GZIPOutputStream(baos);
             DataOutputStream dos = new DataOutputStream(gzos)) {

            dos.writeInt(entities.size());
            for (var entry : entities.entrySet()) {
                BlockPos pos = entry.getKey();
                VirtualBlockEntity entity = entry.getValue();

                dos.writeInt(pos.getX());
                dos.writeInt(pos.getY());
                dos.writeInt(pos.getZ());

                CompoundTag nbt = entity.getData();
                NbtIo.write(nbt, dos);
            }

            gzos.finish();
            return baos.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize block entities", e);
        }
    }

    private static Map<BlockPos, VirtualBlockEntity> deserializeBlockEntities(byte[] data) {
        Map<BlockPos, VirtualBlockEntity> entities = new HashMap<>();

        try (ByteArrayInputStream bais = new ByteArrayInputStream(data);
             GZIPInputStream gzis = new GZIPInputStream(bais);
             DataInputStream dis = new DataInputStream(gzis)) {

            int count = dis.readInt();
            for (int i = 0; i < count; i++) {
                int x = dis.readInt();
                int y = dis.readInt();
                int z = dis.readInt();
                BlockPos pos = new BlockPos(x, y, z);

                CompoundTag nbt = NbtIo.read(dis);
                VirtualBlockEntity entity = VirtualBlockEntityFactory.fromNbt(pos, nbt);
                if (entity != null) {
                    entities.put(pos, entity);
                }
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to deserialize block entities", e);
        }

        return entities;
    }

    private static byte[] serializeDrops(List<VirtualInstanceDrop> drops) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             GZIPOutputStream gzip = new GZIPOutputStream(baos);
             BukkitObjectOutputStream out = new BukkitObjectOutputStream(gzip)) {
            out.writeInt(drops.size());
            for (VirtualInstanceDrop drop : drops) {
                Location location = drop.location();
                out.writeObject(drop.id());
                out.writeObject(drop.stack());
                out.writeUTF(location.getWorld().getName());
                out.writeDouble(location.getX());
                out.writeDouble(location.getY());
                out.writeDouble(location.getZ());
                out.writeFloat(location.getYaw());
                out.writeFloat(location.getPitch());
                out.writeObject(drop.velocity());
                out.writeInt(drop.ticksLived());
            }
            out.flush();
            gzip.finish();
            return baos.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize virtual drops", e);
        }
    }

    private static List<VirtualInstanceDrop> deserializeDrops(byte[] data, World fallbackWorld) {
        List<VirtualInstanceDrop> drops = new ArrayList<>();
        try (ByteArrayInputStream bais = new ByteArrayInputStream(data);
             GZIPInputStream gzip = new GZIPInputStream(bais);
             BukkitObjectInputStream in = new BukkitObjectInputStream(gzip)) {
            int count = in.readInt();
            for (int i = 0; i < count; i++) {
                UUID id = (UUID) in.readObject();
                ItemStack stack = (ItemStack) in.readObject();
                World world = Bukkit.getWorld(in.readUTF());
                double x = in.readDouble();
                double y = in.readDouble();
                double z = in.readDouble();
                float yaw = in.readFloat();
                float pitch = in.readFloat();
                org.bukkit.util.Vector velocity = (org.bukkit.util.Vector) in.readObject();
                int ticksLived = in.readInt();
                drops.add(new VirtualInstanceDrop(id, stack,
                        new Location(world != null ? world : fallbackWorld, x, y, z, yaw, pitch), velocity, ticksLived));
            }
            return drops;
        } catch (Exception e) {
            throw new RuntimeException("Failed to deserialize virtual drops", e);
        }
    }

    /**
     * Accepts no more work and blocks until what is queued has been written.
     * @return false if some of it was still pending when the time was up
     */
    public static boolean shutdown(Duration timeout) {
        executor.shutdown();
        try {
            return executor.awaitTermination(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}

