package de.erethon.hermes;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClassCurveValidatorTest {

    @Test
    void acceptsClassesWithAndWithoutCurves() throws Exception {
        assertEquals(List.of(), validate("color: '#ffffff'"));
        assertEquals(List.of(), validate("""
                attributeCurves:
                  "minecraft:max_health": {base: 71.4, multiplier: 1.2, growth: 0.028, exponent: 1.15}
                  "minecraft:stat_crit_chance": {base: 0, growth: 0, exponent: 1}
                """));
    }

    @Test
    void reportsEveryBrokenCurve() throws Exception {
        assertEquals(List.of(
                "Invalid base, multiplier, growth, or exponent for minecraft:max_health.",
                "Invalid base, multiplier, growth, or exponent for minecraft:stat_crit_chance.",
                "Invalid base, multiplier, growth, or exponent for minecraft:stat_energy.",
                "attributeCurves uses unknown attribute 'minecraft:strength'."), validate("""
                attributeCurves:
                  "minecraft:max_health": {base: 0, growth: 0.1, exponent: 1}
                  "minecraft:stat_crit_chance": {base: 5, multiplier: 0, growth: 0.1, exponent: 1}
                  "minecraft:stat_energy": {base: 5, growth: 0.1}
                  "minecraft:strength": {base: 5, growth: 0.1, exponent: 1}
                """));
        assertEquals(List.of("Expected an attributeCurves section."), validate("attributeCurves: 5"));
    }

    private static List<String> validate(String yaml) throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(yaml);
        return ClassCurveValidator.validate(config, key -> !key.getKey().equals("strength"), 20);
    }
}
