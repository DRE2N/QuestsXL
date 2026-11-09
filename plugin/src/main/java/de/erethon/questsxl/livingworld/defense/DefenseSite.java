package de.erethon.questsxl.livingworld.defense;

import de.erethon.questsxl.location.NamedLocation;
import de.erethon.questsxl.location.NamedLocationRegistry;
import org.bukkit.configuration.ConfigurationSection;

public final class DefenseSite {
    private DefenseSite() {}

    public static NamedLocation authoredCenter(String eventId, ConfigurationSection event, NamedLocationRegistry locations) {
        var override = locations.get(NamedLocation.eventId(eventId, "center"));
        if (override.isPresent()) return override.get();

        ConfigurationSection center = event.getConfigurationSection("startLocation");
        if (center == null) throw new IllegalArgumentException("The event needs a startLocation.");
        String reference = center.getString("ref");
        String world = center.getString("world", "Erethon");
        double x = center.getDouble("x");
        double y = center.getDouble("y");
        double z = center.getDouble("z");
        if (reference != null && !reference.isBlank()) {
            NamedLocation location = locations.resolve(reference);
            world = center.getString("world", location.world());
            x += location.x();
            y += location.y();
            z += location.z();
        }
        return new NamedLocation(NamedLocation.eventId(eventId, "center"), world, x, y, z, 0, 0, "", "", 0);
    }
}
