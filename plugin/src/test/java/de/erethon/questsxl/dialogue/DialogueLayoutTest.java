package de.erethon.questsxl.dialogue;

import de.erethon.questsxl.dialogue.DialogueInput.Action;
import de.erethon.questsxl.dialogue.DialogueInput.Kind;
import de.erethon.questsxl.dialogue.DialogueLayout.Ink;
import de.erethon.questsxl.dialogue.DialogueLayout.Metrics;
import de.erethon.questsxl.dialogue.DialogueLayout.Row;
import de.erethon.questsxl.dialogue.DialogueLayout.Run;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DialogueLayoutTest {

    private static final Metrics METRICS = (text, bold) -> text.length() * 4.75;

    @Test
    void numberKeysAndScrollingAreToldApart() {
        for (int key = 0; key < DialogueInput.KEYS; key++) {
            assertEquals(new Action(Kind.KEY, key), DialogueInput.read(DialogueInput.REST, key, false));
        }
        assertEquals(new Action(Kind.SCROLL, 1), DialogueInput.read(DialogueInput.REST, 7, false));
        assertEquals(new Action(Kind.SCROLL, -2), DialogueInput.read(DialogueInput.REST, 4, false));
        assertEquals(new Action(Kind.SCROLL, 1), DialogueInput.read(8, 0, false));
        // Nobody gives an answer by accident while the client changes the slot itself
        assertEquals(Kind.SCROLL, DialogueInput.read(2, 6, true).kind());
        assertNull(DialogueInput.read(3, 3, false));
    }

    /** The client centers the text by its width, so anything else would move the panel. */
    @Test
    void panelIsAlwaysEquallyWide() {
        DialogueLayout layout = new DialogueLayout(6, 5000, 4990);
        layout.mark(5, 4995);
        Row row = DialogueLayout.wrap(Component.text("Ein Bier, bitte."), 300, METRICS).getFirst();
        layout.text(DialogueLayout.Part.TEXT, 5, 28, row, 5000, null);
        layout.text(DialogueLayout.Part.TEXT, 5, 346 - row.width(), row, 5000, Ink.GOLD);
        double width = 0;
        for (Component part : layout.build().children()) {
            String content = ((TextComponent) part).content();
            if (!part.font().value().equals("dialogue/art")) {
                width += part.font().value().contains("mark") ? 71 : METRICS.width(content, false);
                continue;
            }
            for (char letter : content.toCharArray()) width += advance(letter);
        }
        assertEquals(DialogueLayout.WIDTH, width);
    }

    private static double advance(char letter) {
        if (letter >= 0xE700) return 73;
        if (letter == 0xE620) return 0.25;
        if (letter == 0xE621) return 0.5;
        return letter >= 0xE610 ? -(1 << letter - 0xE610) : 1 << letter - 0xE600;
    }

    @Test
    void wrapsLongTextAndKeepsColoredWordsTogether() {
        Component text = Component.text("Sprich mit ").append(Component.text("Iva", NamedTextColor.GOLD)).append(Component.text(", sie wartet."));
        List<Row> rows = DialogueLayout.wrap(text, 75, METRICS);
        assertEquals(List.of("Sprich mit Iva,", "sie wartet."), rows.stream()
                .map(row -> String.join("", row.runs().stream().map(Run::text).toList())).toList());
        assertEquals(Ink.GOLD, rows.getFirst().runs().get(1).ink());
        for (Row row : DialogueLayout.wrap(Component.text("Donaudampfschifffahrtsgesellschaft"), 75, METRICS)) assertTrue(row.width() <= 75);
    }
}
