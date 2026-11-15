package de.erethon.questsxl.livingworld.defense;

import de.erethon.questsxl.location.NamedLocation;
import de.erethon.questsxl.common.doc.QParamDoc;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Function;

/** The same deterministic planner is used by the live objective and the Hermes dry run. */
public record DefensePlan(int seed, int deadlineSeconds, int lossLimit, int killGoal,
                          List<Spawn> defenders, List<Wave> waves) {
    public record Spawn(String mob, String point, int level) {}
    public record Wave(int atSeconds, List<Spawn> attackers) {}

    public record Definition(
            @QParamDoc(catalog = "aether.mobs", multiple = true, required = true) List<String> attackers,
            @QParamDoc(catalog = "qxl.locations", multiple = true, required = true) List<String> approaches,
            @QParamDoc(catalog = "aether.mobs", multiple = true, required = true) List<String> defenders,
            @QParamDoc(catalog = "qxl.locations", multiple = true, required = true) List<String> defensePoints,
            @QParamDoc(catalog = "qxl.locations") String rallyPoint,
            @QParamDoc(def = "3") int defenderCount,
            @QParamDoc(def = "2") int lossLimit,
            @QParamDoc(def = "4") int waves,
            @QParamDoc(def = "5", unit = "seconds") int firstWaveSeconds,
            @QParamDoc(def = "15", unit = "seconds") int intervalSeconds,
            @QParamDoc(def = "90", unit = "seconds") int deadlineSeconds,
            @QParamDoc(def = "3") int minPerWave,
            @QParamDoc(def = "5") int maxPerWave,
            @QParamDoc(def = "5") int minLevel,
            @QParamDoc(def = "6") int maxLevel,
            @QParamDoc(description = "Optional fixed seed. Leave empty for a new seed each run.") Integer seed) {
        public int minimumKills() {
            return waves * minPerWave;
        }

        public int maximumKills() {
            return waves * maxPerWave;
        }

        public DefensePlan plan(int runSeed) {
            Random random = new Random(runSeed);
            List<Spawn> allies = new ArrayList<>();
            for (int i = 0; i < defenderCount; i++) {
                allies.add(new Spawn(pick(defenders, random), defensePoints.get(i % defensePoints.size()), -1));
            }
            List<Wave> planned = new ArrayList<>();
            int killGoal = 0;
            for (int i = 0; i < waves; i++) {
                String approach = pick(approaches, random);
                int count = random.nextInt(minPerWave, maxPerWave + 1);
                List<Spawn> wave = new ArrayList<>(count);
                for (int j = 0; j < count; j++) {
                    wave.add(new Spawn(pick(attackers, random), approach, random.nextInt(minLevel, maxLevel + 1)));
                }
                killGoal += count;
                planned.add(new Wave(firstWaveSeconds + i * intervalSeconds, List.copyOf(wave)));
            }
            return new DefensePlan(runSeed, deadlineSeconds, lossLimit, killGoal, List.copyOf(allies), List.copyOf(planned));
        }

        public void validateSite(NamedLocation center, double range, Function<String, NamedLocation> resolve) {
            if (!Double.isFinite(range) || range < 1) throw invalid("", "The event range must be positive.");
            checkPoints("approaches", approaches, center, range, resolve);
            checkPoints("defensePoints", defensePoints, center, range, resolve);
            if (rallyPoint != null) checkPoints("rallyPoint", List.of(rallyPoint), center, range, resolve);
        }
    }

    public static Definition read(ConfigurationSection config) {
        if (config == null) throw invalid("", "Timed defense requires a YAML section.");
        List<String> attackers = ids(config, "attackers");
        List<String> approaches = ids(config, "approaches");
        List<String> defenders = ids(config, "defenders");
        List<String> defensePoints = ids(config, "defensePoints");
        String rallyPoint = config.getString("rallyPoint");
        if (rallyPoint != null && rallyPoint.isBlank()) rallyPoint = null;
        int defenderCount = integer(config, "defenderCount", 3, 1, 24);
        int lossLimit = integer(config, "lossLimit", Math.min(2, defenderCount), 1, defenderCount);
        int waves = integer(config, "waves", 4, 1, 16);
        int first = integer(config, "firstWaveSeconds", 5, 0, 300);
        int interval = integer(config, "intervalSeconds", 15, 1, 300);
        int deadline = integer(config, "deadlineSeconds", 90, 1, 900);
        int min = integer(config, "minPerWave", 3, 1, 24);
        int max = integer(config, "maxPerWave", Math.max(5, min), min, 24);
        int minLevel = integer(config, "minLevel", 5, 1, 100);
        int maxLevel = integer(config, "maxLevel", Math.max(6, minLevel), minLevel, 100);
        Integer seed = config.contains("seed") ? integer(config, "seed", 0, Integer.MIN_VALUE, Integer.MAX_VALUE) : null;
        if (waves * max > 128) throw invalid("maxPerWave", "A defense may schedule at most 128 attackers.");
        if (first + (waves - 1) * interval >= deadline) {
            throw invalid("deadlineSeconds", "The final required wave must spawn before the deadline.");
        }
        if (config.contains("goal")) throw invalid("goal", "The kill goal is derived from the wave plan. Remove the goal override.");
        if (config.getBoolean("optional") || config.getBoolean("persistent")) {
            throw invalid("", "Timed defense must be a required, non-persistent objective.");
        }
        return new Definition(attackers, approaches, defenders, defensePoints, rallyPoint, defenderCount, lossLimit,
                waves, first, interval, deadline, min, max, minLevel, maxLevel, seed);
    }

    private static void checkPoints(String field, List<String> points, NamedLocation center, double range,
                                    Function<String, NamedLocation> resolve) {
        for (String point : points) {
            NamedLocation location;
            try {
                location = resolve.apply(point);
            } catch (IllegalArgumentException | IllegalStateException exception) {
                throw invalid(field, exception.getMessage());
            }
            if (location == null) throw invalid(field, "Unknown named location " + point + ".");
            if (center == null) continue;
            double x = location.x() - center.x();
            double y = location.y() - center.y();
            double z = location.z() - center.z();
            if (!center.world().equals(location.world()) || x * x + y * y + z * z > range * range) {
                throw invalid(field, "Location " + point + " must be in the event's world and range.");
            }
        }
    }

    private static List<String> ids(ConfigurationSection config, String field) {
        List<?> raw = config.getList(field, List.of());
        if (raw.isEmpty() || raw.size() > 32 || raw.stream().anyMatch(value -> !(value instanceof String text) || text.isBlank())) {
            throw invalid(field, "Choose between 1 and 32 non-empty asset IDs.");
        }
        return raw.stream().map(value -> ((String) value).trim()).distinct().toList();
    }

    private static int integer(ConfigurationSection config, String field, int fallback, int min, int max) {
        if (!config.contains(field)) return fallback;
        Object raw = config.get(field);
        if (!(raw instanceof Number number) || number.doubleValue() != number.intValue()
                || number.intValue() < min || number.intValue() > max) {
            throw invalid(field, "Enter a whole number between " + min + " and " + max + ".");
        }
        return number.intValue();
    }

    private static String pick(List<String> options, Random random) {
        return options.get(random.nextInt(options.size()));
    }

    private static InvalidDefinition invalid(String field, String message) {
        return new InvalidDefinition(field, message);
    }

    public static final class InvalidDefinition extends IllegalArgumentException {
        private final String field;

        private InvalidDefinition(String field, String message) {
            super(message);
            this.field = field;
        }

        public String field() {
            return field;
        }
    }
}
