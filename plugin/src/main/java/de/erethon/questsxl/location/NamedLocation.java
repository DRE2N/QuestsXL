package de.erethon.questsxl.location;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

public record NamedLocation(
        String id,
        String world,
        double x,
        double y,
        double z,
        float yaw,
        float pitch,
        String description,
        String updatedBy,
        long updatedAt
) {

    private static final Pattern VALID_ID = Pattern.compile("[A-Za-z0-9_.:-]{1,255}");

    public NamedLocation {
        id = requireValidId(id);
        world = Objects.requireNonNull(world, "world").trim();
        if (world.isEmpty()) {
            throw new IllegalArgumentException("Named location world must not be empty.");
        }
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Float.isFinite(yaw) || !Float.isFinite(pitch)) {
            throw new IllegalArgumentException("Named location coordinates and rotation must be finite.");
        }
        description = description == null ? "" : description.trim();
        updatedBy = updatedBy == null ? "" : updatedBy.trim();
    }

    public static NamedLocation fromBukkit(String id, Location location, String description, String updatedBy) {
        Objects.requireNonNull(location.getWorld(), "location world");
        return new NamedLocation(id, location.getWorld().getName(), location.getX(), location.getY(),
                location.getZ(), location.getYaw(), location.getPitch(), description, updatedBy,
                System.currentTimeMillis());
    }

    public Location toBukkitLocation() {
        World resolvedWorld = Bukkit.getWorld(world);
        if (resolvedWorld == null) {
            throw new IllegalStateException("Named location '" + id + "' references unloaded world '" + world + "'.");
        }
        return new Location(resolvedWorld, x, y, z, yaw, pitch);
    }

    public String lookupKey() {
        return lookupKey(id);
    }

    public static String lookupKey(String id) {
        return requireValidId(id).toLowerCase(Locale.ROOT);
    }

    public static String eventId(String eventId, String name) {
        return requireValidId("event." + requireValidId(eventId) + "." + requireValidId(name));
    }

    public static String requireValidId(String id) {
        String value = Objects.requireNonNull(id, "id").trim();
        if (!VALID_ID.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    "Named location ID must contain only letters, numbers, '.', '_', ':', or '-' and be at most 255 characters.");
        }
        return value;
    }
}
