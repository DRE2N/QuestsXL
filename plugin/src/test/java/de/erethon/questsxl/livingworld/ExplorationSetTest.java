package de.erethon.questsxl.livingworld;

import de.erethon.questsxl.common.script.QTranslatable;
import org.bukkit.Location;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ExplorationSetTest {

    @Test
    void completionRequiresEveryProgressEntryAndIgnoresLootOnlyEntries() {
        ExplorationSet set = new ExplorationSet("set");
        Explorable first = new TestExplorable("first", true);
        Explorable second = new TestExplorable("second", true);
        Explorable loot = new TestExplorable("loot", false);
        set.addExplorable(first);
        set.addExplorable(second);
        set.addExplorable(loot);

        assertFalse(set.isCompleted(null));
        assertFalse(set.isCompleted(Set.of(new CompletedExplorable(set, first, 1))));
        assertTrue(set.isCompleted(Set.of(
                new CompletedExplorable(set, first, 1),
                new CompletedExplorable(set, second, 2))));
    }

    @Test
    void reparentingRemovesTheOldChildLink() {
        ExplorationSet firstParent = new ExplorationSet("first");
        ExplorationSet secondParent = new ExplorationSet("second");
        ExplorationSet child = new ExplorationSet("child");

        child.setParent(firstParent);
        child.setParent(secondParent);

        assertFalse(firstParent.getChildren().contains(child));
        assertTrue(secondParent.getChildren().contains(child));
        assertSame(secondParent, child.parent());
    }

    private record TestExplorable(String id, boolean countsForProgress) implements Explorable {
        @Override public QTranslatable displayName() { return QTranslatable.fromString(id); }
        @Override public Location location() { return new Location(null, 0, 0, 0); }
    }
}
