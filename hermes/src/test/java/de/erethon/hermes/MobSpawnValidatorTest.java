package de.erethon.hermes;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MobSpawnValidatorTest {

    @Test
    void acceptsRegionsAndBiomes() throws Exception {
        assertEquals(List.of(), validate("{}"));
        assertEquals(List.of(), validate("""
                regions:
                  Dorf: {spawnChance: 0.05, mobs: {Bandit: 1}}
                biomes:
                  erethon:coast: {underground: true, mobs: {Ghost: 4}}
                """));
    }

    @Test
    void onlyBiomesAreUnderground() throws Exception {
        assertEquals(List.of("Region 'Dorf': Only biomes can be underground.", "Biome 'erethon:coast': underground must be true or false."), validate("""
                regions:
                  Dorf: {underground: true}
                biomes:
                  erethon:coast: {underground: deep}
                """));
    }

    @Test
    void reportsEveryMistake() throws Exception {
        assertEquals(List.of(
                "Region 'Nowhere' does not exist.",
                "Region 'Nowhere': spawnChance must be from 0 to 1.",
                "Region 'Dorf': The mob 'Nobody' does not exist.",
                "Region 'Dorf': The weight of 'Bandit' must be a whole number of at least 1.",
                "Biome 'coast' does not exist."), validate("""
                regions:
                  Nowhere: {spawnChance: 1.5}
                  Dorf: {mobs: {Nobody: 1, Bandit: 0}}
                biomes:
                  coast: {mobs: {Ghost: 4}}
                """));
    }

    private static List<String> validate(String yaml) throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(yaml);
        return MobSpawnValidator.validate(config, Set.of("Dorf"), Set.of("erethon:coast"), Set.of("Bandit", "Ghost")::contains);
    }
}
