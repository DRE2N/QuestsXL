package de.erethon.questsxl.scoreboard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

final class SidebarText {
    // Body font advances in thousandths of an em, ASCII 32..126 at size 10.
    private static final int LIMIT = 10500;
    private static final int[] WIDTHS = {
            165, 256, 280, 516, 428, 824, 694, 166, 288, 306, 374, 480, 229, 307, 229, 287,
            528, 344, 455, 412, 481, 418, 470, 417, 474, 470, 229, 229, 480, 480, 480, 331,
            825, 578, 537, 520, 646, 482, 434, 600, 684, 268, 310, 547, 416, 789, 683, 635,
            520, 639, 555, 472, 490, 626, 564, 893, 594, 528, 528, 288, 287, 288, 424, 450,
            389, 462, 514, 385, 518, 461, 303, 487, 520, 242, 265, 456, 247, 800, 516, 491,
            509, 510, 323, 370, 319, 510, 423, 674, 435, 427, 412, 288, 314, 288, 480
    };

    /** More than all players see at once, texts with a progress or distance come and go. */
    private static final int CACHED_TEXTS = 2000;

    /** The sidebar asks for the same rows on every update. Main thread only. */
    private static final Map<Text, List<Component>> CACHE = new HashMap<>();

    private record Text(Component prefix, TextComponent name, String text, TextColor color) { }

    static List<Component> heading(Component prefix, TextComponent name) {
        return cached(new Text(prefix, name, null, null), () -> buildHeading(prefix, name));
    }

    static List<Component> rows(Component prefix, String text, TextColor color) {
        return cached(new Text(prefix, null, text, color), () -> buildRows(prefix, text, color));
    }

    private static List<Component> cached(Text key, Supplier<List<Component>> rows) {
        List<Component> known = CACHE.get(key);
        if (known == null) {
            if (CACHE.size() >= CACHED_TEXTS) CACHE.clear();
            known = List.copyOf(rows.get());
            CACHE.put(key, known);
        }
        return known;
    }

    private static List<Component> buildHeading(Component prefix, TextComponent name) {
        List<Component> rows = buildRows(prefix, name.content(), name.color());
        for (Component kind : name.children()) {
            if (kind instanceof TextComponent label) {
                Component last = rows.getLast();
                String tail = ((TextComponent) last.children().getLast()).content();
                if (width(tail + label.content()) <= LIMIT) {
                    rows.set(rows.size() - 1, last.append(kind));
                } else {
                    rows.addAll(buildRows(Component.text("   "), label.content(), label.color()));
                }
            }
        }
        return rows;
    }

    private static List<Component> buildRows(Component prefix, String text, TextColor color) {
        List<Component> result = new ArrayList<>();
        for (String line : wrap(text)) {
            Component indent = result.isEmpty() ? prefix : Component.text("   ");
            result.add(Component.empty().append(indent).append(Component.text(line, color)));
        }
        return result;
    }

    static List<String> wrap(String text) {
        List<String> rows = new ArrayList<>();
        for (String paragraph : text.split("\\R")) {
            StringBuilder line = new StringBuilder();
            int used = 0;
            for (String word : paragraph.strip().split("\\s+")) {
                if (!line.isEmpty() && used + WIDTHS[0] + width(word) > LIMIT) {
                    rows.add(line.toString());
                    line.setLength(0);
                    used = 0;
                }
                if (!line.isEmpty()) {
                    line.append(' ');
                    used += WIDTHS[0];
                }
                for (int i = 0; i < word.length();) {
                    int cp = word.codePointAt(i);
                    int advance = advance(cp);
                    if (used + advance > LIMIT) {
                        rows.add(line.toString());
                        line.setLength(0);
                        used = 0;
                    }
                    line.appendCodePoint(cp);
                    used += advance;
                    i += Character.charCount(cp);
                }
            }
            if (!line.isEmpty()) rows.add(line.toString());
        }
        if (rows.isEmpty()) rows.add("");
        return rows;
    }

    private static int width(String text) {
        return text.codePoints().map(SidebarText::advance).sum();
    }

    private static int advance(int cp) {
        return cp >= 32 && cp <= 126 ? WIDTHS[cp - 32] : cp < 256 ? 600 : 1000;
    }
}
