package de.erethon.questsxl.livingworld.worldpoints;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Watchtowers, flight and riding courses, and the explorer titles, read from worldPoints.yml. */
public record WorldPointsConfig(@NotNull List<Title> titles, @NotNull Map<String, Watchtower> watchtowers,
                                @NotNull Map<String, Course> courses) {

    public static final WorldPointsConfig EMPTY = new WorldPointsConfig(List.of(), Map.of(), Map.of());
    public static final String ID_PATTERN = "[a-z0-9_]{1,40}";
    public static final double DEFAULT_TOWER_RADIUS = 4;
    public static final double DEFAULT_PANORAMA = 500;
    public static final double DEFAULT_GATE_RADIUS = 6;
    private static final int MIN_COURSE_POINTS = 2;

    public record Text(String en, String de) {
        public String get(boolean german) {
            return german ? de : en;
        }
    }

    /** Worn from this many found places, climbed watchtowers and finished courses on. */
    public record Title(int from, Text name) {}

    public record Watchtower(String id, Text name, boolean enabled, String world, Vector position, double radius,
                             double panorama, @Nullable String respawnPoint) {
        public @Nullable Location location() {
            return at(world, position);
        }
    }

    public enum CourseType { FLIGHT, RIDE }

    /** The first gate starts the course, the last one ends it. */
    public record Course(String id, Text name, boolean enabled, CourseType type, String world, double radius, int goodSeconds,
                         int maxSeconds, List<Vector> gates) {
        public Course {
            gates = List.copyOf(gates);
        }

        public @Nullable Location gate(int index) {
            return at(world, gates.get(index));
        }
    }

    private static @Nullable Location at(String world, Vector position) {
        World loaded = Bukkit.getWorld(world);
        return loaded == null ? null : position.toLocation(loaded);
    }

    public @Nullable Title title(int found) {
        Title best = null;
        for (Title title : titles) {
            if (title.from() <= found) best = title;
        }
        return best;
    }

    public @Nullable Title nextTitle(int found) {
        return titles.stream().filter(title -> title.from() > found).findFirst().orElse(null);
    }

    public @NotNull Collection<Watchtower> openWatchtowers() {
        return watchtowers.values().stream().filter(Watchtower::enabled).toList();
    }

    public @NotNull Collection<Course> openCourses() {
        return courses.values().stream().filter(Course::enabled).toList();
    }

    /** Skips entries with mistakes, so one bad entry never takes the others down. */
    public static @NotNull WorldPointsConfig load(@Nullable ConfigurationSection root) {
        if (root == null) return EMPTY;
        List<Title> titles = new ArrayList<>();
        for (Map<?, ?> entry : root.getMapList("titles")) {
            if (entry.get("from") instanceof Number from && entry.get("name") instanceof Map<?, ?> name
                    && text(name.get("en"), name.get("de")) instanceof Text text) {
                titles.add(new Title(from.intValue(), text));
            }
        }
        titles.sort(Comparator.comparingInt(Title::from));

        Map<String, Watchtower> towers = new LinkedHashMap<>();
        for (Map.Entry<String, ConfigurationSection> entry : entries(root, "watchtowers").entrySet()) {
            ConfigurationSection section = entry.getValue();
            if (!checkTower(entry.getKey(), section).isEmpty()) continue;
            String respawn = section.getString("respawnPoint", "");
            towers.put(entry.getKey(), new Watchtower(entry.getKey(), name(section), section.getBoolean("enabled", true),
                    section.getString("world", ""), vector(section.getString("position")),
                    section.getDouble("radius", DEFAULT_TOWER_RADIUS), section.getDouble("panorama", DEFAULT_PANORAMA),
                    respawn.isBlank() ? null : respawn));
        }
        Map<String, Course> courses = new LinkedHashMap<>();
        for (Map.Entry<String, ConfigurationSection> entry : entries(root, "courses").entrySet()) {
            ConfigurationSection section = entry.getValue();
            if (!checkCourse(entry.getKey(), section).isEmpty()) continue;
            courses.put(entry.getKey(), new Course(entry.getKey(), name(section), section.getBoolean("enabled", true),
                    CourseType.valueOf(section.getString("type", "").toUpperCase(java.util.Locale.ROOT)),
                    section.getString("world", ""), section.getDouble("radius", DEFAULT_GATE_RADIUS),
                    section.getInt("goodSeconds"), section.getInt("maxSeconds"),
                    section.getStringList("gates").stream().map(WorldPointsConfig::vector).toList()));
        }
        return new WorldPointsConfig(List.copyOf(titles), java.util.Collections.unmodifiableMap(towers),
                java.util.Collections.unmodifiableMap(courses));
    }

    public static @NotNull List<String> validate(@NotNull ConfigurationSection root) {
        List<String> errors = new ArrayList<>();
        int last = -1;
        int row = 0;
        for (Map<?, ?> entry : root.getMapList("titles")) {
            row++;
            if (!(entry.get("from") instanceof Number from) || from.intValue() < 0) {
                errors.add("titles: entry " + row + " needs a 'from' of 0 or more");
            } else if (from.intValue() <= last) {
                errors.add("titles: entry " + row + " must start later than the one before it");
            } else {
                last = from.intValue();
            }
            if (!(entry.get("name") instanceof Map<?, ?> name) || text(name.get("en"), name.get("de")) == null) {
                errors.add("titles: entry " + row + " needs an English and a German name");
            }
        }
        for (String key : List.of("watchtowers", "courses")) {
            ConfigurationSection parent = root.getConfigurationSection(key);
            if (parent == null) {
                if (root.contains(key) && root.get(key) != null && !(root.get(key) instanceof List<?> list && list.isEmpty())) {
                    errors.add(key + ": must be a list of entries with IDs");
                }
                continue;
            }
            for (String id : parent.getKeys(false)) {
                if (!parent.isConfigurationSection(id)) errors.add(key + "." + id + ": must be a section");
            }
        }
        entries(root, "watchtowers").forEach((id, section) -> errors.addAll(checkTower(id, section)));
        entries(root, "courses").forEach((id, section) -> errors.addAll(checkCourse(id, section)));
        return errors;
    }

    private static List<String> checkTower(String id, ConfigurationSection section) {
        List<String> errors = new ArrayList<>();
        String path = "watchtowers." + id;
        common(path, id, section, errors);
        if (vector(section.getString("position")) == null) errors.add(path + ": position must look like 'x, y, z'");
        range(path, "radius", section.getDouble("radius", DEFAULT_TOWER_RADIUS), 1, 20, errors);
        range(path, "panorama", section.getDouble("panorama", DEFAULT_PANORAMA), 50, 2000, errors);
        return errors;
    }

    private static List<String> checkCourse(String id, ConfigurationSection section) {
        List<String> errors = new ArrayList<>();
        String path = "courses." + id;
        common(path, id, section, errors);
        try {
            CourseType.valueOf(section.getString("type", "").toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            errors.add(path + ": type must be FLIGHT or RIDE");
        }
        range(path, "radius", section.getDouble("radius", DEFAULT_GATE_RADIUS), 2, 30, errors);
        List<String> gates = section.getStringList("gates");
        for (int i = 0; i < gates.size(); i++) {
            if (vector(gates.get(i)) == null) errors.add(path + ": gate " + (i + 1) + " must look like 'x, y, z'");
        }
        int good = section.getInt("goodSeconds");
        int max = section.getInt("maxSeconds");
        if (good < 5) errors.add(path + ": goodSeconds must be at least 5");
        if (max <= good || max > 1800) errors.add(path + ": maxSeconds must be longer than goodSeconds and at most 1800");
        if (section.getBoolean("enabled", true) && gates.size() < MIN_COURSE_POINTS) {
            errors.add(path + ": an open course needs at least " + MIN_COURSE_POINTS + " gates");
        }
        return errors;
    }

    private static void common(String path, String id, ConfigurationSection section, List<String> errors) {
        if (!id.matches(ID_PATTERN)) errors.add(path + ": ID may only contain lowercase letters, digits and underscores");
        if (name(section) == null) errors.add(path + ": needs an English and a German name");
        if (section.getString("world", "").isBlank()) errors.add(path + ": world is missing");
    }

    private static void range(String path, String key, double value, double min, double max, List<String> errors) {
        if (!(value >= min && value <= max)) {
            errors.add(path + ": " + key + " must be between " + (int) min + " and " + (int) max);
        }
    }

    private static Map<String, ConfigurationSection> entries(ConfigurationSection root, String key) {
        Map<String, ConfigurationSection> result = new LinkedHashMap<>();
        ConfigurationSection parent = root.getConfigurationSection(key);
        if (parent == null) return result;
        for (String id : parent.getKeys(false)) {
            ConfigurationSection section = parent.getConfigurationSection(id);
            if (section != null) result.put(id, section);
        }
        return result;
    }

    private static @Nullable Text name(ConfigurationSection section) {
        return text(section.get("name.en"), section.get("name.de"));
    }

    private static @Nullable Text text(@Nullable Object en, @Nullable Object de) {
        return en == null || de == null || en.toString().isBlank() || de.toString().isBlank()
                ? null : new Text(en.toString(), de.toString());
    }

    public static @Nullable Vector vector(@Nullable String text) {
        if (text == null) return null;
        String[] parts = text.split(",");
        if (parts.length != 3) return null;
        try {
            Vector vector = new Vector(Double.parseDouble(parts[0].trim()), Double.parseDouble(parts[1].trim()),
                    Double.parseDouble(parts[2].trim()));
            return Double.isFinite(vector.lengthSquared()) ? vector : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
