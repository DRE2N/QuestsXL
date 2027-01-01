package de.erethon.questsxl.livingworld.respawn;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.Nullable;

/**
 * What travelling between waypoints costs, from {@code waypointTravel} in the config of the plugin.
 *
 * @param baseFee             herone for every trip
 * @param feePerHundredBlocks herone for every 100 blocks between the two stones
 * @param maxFee              the most a trip costs, 0 makes travelling free
 * @param channelSeconds      how long a player stands still before they leave, 0 is at once
 */
public record TravelSettings(boolean enabled, long baseFee, double feePerHundredBlocks, long maxFee, int channelSeconds) {

    public static final TravelSettings DEFAULTS = new TravelSettings(true, 10, 1, 60, 3);

    public static TravelSettings load(@Nullable ConfigurationSection section) {
        if (section == null) return DEFAULTS;
        return new TravelSettings(section.getBoolean("enabled", DEFAULTS.enabled),
                Math.max(0, section.getLong("baseFee", DEFAULTS.baseFee)),
                Math.max(0, section.getDouble("feePerHundredBlocks", DEFAULTS.feePerHundredBlocks)),
                Math.max(0, section.getLong("maxFee", DEFAULTS.maxFee)),
                Math.max(0, section.getInt("channelSeconds", DEFAULTS.channelSeconds)));
    }

    /** The fee for a trip of this many blocks. */
    public long fee(double distance) {
        long fee = baseFee + Math.round(Math.max(0, distance) / 100 * feePerHundredBlocks);
        return Math.min(maxFee, fee);
    }
}
