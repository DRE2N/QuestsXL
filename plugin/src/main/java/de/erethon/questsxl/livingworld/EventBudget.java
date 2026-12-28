package de.erethon.questsxl.livingworld;

import de.erethon.hecate.progression.ExperienceReward;
import de.erethon.hecate.progression.LevelUtil;
import org.bukkit.configuration.ConfigurationSection;

import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;

/**
 * What an event is worth as a whole, and which part of it a player gets for how much participation.
 *
 * @param size   how big the event is, null if it gives no experience
 * @param level  level of the event, or 0 for the level of the player
 * @param shares percent of the budget by the participation it needs
 */
public record EventBudget(ExperienceReward size, int level, int herone, NavigableMap<Integer, Integer> shares) {

    public static final String KEY = "rewardBudget";
    public static final String CURRENCY = "herone";
    private static final Set<String> KEYS = Set.of("size", "level", CURRENCY, "shares");
    private static final int MOST_HERONE = 1_000_000;

    public static EventBudget read(ConfigurationSection section) {
        for (String key : section.getKeys(false)) {
            if (!KEYS.contains(key)) throw new IllegalArgumentException("Unknown setting '" + key + "' in the budget.");
        }
        String name = section.getString("size", "none");
        ExperienceReward size = ExperienceReward.byName(name);
        if (size == null && !name.equalsIgnoreCase("none")) {
            throw new IllegalArgumentException("The size of the budget must be small, side_quest, event, story_quest, dungeon or none.");
        }
        int level = whole(section, "level", 0, LevelUtil.MAX_CHARACTER_LEVEL);
        int herone = whole(section, CURRENCY, 0, MOST_HERONE);
        if (size == null && herone == 0) throw new IllegalArgumentException("The budget is empty. Give it a size or money.");
        ConfigurationSection parts = section.getConfigurationSection("shares");
        if (parts == null || parts.getKeys(false).isEmpty()) throw new IllegalArgumentException("The budget needs at least one share.");
        TreeMap<Integer, Integer> shares = new TreeMap<>();
        for (String key : parts.getKeys(false)) {
            if (!key.matches("\\d{1,6}")) throw new IllegalArgumentException("A share needs the participation it starts at, not '" + key + "'.");
            shares.put(Integer.parseInt(key), whole(parts, key, 1, 100));
        }
        int before = 0;
        for (Map.Entry<Integer, Integer> share : shares.entrySet()) {
            if (share.getValue() <= before) throw new IllegalArgumentException("The share from " + share.getKey() + " participation must be higher than the one before it.");
            before = share.getValue();
        }
        return new EventBudget(size, level, herone, shares);
    }

    private static int whole(ConfigurationSection section, String key, int least, int most) {
        if (!section.contains(key)) return least;
        int value = section.getInt(key);
        if (!section.isInt(key) || value < least || value > most) {
            throw new IllegalArgumentException("'" + key + "' must be a whole number from " + least + " to " + most + ".");
        }
        return value;
    }

    /** @return percent of the budget, 0 if the player did not do enough */
    public int share(int participation) {
        Map.Entry<Integer, Integer> reached = shares.floorEntry(participation);
        return reached == null ? 0 : reached.getValue();
    }

    public long experience(int share, int characterLevel) {
        return size == null || share <= 0 ? 0 : Math.max(1, Math.round(size.amount(level, characterLevel) * share / 100.0));
    }

    public long money(int share) {
        return Math.round(herone * share / 100.0);
    }
}
