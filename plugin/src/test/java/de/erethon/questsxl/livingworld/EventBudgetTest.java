package de.erethon.questsxl.livingworld;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EventBudgetTest {
    private static EventBudget read(String text) throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        return EventBudget.read(yaml);
    }

    @Test
    void tiersShareOneBudgetInsteadOfAddingUp() throws Exception {
        EventBudget budget = read("size: event\nlevel: 5\nherone: 150\nshares: {1: 30, 5: 100}");
        assertEquals(0, budget.share(0));
        assertEquals(30, budget.share(4));
        assertEquals(100, budget.share(50));
        assertEquals(45, budget.money(budget.share(1)));
        assertEquals(150, budget.money(budget.share(5)));
        assertThrows(IllegalArgumentException.class, () -> read("size: event\nlevel: 5\nshares: {1: 80, 5: 120}"));
    }
}
