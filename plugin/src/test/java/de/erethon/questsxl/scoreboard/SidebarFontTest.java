package de.erethon.questsxl.scoreboard;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SidebarFontTest {
    @Test
    void appendedTextDoesNotInheritTheIconFont() {
        Component heading = SidebarFont.symbol(SidebarFont.Symbol.QUEST, true)
                .append(Component.text(" Farm Crops"));
        assertNull(heading.font());
        assertEquals(Key.key("questsxl", "sidebar"), heading.children().getFirst().font());
        assertNull(heading.children().getLast().font());

        Component progress = SidebarFont.progress(true, 6, 100, true);
        assertNull(progress.font());
        assertEquals(1, progress.children().size());
    }

    @Test
    void theKindOfQuestFollowsItsName() {
        Component heading = SidebarFont.heading(Component.text("[Daily] Cut Wood"), TextColor.color(0x7FD99A));
        assertEquals("Cut Wood  Daily", PlainTextComponentSerializer.plainText().serialize(heading));
        assertEquals("Harvest", PlainTextComponentSerializer.plainText().serialize(
                SidebarFont.heading(Component.text("Harvest"), TextColor.color(0x7FD99A))));
    }

    @Test
    void wrapsWithoutLosingWordsOrSplittingTheCounter() {
        String text = "Clear the rats by the village granary (0/5)";
        var rows = SidebarText.wrap(text);
        assertEquals(text, String.join(" ", rows));
        org.junit.jupiter.api.Assertions.assertTrue(rows.size() > 1 && rows.getLast().endsWith("(0/5)"));
        String token = "W".repeat(55);
        assertEquals(token, String.join("", SidebarText.wrap(token)));
        assertEquals(java.util.List.of("one", "two"), SidebarText.wrap("one\ntwo"));
    }
}
