package de.erethon.questsxl.animation;

import de.erethon.questsxl.QuestsXL;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.equipment.Equippable;
import org.bukkit.Material;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.logging.Level;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Head item that selects the cutscene texture without changing normal carved pumpkins. */
public final class CutsceneOverlay {

    private static final Identifier TEXTURE = Identifier.parse("questsxl:misc/cinematic_239");

    private CutsceneOverlay() {
    }

    static ItemStack createItem() {
        net.minecraft.world.item.ItemStack item = CraftItemStack.asNMSCopy(new ItemStack(Material.CARVED_PUMPKIN));
        item.set(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.HEAD)
                .setCameraOverlay(TEXTURE)
                .setSwappable(false)
                .build());
        return CraftItemStack.asBukkitCopy(item);
    }

    public static void installPackFragment(QuestsXL plugin) {
        String asset = "assets/" + TEXTURE.getNamespace() + "/textures/" + TEXTURE.getPath() + ".png";
        Path fragments = plugin.getDataFolder().toPath().resolveSibling("Hecate").resolve("pack-fragments");
        try (var input = plugin.getResource("resourcepack/" + asset)) {
            if (input == null) {
                throw new IOException("Missing bundled cutscene overlay " + asset);
            }
            Files.createDirectories(fragments);
            Path target = fragments.resolve("questsxl-cutscene-fragment.zip");
            Path temporary = Files.createTempFile(fragments, "cutscene-", ".tmp");
            try {
                try (var zip = new ZipOutputStream(Files.newOutputStream(temporary))) {
                    ZipEntry entry = new ZipEntry(asset);
                    entry.setTime(0);
                    zip.putNextEntry(entry);
                    input.transferTo(zip);
                    zip.closeEntry();
                }
                if (!Files.exists(target) || Files.mismatch(temporary, target) != -1) {
                    Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException failure) {
            plugin.getLogger().log(Level.WARNING, "Could not install the cutscene overlay pack fragment", failure);
        }
    }
}
