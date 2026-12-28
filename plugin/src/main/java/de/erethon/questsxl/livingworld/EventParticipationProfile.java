package de.erethon.questsxl.livingworld;

import org.bukkit.configuration.ConfigurationSection;

/** @param support for healing someone who takes part, at most once in {@link #SUPPORT_SECONDS} */
public record EventParticipationProfile(int mobKill, int interaction, int support) {
    public static final EventParticipationProfile NONE = new EventParticipationProfile(0, 0, 0);
    public static final int SUPPORT_SECONDS = 10;

    public enum Signal { MOB_KILL, INTERACTION, SUPPORT }

    public int points(Signal signal) {
        return switch (signal) {
            case MOB_KILL -> mobKill;
            case INTERACTION -> interaction;
            case SUPPORT -> support;
        };
    }

    public static EventParticipationProfile read(ConfigurationSection section) {
        for (String key : section.getKeys(false)) {
            if (!key.equals("mobKill") && !key.equals("interaction") && !key.equals("support")) {
                throw new IllegalArgumentException("Unknown participation signal '" + key + "'.");
            }
        }
        return new EventParticipationProfile(points(section, "mobKill"), points(section, "interaction"), points(section, "support"));
    }

    private static int points(ConfigurationSection section, String key) {
        int value = section.getInt(key);
        if (section.contains(key) && (!section.isInt(key) || value < 0 || value > 1000)) {
            throw new IllegalArgumentException(key + " must be an integer between 0 and 1000.");
        }
        return value;
    }
}
