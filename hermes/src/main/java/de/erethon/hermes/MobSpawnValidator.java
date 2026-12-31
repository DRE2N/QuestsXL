package de.erethon.hermes;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Checks Aether's mob-spawns.yml: which monsters live in a region or biome. */
final class MobSpawnValidator {

    private MobSpawnValidator() {
    }

    /** Regions, biomes and mobs are not checked if none are known, for example because their plugin is missing. */
    static List<String> validate(ConfigurationSection config, Set<String> regions, Set<String> biomes, Predicate<String> knownMob) {
        List<String> problems = new ArrayList<>();
        check(config, "regions", "Region", regions, knownMob, problems);
        check(config, "biomes", "Biome", biomes, knownMob, problems);
        return problems;
    }

    /** Mobs that are listed but never appear, because only monsters do. */
    static List<String> notMonsters(ConfigurationSection config, Predicate<String> otherMob) {
        List<String> problems = new ArrayList<>();
        for (String type : List.of("regions", "biomes")) {
            ConfigurationSection places = config.getConfigurationSection(type);
            if (places == null) continue;
            for (String place : places.getKeys(false)) {
                ConfigurationSection mobs = places.getConfigurationSection(place + ".mobs");
                if (mobs == null) continue;
                mobs.getKeys(false).stream().filter(otherMob).forEach(mob -> problems.add(place + ": '" + mob + "' is not a monster and never appears."));
            }
        }
        return problems;
    }

    private static void check(ConfigurationSection config, String type, String label, Set<String> known, Predicate<String> knownMob, List<String> problems) {
        if (!config.contains(type)) return;
        ConfigurationSection places = config.getConfigurationSection(type);
        if (places == null) {
            problems.add("'" + type + "' must be a list of names with their monsters.");
            return;
        }
        for (String name : places.getKeys(false)) {
            String prefix = label + " '" + name + "'";
            if (!known.isEmpty() && !known.contains(name)) problems.add(prefix + " does not exist.");
            ConfigurationSection place = places.getConfigurationSection(name);
            if (place == null) {
                problems.add(prefix + " has no settings.");
                continue;
            }
            if (place.contains("spawnChance") && !(place.get("spawnChance") instanceof Number share && share.doubleValue() >= 0 && share.doubleValue() <= 1)) {
                problems.add(prefix + ": spawnChance must be from 0 to 1.");
            }
            if (place.contains("underground")) {
                if (type.equals("regions")) problems.add(prefix + ": Only biomes can be underground.");
                else if (!place.isBoolean("underground")) problems.add(prefix + ": underground must be true or false.");
            }
            if (!place.contains("mobs")) continue;
            ConfigurationSection mobs = place.getConfigurationSection("mobs");
            if (mobs == null) {
                problems.add(prefix + ": 'mobs' must be a list of mobs with their weights.");
                continue;
            }
            for (String mob : mobs.getKeys(false)) {
                if (!knownMob.test(mob)) problems.add(prefix + ": The mob '" + mob + "' does not exist.");
                if (!(mobs.get(mob) instanceof Integer weight) || weight < 1) problems.add(prefix + ": The weight of '" + mob + "' must be a whole number of at least 1.");
            }
        }
    }
}
