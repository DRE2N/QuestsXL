package de.erethon.questsxl.animation;

import de.erethon.questsxl.QuestsXL;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/** Saves a recovery marker before changing game mode, including during a server crash. */
public final class CutsceneRecovery implements Listener {

    private final NamespacedKey active;
    private final NamespacedKey previousMode;
    private final NamespacedKey previousLocation;
    private final NamespacedKey previousHelmet;
    private final NamespacedKey hadHelmet;

    public CutsceneRecovery(QuestsXL plugin) {
        active = new NamespacedKey(plugin, "cutscene_active");
        previousMode = new NamespacedKey(plugin, "cutscene_previous_mode");
        previousLocation = new NamespacedKey(plugin, "cutscene_previous_location");
        previousHelmet = new NamespacedKey(plugin, "cutscene_previous_helmet");
        hadHelmet = new NamespacedKey(plugin, "cutscene_had_helmet");
    }

    public void mark(Player player, GameMode mode, Location location, ItemStack helmet, boolean saveHelmet) {
        PersistentDataContainer data = player.getPersistentDataContainer();
        data.set(previousMode, PersistentDataType.STRING, mode.name());
        data.set(previousLocation, PersistentDataType.STRING, encode(location));
        if (saveHelmet) {
            boolean present = helmet != null && !helmet.getType().isAir();
            data.set(hadHelmet, PersistentDataType.BYTE, present ? (byte) 1 : (byte) 0);
            if (present) data.set(previousHelmet, PersistentDataType.BYTE_ARRAY, helmet.serializeAsBytes());
        } else {
            data.remove(hadHelmet);
            data.remove(previousHelmet);
        }
        data.set(active, PersistentDataType.BYTE, (byte) 1);
        // Persist the marker before a subsequent spectator-mode save can occur.
        player.saveData();
    }

    public void clear(Player player) {
        PersistentDataContainer data = player.getPersistentDataContainer();
        data.remove(active);
        data.remove(previousMode);
        data.remove(previousLocation);
        data.remove(previousHelmet);
        data.remove(hadHelmet);
        // Persist restored mode/location and cleared marker as one player-data save.
        player.saveData();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        recover(event.getPlayer());
    }

    public boolean recover(Player player) {
        PersistentDataContainer data = player.getPersistentDataContainer();
        if (!data.has(active, PersistentDataType.BYTE)) return false;

        GameMode mode = parseMode(data.get(previousMode, PersistentDataType.STRING));
        Location location = parseLocation(data.get(previousLocation, PersistentDataType.STRING));
        try {
            if (player.getGameMode() == GameMode.SPECTATOR) player.setSpectatorTarget(null);
            player.setGameMode(mode);
            if (location != null && !player.teleport(location)) {
                QuestsXL.get().getLogger().warning("Could not return " + player.getName() + " to their pre-cutscene location");
            }
            Byte helmetPresent = data.get(hadHelmet, PersistentDataType.BYTE);
            if (helmetPresent != null) {
                byte[] helmetBytes = data.get(previousHelmet, PersistentDataType.BYTE_ARRAY);
                ItemStack helmet = null;
                if (helmetPresent != 0 && helmetBytes != null) {
                    try {
                        helmet = ItemStack.deserializeBytes(helmetBytes);
                    } catch (IllegalArgumentException failure) {
                        QuestsXL.get().getLogger().warning("Saved pre-cutscene helmet for " + player.getName()
                                + " could not be read: " + failure.getMessage());
                    }
                }
                player.getInventory().setHelmet(helmet);
            }
            clear(player);
            QuestsXL.get().getLogger().info("Recovered " + player.getName() + " from an interrupted cutscene");
            return true;
        } catch (RuntimeException failure) {
            // Keep the marker so the next join can retry recovery.
            QuestsXL.get().getLogger().warning("Could not recover cutscene state for " + player.getName()
                    + ": " + failure.getMessage());
            return false;
        }
    }

    private static GameMode parseMode(String value) {
        if (value != null) {
            try {
                return GameMode.valueOf(value);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return GameMode.SURVIVAL;
    }

    private static String encode(Location location) {
        return location.getWorld().getUID() + ";" + location.getX() + ";" + location.getY() + ";"
                + location.getZ() + ";" + location.getYaw() + ";" + location.getPitch();
    }

    private static Location parseLocation(String value) {
        if (value == null) return null;
        try {
            String[] parts = value.split(";");
            if (parts.length != 6) return null;
            World world = Bukkit.getWorld(UUID.fromString(parts[0]));
            if (world == null) return null;
            return new Location(world, Double.parseDouble(parts[1]), Double.parseDouble(parts[2]),
                    Double.parseDouble(parts[3]), Float.parseFloat(parts[4]), Float.parseFloat(parts[5]));
        } catch (IllegalArgumentException failure) {
            return null;
        }
    }
}
