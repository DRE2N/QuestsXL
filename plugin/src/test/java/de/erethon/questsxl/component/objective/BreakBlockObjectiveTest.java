package de.erethon.questsxl.component.objective;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BreakBlockObjectiveTest {

    @Test
    void onlyFullyGrownCropsCountAsHarvest() {
        assertTrue(BreakBlockObjective.isRipeCrop(Material.WHEAT, 7, 7));
        assertTrue(BreakBlockObjective.isRipeCrop(Material.BEETROOTS, 3, 3));
        assertFalse(BreakBlockObjective.isRipeCrop(Material.CARROTS, 6, 7));
    }

    @Test
    void ageIsNotRipenessForStackingPlants() {
        assertFalse(BreakBlockObjective.isRipeCrop(Material.CACTUS, 15, 15));
        assertFalse(BreakBlockObjective.isRipeCrop(Material.SUGAR_CANE, 15, 15));
    }
}
