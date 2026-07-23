package de.erethon.questsxl.livingworld.instancing;

import org.bukkit.Location;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.UUID;

/** Persistable description of an item entity belonging to one instance. */
public final class VirtualInstanceDrop {

    private final UUID id;
    private ItemStack stack;
    private Location location;
    private Vector velocity;
    private int ticksLived;
    private transient Item entity;

    public VirtualInstanceDrop(UUID id, ItemStack stack, Location location, Vector velocity, int ticksLived) {
        this.id = id;
        this.stack = stack.clone();
        this.location = location.clone();
        this.velocity = velocity.clone();
        this.ticksLived = ticksLived;
    }

    public UUID id() { return id; }
    public ItemStack stack() { return stack.clone(); }
    public Location location() { return location.clone(); }
    public Vector velocity() { return velocity.clone(); }
    public int ticksLived() { return ticksLived; }
    public Item entity() { return entity; }

    public void setEntity(Item entity) { this.entity = entity; }

    public void captureEntityState() {
        if (entity == null || !entity.isValid()) {
            return;
        }
        stack = entity.getItemStack().clone();
        location = entity.getLocation().clone();
        velocity = entity.getVelocity().clone();
        ticksLived = entity.getTicksLived();
    }
}
