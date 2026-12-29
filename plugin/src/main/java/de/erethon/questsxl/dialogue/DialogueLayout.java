package de.erethon.questsxl.dialogue;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.util.HSVLike;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Sets the painted dialogue panel as one line of the action bar. Every row of text has fonts of its own that draw it at
 * the right height; tools/dialogue_art.py writes them. The color of a text is not a color but its {@link Ink} and the
 * tick at which it appears, which hecate:dialogue.glsl turns into letters that fade in one after the other.
 */
final class DialogueLayout {

    /** Same order as in dialogue.glsl. */
    enum Ink {
        BODY, GOLD, QUIET, BRIGHT, WARNING, GREEN, BLUE, ART;

        /** The ink for a color that an author chose. */
        static @NotNull Ink near(@Nullable TextColor color) {
            if (color == null) return BODY;
            HSVLike hsv = color.asHSV();
            if (hsv.s() < 0.2) return hsv.v() > 0.97 ? BRIGHT : hsv.v() > 0.85 ? BODY : QUIET;
            double hue = hsv.h() * 360;
            return hue < 25 || hue > 300 ? WARNING : hue < 70 ? GOLD : hue < 170 ? GREEN : BLUE;
        }
    }

    /** Which gap a row has below it. Same names as the fonts. */
    enum Part { NAME, NAME_HINT, LINE, TEXT, HINT }

    /** Text without a change of ink or weight. */
    record Run(@NotNull String text, @NotNull Ink ink, boolean bold) {
    }

    record Row(@NotNull List<Run> runs, double width) {
    }

    /** Measures text as the client draws it. */
    interface Metrics {
        double width(@NotNull String text, boolean bold);
    }

    static final int WIDTH = 360;
    static final int MARGIN = 14;
    static final int TEXT_WIDTH = WIDTH - 2 * MARGIN;
    /** Where the text of an answer starts, behind its number. */
    static final int ANSWER_INDENT = 14;
    static final int MIN_ROWS = 3;
    static final int MAX_ROWS = 12;
    static final int MOST_TEXT_ROWS = 3;
    /** Rows from the bottom that can be marked as selected. */
    static final int MARKED_ROWS = 8;
    /** How far the letters get in one tick, in GUI pixels. The shader has the same number. */
    static final double PACE = 11;

    private static final int COLOR_MARK = 0x010305;
    private static final int TICK_RANGE = 4096;
    private static final int LONG_AGO = 1000;
    private static final int PIECES = 5;
    private static final int PIECE = WIDTH / PIECES;
    private static final int MARK_PIECE = 70;
    private static final Key ART = Key.key("questsxl", "dialogue/art");

    private final StringBuilder spaces = new StringBuilder();
    private final List<Component> parts = new ArrayList<>();
    private final long now;
    private final int rows;

    /** @param rows how many rows of text the panel has */
    DialogueLayout(int rows, long now, long opened) {
        this.rows = rows;
        this.now = now;
        glyphs(ART, 0xE700 + (rows - MIN_ROWS) * PIECES, PIECE, 0, opened);
    }

    /** Marks a row as selected. */
    void mark(int row, long since) {
        int fromBottom = rows - 1 - row;
        if (fromBottom >= MARKED_ROWS) return;
        glyphs(Key.key("questsxl", "dialogue/mark" + fromBottom), 0xE7E0, MARK_PIECE, (WIDTH - PIECES * MARK_PIECE) / 2.0, since);
    }

    private void glyphs(Key font, int first, double width, double x, long since) {
        for (int piece = 0; piece < PIECES; piece++) {
            move(x + piece * width);
            // The client adds a pixel after every glyph
            add(Component.text(String.valueOf((char) (first + piece))).font(font).color(code(Ink.ART, since)));
            move(-(x + (piece + 1) * width + 1));
        }
    }

    /** Text that is there at once. */
    void text(@NotNull Part part, int row, double x, @NotNull Row text, @Nullable Ink override) {
        text(part, row, x, text, now - LONG_AGO, override);
    }

    /** @param appears the tick at which the text starts to appear at its left end */
    void text(@NotNull Part part, int row, double x, @NotNull Row text, long appears, @Nullable Ink override) {
        move(x);
        // The shader lets everything appear from the left edge of the panel at the same pace
        long start = appears - Math.round(x / PACE);
        for (Run run : text.runs()) {
            TextColor color = code(override != null ? override : run.ink(), start);
            add(Component.text(run.text()).font(Key.key("questsxl", "dialogue/" + part.name().toLowerCase(Locale.ROOT) + (rows - 1 - row) + (run.bold() ? "_bold" : ""))).color(color));
        }
        move(-(x + text.width()));
    }

    @NotNull Component build() {
        move(WIDTH);
        flush();
        return Component.empty().shadowColor(ShadowColor.none()).children(parts);
    }

    private void add(Component part) {
        flush();
        parts.add(part);
    }

    private void move(double distance) {
        spaces.append(space(distance));
    }

    private void flush() {
        if (spaces.isEmpty()) return;
        parts.add(Component.text(spaces.toString()).font(ART));
        spaces.setLength(0);
    }

