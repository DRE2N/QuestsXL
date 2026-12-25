package de.erethon.hermes;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HermesBalanceServiceTest {

    private final HermesBalanceService service = new HermesBalanceService(null, null);

    @Test
    void extractsDirectAndNamedSpellbookCoefficientsWithSeparateSides() throws Exception {
        List<Map<String, Object>> rows = service.extractForTest(schema("Spellbook", "spell", "spellbook"),
                "spellbookSpells", "warrior/Test.yml", """
                        cooldown: 40
                        coefficients:
                          players:
                            damage:
                              minecraft:advantage_physical: 1.5
                          entities:
                            minecraft:advantage_physical: 2.0
                        """);

        assertTrue(rows.stream().anyMatch(row -> "players".equals(row.get("side"))
                && number(row) == 1.5 && derived(row).containsKey("perSecond")));
        assertTrue(rows.stream().anyMatch(row -> "entities".equals(row.get("side"))
                && number(row) == 2.0));
    }

    @Test
    void countsTheCooldownOfSkillsInSeconds() throws Exception {
        List<Map<String, Object>> rows = service.extractForTest(schema("Spellbook", "spell", "spellbook"),
                "spellbookSpells", "warrior/Test.yml", """
                        cooldown: 4
                        coefficients:
                          players:
                            damage:
                              minecraft:advantage_physical: 1.5
                        """);

        Map<String, Object> damage = rows.stream().filter(row -> derived(row).containsKey("perSecond")).findFirst().orElseThrow();
        assertEquals(((Number) derived(damage).get("output")).doubleValue() / 4, ((Number) derived(damage).get("perSecond")).doubleValue(), 1e-9);
        assertEquals("seconds", rows.stream().filter(row -> "cooldown".equals(row.get("field"))).findFirst().orElseThrow().get("unit"));
    }

    @Test
    void extractsStaticLeveledAndEncodedAetherValues() throws Exception {
        List<Map<String, Object>> rows = service.extractForTest(schema("Aether", "mob", "aether"),
                "aetherMobs", "bandits/Test.yml", """
                        attributes:
                          0:
                            id: max_health
                            value: 120
                        leveling:
                          10:
                            attributes:
                              0:
                                id: advantage_physical
                                min: 20
                                max: 30
                        ai:
                          goals:
                            - "1;melee_attack;1.2;true"
                        """);

        assertTrue(rows.stream().anyMatch(row -> "max_health".equals(row.get("attribute"))
                && number(row) == 120));
        assertTrue(rows.stream().anyMatch(row -> Integer.valueOf(10).equals(row.get("level"))
                && number(row) == 20));
        assertTrue(rows.stream().anyMatch(row -> String.valueOf(row.get("field")).contains("ai.goals")
                && Boolean.FALSE.equals(row.get("modeled"))));
    }

    @Test
    void extractsHecateNumericFieldsWithoutInventingFormulas() throws Exception {
        List<Map<String, Object>> rows = service.extractForTest(schema("Hecate", "traitline", "numeric"),
                "hecateTraitlines", "Test.yml", """
                        healthBonus: 100
                        damageMultiplier: 1.2
                        displayOrder: 3
                        """);

        assertEquals(2, rows.size());
        assertFalse(derived(rows.getFirst()).containsKey("perSecond"));
    }

    @Test
    void extractsEditableItemPatchModifiersAndConsumables() throws Exception {
        List<Map<String, Object>> rows = service.extractForTest(schema("Hephaestus", "item", "hephaestusItem"),
                "hephaestusItems", "erethon/test.yml", """
                        key: erethon:test
                        tags:
                          - equipment.weapon
                        patch: |-
                          {
                            "minecraft:attribute_modifiers": [
                              {"type": "minecraft:attack_damage", "amount": 8.0}
                            ],
                            "minecraft:food": {"nutrition": 6, "saturation": 4.0}
                          }
                        """);

        assertTrue(rows.stream().anyMatch(row -> "minecraft:attack_damage".equals(row.get("attribute"))
                && Boolean.TRUE.equals(row.get("editable"))));
        assertTrue(rows.stream().anyMatch(row -> "food.nutrition".equals(row.get("field"))));
    }

    private static Map<String, Object> schema(String plugin, String kind, String extractor) {
        return Map.of("plugin", plugin, "kind", kind, "extractors", List.of(extractor));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> derived(Map<String, Object> row) {
        return (Map<String, Object>) row.get("derived");
    }

    private static double number(Map<String, Object> row) {
        return ((Number) row.get("value")).doubleValue();
    }
}
