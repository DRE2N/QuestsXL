package de.erethon.questsxl.livingworld.incident;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lets an incident happen in the regions of the living world. Another plugin picks the region, the place and the
 * enemies, and fills them in for the {@code {{variables}}} of the recipe.
 *
 * @param task           what a contract for this incident asks for
 * @param side           who gets it: the alliance of the region, the others or both
 * @param minThreat      lowest threat of the region, from 0 (calm) to 3 (occupied)
 * @param group          how many players it is made for
 * @param minutes        rough duration, for the contract boards
 * @param themes         the enemies it fits, empty for all
 * @param leader         whether it needs a named leader
 * @param abandonSeconds how long it waits for players who went away
 * @param weight         how often it comes up compared to others
 * @param reason         why someone should do it, as "en=...; de=..."
 */
public record RegionalRules(@NotNull Task task, @NotNull Side side, int minThreat, int maxThreat, @NotNull Group group, int minutes,
                            @NotNull Set<String> themes, boolean leader, int abandonSeconds, int weight, @NotNull String reason) {

    /** What the plugin that starts the incident has to fill in. */
    public static final Set<String> VARIABLES = Set.of("enemy", "archer", "leader", "leader_name", "leader_name_en", "leader_name_de", "leader_health",
            "leader_damage", "leader_speed", "leader_traits", "friend", "level", "count", "few", "region", "theme_en", "theme_de");

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([A-Za-z0-9_.-]+)\\s*}}");
    private static final Set<String> KEYS = Set.of("task", "side", "minThreat", "maxThreat", "group", "minutes", "themes", "leader", "abandonSeconds", "weight", "reason");

    public enum Task { HUNT, ESCORT, RESCUE, SCOUT, REPAIR, RECOVER, DEFEND }

    public enum Side { HOME, FOREIGN, ANY }

    public enum Group {
        SOLO(1), ANY(1), GROUP(3);

        private final int players;

        Group(int players) {
            this.players = players;
        }

        /** The players it needs at least. */
        public int players() {
            return players;
        }
    }

    static @NotNull RegionalRules read(@NotNull ConfigurationSection config) {
        for (String key : config.getKeys(false)) {
            if (!KEYS.contains(key)) throw new IllegalArgumentException("regional does not know '" + key + "'.");
        }
        int minThreat = IncidentRecipe.bounded(config, "minThreat", 0, 0, 3);
        return new RegionalRules(
                choice(config, "task", Task.class, Task.HUNT),
                choice(config, "side", Side.class, Side.ANY),
                minThreat,
                IncidentRecipe.bounded(config, "maxThreat", 3, minThreat, 3),
                choice(config, "group", Group.class, Group.ANY),
                IncidentRecipe.bounded(config, "minutes", 10, 1, 60),
                IncidentRecipe.tags(config.getStringList("themes")),
                config.getBoolean("leader"),
                IncidentRecipe.bounded(config, "abandonSeconds", 180, 30, 900),
                IncidentRecipe.bounded(config, "weight", 10, 1, 100),
                config.getString("reason", ""));
    }

    private static <T extends Enum<T>> T choice(ConfigurationSection config, String key, Class<T> type, T fallback) {
        String value = config.getString(key);
        if (value == null) return fallback;
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("regional." + key + " must be one of "
                    + String.join(", ", List.of(type.getEnumConstants()).stream().map(entry -> entry.name().toLowerCase(Locale.ROOT)).toList()) + ".");
        }
    }

    public boolean fits(int threat, boolean foreign, @NotNull String theme, boolean hasLeader) {
        return threat >= minThreat && threat <= maxThreat && (side == Side.ANY || (side == Side.FOREIGN) == foreign)
                && (themes.isEmpty() || themes.contains(theme.toLowerCase(Locale.ROOT))) && (!leader || hasLeader);
    }

    /** Fills in the variables of a text. Unknown ones stay as they are. */
    public static @NotNull String fillText(@NotNull String text, @NotNull Map<String, String> variables) {
        return PLACEHOLDER.matcher(text).replaceAll(found -> Matcher.quoteReplacement(variables.getOrDefault(found.group(1), found.group())));
    }

    /** Like {@link #fillText}, for a value of a recipe. A text that is nothing but a number afterwards becomes one. */
    static @NotNull Object fill(@NotNull String text, @NotNull Map<String, String> variables) {
        String filled = fillText(text, variables);
        if (!PLACEHOLDER.matcher(text.strip()).matches()) return filled;
        if (filled.matches("-?\\d{1,9}")) return Integer.valueOf(filled);
        return filled.matches("-?\\d{1,9}\\.\\d+") ? Double.valueOf(filled) : filled;
    }

    static void requireKnown(@NotNull String text, boolean regional) {
        Matcher matcher = PLACEHOLDER.matcher(text);
        while (matcher.find()) {
            if (!regional) throw new IllegalArgumentException("'" + matcher.group() + "' only works in recipes with a regional section.");
            if (!VARIABLES.contains(matcher.group(1))) throw new IllegalArgumentException("Unknown variable '" + matcher.group() + "'.");
        }
    }
}
