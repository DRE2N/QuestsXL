package de.erethon.hermes;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BalanceSnapshotPagerTest {

    private static final Map<String, Object> SPELLBOOK =
            Map.of("plugin", "Spellbook", "id", "spellbookSpells", "kind", "spell");
    private static final Map<String, Object> AETHER =
            Map.of("plugin", "Aether", "id", "aetherMobs", "kind", "mob");

    @Test
    void pluginFilterRejectsOtherSchemasBeforeTheirFilesAreRead() {
        Map<String, Object> spell = row("shadow/ShadowStrike.yml", "players", 10, true);

        assertTrue(BalanceSnapshotPager.matchesForTest(SPELLBOOK, spell, Map.of("plugin", "spellbook")));
        assertFalse(BalanceSnapshotPager.matchesForTest(AETHER, spell, Map.of("plugin", "spellbook")));
    }

    @Test
    void searchMatchesFileMetadataAndRejectsUnrelatedFiles() {
        assertTrue(BalanceSnapshotPager.matchesForTest(SPELLBOOK,
                row("shadow/ShadowStrike.yml", "players", 10, true), Map.of("search", "shadow")));
        assertFalse(BalanceSnapshotPager.matchesForTest(SPELLBOOK,
                row("warrior/HeavyBlow.yml", "players", 10, true), Map.of("search", "shadow")));
    }

    @Test
    void rowFiltersApplyBeforeValuesAreReturned() {
        Map<String, Object> row = row("shadow/ShadowStrike.yml", "players", 10, true);

        assertTrue(BalanceSnapshotPager.matchesForTest(SPELLBOOK, row,
                Map.of("side", "players", "level", "10", "modeled", "modeled")));
        assertFalse(BalanceSnapshotPager.matchesForTest(SPELLBOOK, row, Map.of("side", "entities")));
        assertFalse(BalanceSnapshotPager.matchesForTest(SPELLBOOK, row, Map.of("level", "2")));
        assertFalse(BalanceSnapshotPager.matchesForTest(SPELLBOOK, row, Map.of("modeled", "unmodeled")));
    }

    private static Map<String, Object> row(String path, String side, int level, boolean modeled) {
        return Map.ofEntries(
                Map.entry("plugin", "Spellbook"),
                Map.entry("type", "spellbookSpells"),
                Map.entry("kind", "spell"),
                Map.entry("path", path),
                Map.entry("group", "shadow"),
                Map.entry("field", "coefficients.players.damage"),
                Map.entry("label", "damage"),
                Map.entry("category", "offense"),
                Map.entry("side", side),
                Map.entry("level", level),
                Map.entry("modeled", modeled)
        );
    }
}
