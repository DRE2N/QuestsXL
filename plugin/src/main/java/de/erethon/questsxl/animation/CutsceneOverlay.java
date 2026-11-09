package de.erethon.questsxl.animation;

import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.equipment.Equippable;
import org.bukkit.Material;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.inventory.ItemStack;

/** Head item that selects the cutscene texture without changing normal carved pumpkins. */
final class CutsceneOverlay {

    static final String TEXTURE = "questsxl:misc/cinematic_239";

    private CutsceneOverlay() {
    }

    static ItemStack createItem() {
        net.minecraft.world.item.ItemStack item = CraftItemStack.asNMSCopy(new ItemStack(Material.CARVED_PUMPKIN));
        item.set(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.HEAD)
                .setCameraOverlay(Identifier.parse(TEXTURE))
                .setSwappable(false)
                .build());
        return CraftItemStack.asBukkitCopy(item);
    }
}