    /** Characters that only move on, in steps of a quarter pixel. */
    static @NotNull String space(double distance) {
        StringBuilder result = new StringBuilder();
        int quarters = (int) Math.round(distance * 4);
        int whole = Math.floorDiv(quarters, 4), rest = Math.floorMod(quarters, 4);
        int base = whole < 0 ? 0xE610 : 0xE600;
        int left = Math.abs(whole);
        for (int bit = 8; bit >= 0; bit--) {
            while (left >= 1 << bit) {
                result.append((char) (base + bit));
                left -= 1 << bit;
            }
        }
        if ((rest & 1) != 0) result.append('\ue620');
        if ((rest & 2) != 0) result.append('\ue621');
        return result.toString();
    }

    private TextColor code(Ink ink, long start) {
        return TextColor.color(code(ink, start, now));
    }

    /** Three bits for the ink and twelve for the tick, above the three bits of every channel that mark such a color. */
    static int code(@NotNull Ink ink, long start, long now) {
        long tick = Math.max(start, now - LONG_AGO);
        // The clock of the shader starts again every day
        int bits = ink.ordinal() << 12 | (int) (Math.floorMod(tick, 24000L) % TICK_RANGE);
        return (bits >> 10 & 31) << 19 | (bits >> 5 & 31) << 11 | (bits & 31) << 3 | COLOR_MARK;
    }

    static @NotNull List<Row> wrap(@NotNull Component text, double width, @NotNull Metrics metrics) {
        List<Run> runs = new ArrayList<>();
        collect(text, Style.empty(), runs);
        List<Row> rows = new ArrayList<>();
        List<Run> row = new ArrayList<>();
        double used = 0;
        // Words can consist of several runs, such as a colored name followed by a comma
        for (List<Run> word : words(runs)) {
            boolean newline = word.size() == 1 && word.getFirst().text().equals("\n");
            boolean space = word.size() == 1 && word.getFirst().text().equals(" ");
            double wide = newline ? 0 : width(word, metrics);
            if (newline || !space && !row.isEmpty() && used + wide > width) {
                rows.add(row(row, metrics));
                row = new ArrayList<>();
                used = 0;
                if (newline) continue;
            }
            if (space && row.isEmpty()) continue;
            while (wide > width) {
                Run first = word.getFirst();
                int fits = 1;
                while (fits < first.text().length() && metrics.width(first.text().substring(0, fits + 1), first.bold()) <= width) fits++;
                rows.add(row(List.of(new Run(first.text().substring(0, fits), first.ink(), first.bold())), metrics));
                List<Run> rest = new ArrayList<>(word.subList(1, word.size()));
                if (fits < first.text().length()) rest.addFirst(new Run(first.text().substring(fits), first.ink(), first.bold()));
                word = rest;
                wide = width(word, metrics);
            }
            row.addAll(word);
            used += wide;
        }
        if (!row.isEmpty() || rows.isEmpty()) rows.add(row(row, metrics));
        return rows;
    }

    private static List<List<Run>> words(List<Run> runs) {
        List<List<Run>> words = new ArrayList<>();
        List<Run> word = new ArrayList<>();
        for (Run run : runs) {
            StringBuilder letters = new StringBuilder();
            for (char letter : run.text().toCharArray()) {
                if (!Character.isWhitespace(letter)) {
                    letters.append(letter);
                    continue;
                }
                if (!letters.isEmpty()) word.add(new Run(letters.toString(), run.ink(), run.bold()));
                letters.setLength(0);
                if (!word.isEmpty()) words.add(word);
                word = new ArrayList<>();
                words.add(List.of(new Run(letter == '\n' ? "\n" : " ", run.ink(), run.bold())));
            }
            if (!letters.isEmpty()) word.add(new Run(letters.toString(), run.ink(), run.bold()));
        }
        if (!word.isEmpty()) words.add(word);
        return words;
    }

    /** Joins neighbours that look the same and drops the space at the end. */
    private static Row row(List<Run> runs, Metrics metrics) {
        List<Run> joined = new ArrayList<>();
        int end = runs.size();
        while (end > 0 && runs.get(end - 1).text().isBlank()) end--;
        for (Run run : runs.subList(0, end)) {
            Run last = joined.isEmpty() ? null : joined.getLast();
            if (last != null && last.ink() == run.ink() && last.bold() == run.bold()) {
                joined.set(joined.size() - 1, new Run(last.text() + run.text(), run.ink(), run.bold()));
            } else {
                joined.add(run);
            }
        }
        return new Row(joined, width(joined, metrics));
    }

    private static double width(List<Run> runs, Metrics metrics) {
        return runs.stream().mapToDouble(run -> metrics.width(run.text(), run.bold())).sum();
    }

    private static void collect(Component part, Style inherited, List<Run> runs) {
        Style style = part.style().merge(inherited, Style.Merge.Strategy.IF_ABSENT_ON_TARGET);
        String content = part instanceof TextComponent text ? text.content()
                : PlainTextComponentSerializer.plainText().serialize(part.children(List.of()));
        if (!content.isEmpty()) runs.add(new Run(content, Ink.near(style.color()), style.decoration(TextDecoration.BOLD) == TextDecoration.State.TRUE));
        for (Component child : part.children()) collect(child, style, runs);
    }

    static @NotNull Row plain(@NotNull String text, @NotNull Ink ink, boolean bold, @NotNull Metrics metrics) {
        return row(Arrays.asList(new Run(text, ink, bold)), metrics);
    }
}
