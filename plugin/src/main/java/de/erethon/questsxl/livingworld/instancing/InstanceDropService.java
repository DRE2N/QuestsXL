package de.erethon.questsxl.livingworld.instancing;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Owns physical item entities that represent drops inside virtual instances. */
public final class InstanceDropService implements Listener {

    private record DropRef(InstancedArea instance, UUID dropId) { }

    private final QuestsXL plugin;
    private final NamespacedKey dropKey;
    private final NamespacedKey instanceKey;
    private final Map<UUID, DropRef> entityDrops = new ConcurrentHashMap<>();

    public InstanceDropService(QuestsXL plugin) {
        this.plugin = plugin;
        this.dropKey = new NamespacedKey(plugin, "instance_drop");
        this.instanceKey = new NamespacedKey(plugin, "instance_drop_owner");
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public VirtualInstanceDrop spawnDrop(InstancedArea instance, Location location, ItemStack stack, Vector velocity) {
        VirtualInstanceDrop drop = new VirtualInstanceDrop(UUID.randomUUID(), stack, location, velocity, 0);
        instance.addDrop(drop);
        spawnEntity(instance, drop);
        return drop;
    }

    public void restoreAndShowDrops(InstancedArea instance) {
        for (VirtualInstanceDrop drop : instance.getDrops().values()) {
            if (drop.entity() == null || !drop.entity().isValid()) {
                spawnEntity(instance, drop);
            }
            showToParticipants(instance, drop.entity());
        }
    }

    public void showDrops(InstancedArea instance, Player player) {
        for (VirtualInstanceDrop drop : instance.getDrops().values()) {
            if (drop.entity() != null && drop.entity().isValid()) {
                player.showEntity(plugin, drop.entity());
            }
        }
    }

    public void hideDrops(InstancedArea instance, Player player) {
        for (VirtualInstanceDrop drop : instance.getDrops().values()) {
            if (drop.entity() != null && drop.entity().isValid()) {
                player.hideEntity(plugin, drop.entity());
            }
        }
    }

    public void removePhysicalDrops(InstancedArea instance) {
        for (VirtualInstanceDrop drop : instance.getDrops().values()) {
            drop.captureEntityState();
            Item entity = drop.entity();
            if (entity != null) {
                entityDrops.remove(entity.getUniqueId());
                entity.remove();
                drop.setEntity(null);
            }
        }
    }

    private void spawnEntity(InstancedArea instance, VirtualInstanceDrop drop) {
        Location location = drop.location();
        if (location.getWorld() == null || drop.stack().getType().isAir()) {
            return;
        }
        Item item = location.getWorld().dropItem(location, drop.stack(), spawned -> {
            spawned.setVisibleByDefault(false);
            spawned.setCanMobPickup(false);
            spawned.setVelocity(drop.velocity());
            spawned.setTicksLived(Math.max(1, drop.ticksLived()));
            spawned.getPersistentDataContainer().set(dropKey, PersistentDataType.STRING, drop.id().toString());
            spawned.getPersistentDataContainer().set(instanceKey, PersistentDataType.STRING, instance.getId());
        });
        drop.setEntity(item);
        entityDrops.put(item.getUniqueId(), new DropRef(instance, drop.id()));
        showToParticipants(instance, item);
    }

    private void showToParticipants(InstancedArea instance, Item item) {
        if (item == null) return;
        for (QPlayer participant : instance.getParticipants()) {
            participant.getPlayer().showEntity(plugin, item);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        DropRef ref = entityDrops.get(event.getItem().getUniqueId());
        if (ref == null) return;
        if (!(event.getEntity() instanceof Player player)) {
            event.setCancelled(true);
            return;
        }
        QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        if (qPlayer == null || plugin.getInstanceManager().getActiveInstance(qPlayer) != ref.instance()) {
            event.setCancelled(true);
            return;
        }
        if (event.getRemaining() <= 0) {
            ref.instance().removeDrop(ref.dropId());
            entityDrops.remove(event.getItem().getUniqueId());
        } else {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                VirtualInstanceDrop drop = ref.instance().getDrops().get(ref.dropId());
                if (drop != null) {
                    drop.captureEntityState();
                    ref.instance().markModified();
                }
            });
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInventoryPickup(InventoryPickupItemEvent event) {
        if (entityDrops.containsKey(event.getItem().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMerge(ItemMergeEvent event) {
        if (entityDrops.containsKey(event.getEntity().getUniqueId())
                || entityDrops.containsKey(event.getTarget().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDespawn(ItemDespawnEvent event) {
        DropRef ref = entityDrops.remove(event.getEntity().getUniqueId());
        if (ref != null) {
            ref.instance().removeDrop(ref.dropId());
        }
    }
}
