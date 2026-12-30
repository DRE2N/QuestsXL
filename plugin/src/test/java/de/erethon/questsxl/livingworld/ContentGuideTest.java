package de.erethon.questsxl.livingworld;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ContentGuideTest {

    /** The hint is only built again when this value changes, so it must change with every other text. */
    @Test
    void theShownDistanceChangesExactlyWithItsText() {
        Map<Long, String> texts = new HashMap<>();
        Map<String, Long> values = new HashMap<>();
        for (double blocks = 0; blocks < 5000; blocks += 0.25) {
            String text = ContentGuide.distance(blocks);
            long shown = ContentGuide.shownDistance(blocks);
            assertEquals(text, texts.computeIfAbsent(shown, ignored -> text));
            assertEquals(shown, values.computeIfAbsent(text, ignored -> shown));
        }
    }
}
