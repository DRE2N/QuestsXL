package de.erethon.hermes;

import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Checks the attributeCurves of a Hecate class with the rules Hecate applies when it loads them. */
final class ClassCurveValidator {

    private ClassCurveValidator() {
    }

    static List<String> validate(ConfigurationSection config, Predicate<NamespacedKey> knownAttribute, int maxLevel) {
        ConfigurationSection curves = config.getConfigurationSection("attributeCurves");
        if (curves == null) {
            return config.contains("attributeCurves") ? List.of("Expected an attributeCurves section.") : List.of();
        }
        List<String> problems = new ArrayList<>();
        for (String name : curves.getKeys(false)) {
            NamespacedKey key = NamespacedKey.fromString(name);
            if (key == null || !knownAttribute.test(key)) {
                problems.add("attributeCurves uses unknown attribute '" + name + "'.");
                continue;
            }
            ConfigurationSection curve = curves.getConfigurationSection(name);
            if (curve == null || !isValid(curve, key.getKey().equals("max_health"), maxLevel)) {
                problems.add("Invalid base, multiplier, growth, or exponent for " + name + ".");
            }
        }
        return problems;
    }

    private static boolean isValid(ConfigurationSection curve, boolean health, int maxLevel) {
        double base = curve.getDouble("base", Double.NaN);
        double multiplier = curve.contains("multiplier") ? curve.getDouble("multiplier", Double.NaN) : 1.0;
        double growth = curve.getDouble("growth", Double.NaN);
        double exponent = curve.getDouble("exponent", Double.NaN);
        double start = base * multiplier;
        return Double.isFinite(start) && base >= 0 && multiplier > 0 && (!health || start > 0)
                && Double.isFinite(growth) && growth >= 0 && Double.isFinite(exponent) && exponent > 0
                && Double.isFinite(start * Math.pow(1.0 + growth * (maxLevel - 1), exponent));
    }
}
