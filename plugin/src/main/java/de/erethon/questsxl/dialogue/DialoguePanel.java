package de.erethon.questsxl.dialogue;

import de.erethon.questsxl.dialogue.DialogueLayout.Ink;
import de.erethon.questsxl.dialogue.DialogueLayout.Part;
import de.erethon.questsxl.dialogue.DialogueLayout.Row;
import de.erethon.rhea.RheaText;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** The painted panel at the bottom of the screen, drawn with the fonts of the Erethon resource pack. */
final class DialoguePanel implements DialogueView {

    private static final String TURN = "item.book.page_turn", SELECT = "ui.hud.bubble_pop";
    /** The client fades the action bar after 40 ticks. */
    private static final int REFRESH_TICKS = 25;
    private static final int OPEN_TICKS = 6;
    private static final int LINE_PAUSE = 3;
    private static final double GAP = 10;
    private static final long PAST = Long.MIN_VALUE / 2;

    private final Player player;
    private final Consumer<Component> actionBar;
    private final boolean german;
    /** Whether the player can end the dialogue at any time. */
    private final boolean leavable;
    private final long opened;

    private String sender = "";
    private List<List<Row>> pages = List.of();
    private List<List<List<Row>>> lines = List.of();
    private List<PanelAnswer> answers = List.of();
    private int rows;
    private int line;
    private int page;
    private boolean timed;
    private boolean known;
    private boolean asking;
    private int selected;
    private long started;
    /** Same as the start, but stays if the player skips the letters. */
    private long turned;
    private long marked = PAST;
    private long sent;
    private boolean hidden;

    /** @param rows the text, and the hint in a row of its own if it does not fit behind it */
    private record PanelAnswer(List<Row> rows, Row hint, boolean hintBelow) {
        private int height() {
            return rows.size() + (hintBelow ? 1 : 0);
        }
    }

    DialoguePanel(@NotNull Player player, @NotNull Consumer<Component> actionBar, boolean leavable) {
        this.player = player;
        this.actionBar = actionBar;
        this.leavable = leavable;
        german = player.locale().getLanguage().equals("de");
        opened = now();
        play(TURN, 0.5f, 0.8f);
    }

    /** What an answer means is smaller than the answer, and its font has no bold. */
    private static final int HINT_SIZE = 8;

    /** Reads the fonts once, which takes a moment. */
    private static final class Fonts {
        private static final RheaText TEXT = read("AlegreyaSans-Medium.ttf", 11), BOLD = read("AlegreyaSans-Bold.ttf", 11);
        private static final RheaText HINT = read("AlegreyaSans-Medium.ttf", HINT_SIZE);

        private static RheaText read(String name, int size) {
            return new RheaText(DialoguePanel.class.getResourceAsStream("/dialogue/" + name), size, 4);
        }

        private static double width(String text, boolean bold) {
            return (bold ? BOLD : TEXT).width(text, false);
        }

        private static double hintWidth(String text, boolean bold) {
            return HINT.width(text, false);
        }
    }

    /** Before the first dialogue, so that it starts without a pause. */
    static void prepare() {
        Fonts.width("A", true);
    }

    private long now() {
        return player.getWorld().getGameTime();
    }

    @Override
    public void begin(@NotNull Component sender, @NotNull List<Component> lines, @NotNull List<Answer> answers) {
        this.sender = PlainTextComponentSerializer.plainText().serialize(sender);
        this.answers = answers.stream().map(this::set).toList();
        asking = false;
        int answerRows = this.answers.stream().mapToInt(PanelAnswer::height).sum();
        int most = Math.clamp(DialogueLayout.MAX_ROWS - 1 - answerRows, 1, DialogueLayout.MOST_TEXT_ROWS);
        List<List<List<Row>>> set = new ArrayList<>();
        int textRows = 1;
        for (Component text : lines) {
            List<Row> wrapped = DialogueLayout.wrap(text, DialogueLayout.TEXT_WIDTH, Fonts::width);
            List<List<Row>> parts = new ArrayList<>();
            for (int from = 0; from < wrapped.size(); from += most) {
                parts.add(wrapped.subList(from, Math.min(wrapped.size(), from + most)));
            }
            for (List<Row> part : parts) textRows = Math.max(textRows, part.size());
            set.add(parts);
        }
        this.lines = set;
        rows = Math.clamp(1 + textRows + answerRows, DialogueLayout.MIN_ROWS, DialogueLayout.MAX_ROWS);
    }

    private PanelAnswer set(Answer answer) {
        double width = DialogueLayout.TEXT_WIDTH - DialogueLayout.ANSWER_INDENT;
        List<Row> text = DialogueLayout.wrap(answer.text(), width, Fonts::width);
        if (answer.hint() == null) return new PanelAnswer(text, null, false);
        String words = PlainTextComponentSerializer.plainText().serialize(answer.hint());
        // A hint has one row
        while (Fonts.hintWidth(words, false) > width) words = words.substring(0, words.length() - 2).stripTrailing() + "…";
        Row hint = DialogueLayout.plain(words, Ink.QUIET, false, Fonts::hintWidth);
        return new PanelAnswer(text, hint, text.getLast().width() + GAP + hint.width() > width);
    }

    @Override
    public void say(int line, boolean timed, boolean known) {
        this.line = line;
        this.timed = timed;
        this.known = known;
        pages = lines.get(line);
        turnTo(0);
        if (line > 0) play(TURN, 0.25f, 1.4f);
    }

    private void turnTo(int page) {
        this.page = page;
        started = Math.max(now(), opened + OPEN_TICKS);
        turned = started;
        draw();
    }

    /** When the last letter of the page is there. */
    private long ends() {
        if (known) return turned;
        long end = started;
        for (Row row : pages.get(page)) end += pace(row);
        return end;
    }

    private long reading() {
        int letters = 0;
        for (Row row : pages.get(page)) {
            for (DialogueLayout.Run run : row.runs()) letters += run.text().length();
        }
        return (long) (letters * TICKS_PER_LETTER);
    }

    private static long pace(Row row) {
        return (long) Math.ceil((DialogueLayout.MARGIN + row.width()) / DialogueLayout.PACE) + LINE_PAUSE;
    }

    @Override
    public boolean skip() {
        if (now() < ends()) {
            started = PAST;
            draw();
            return true;
        }
        if (page < pages.size() - 1) {
            turnTo(page + 1);
            return true;
        }
        return false;
    }

    @Override
    public boolean isSaid() {
        return page == pages.size() - 1 && now() >= ends();
    }

    @Override
    public void ask(int selected) {
        if (asking && this.selected != selected) {
            marked = now();
            play(SELECT, 0.35f, 1.5f);
        }
        asking = true;
        this.selected = selected;
        draw();
    }

    @Override
    public void setHidden(boolean hidden) {
        if (this.hidden == hidden) return;
        this.hidden = hidden;
        if (hidden) actionBar.accept(Component.empty());
        else draw();
    }

    @Override
    public void tick(boolean timed) {
        // The NPC can leave in the middle of a line
        this.timed = timed;
        if (!asking && page < pages.size() - 1 && now() >= Math.max(ends(), turned + reading())) turnTo(page + 1);
        if (now() - sent >= REFRESH_TICKS || sent < opened + OPEN_TICKS && now() >= opened + OPEN_TICKS) draw();
    }

    @Override
    public void close() {
        actionBar.accept(Component.empty());
    }

    private void draw() {
        if (hidden || pages.isEmpty()) return;
        sent = now();
        DialogueLayout layout = new DialogueLayout(rows, sent, opened);
        int right = DialogueLayout.WIDTH - DialogueLayout.MARGIN;
        Row name = DialogueLayout.plain(sender, Ink.GOLD, true, Fonts::width);
        // The panel is painted from left to right first
        boolean painted = sent >= opened + OPEN_TICKS;
        if (painted) layout.text(Part.NAME, 0, DialogueLayout.MARGIN, name, null);
        String help = painted ? help() : "";
        if (!help.isEmpty()) {
            Row keys = DialogueLayout.plain(help, Ink.QUIET, false, Fonts::hintWidth);
            double x = right - keys.width();
            if (x > DialogueLayout.MARGIN + name.width() + GAP) layout.text(Part.NAME_HINT, 0, x, keys, null);
        }
        long appears = known ? PAST : started;
        List<Row> text = known && !painted ? List.of() : pages.get(page);
        for (int index = 0; index < text.size(); index++) {
            layout.text(Part.LINE, 1 + index, DialogueLayout.MARGIN, text.get(index), appears, null);
            appears += pace(text.get(index));
        }
        if (asking) drawAnswers(layout, right);
        actionBar.accept(layout.build());
    }

    private void drawAnswers(DialogueLayout layout, int right) {
        int row = rows - answers.stream().mapToInt(PanelAnswer::height).sum();
        for (int index = 0; index < answers.size(); index++) {
            PanelAnswer answer = answers.get(index);
            boolean chosen = index == selected;
            if (chosen) {
                for (int marking = 0; marking < answer.height(); marking++) {
                    if (row + marking > 0 && row + marking < rows) layout.mark(row + marking, marked);
                }
            }
            for (int part = 0; part < answer.height(); part++, row++) {
                if (row < 1 || row >= rows) continue;
                if (part == 0) {
                    Row number = DialogueLayout.plain(String.valueOf(index + 1), Ink.GOLD, true, Fonts::width);
                    layout.text(Part.TEXT, row, DialogueLayout.MARGIN, number, chosen ? Ink.GOLD : Ink.QUIET);
                }
                if (part < answer.rows().size()) {
                    layout.text(Part.TEXT, row, DialogueLayout.MARGIN + DialogueLayout.ANSWER_INDENT, answer.rows().get(part), chosen ? Ink.BRIGHT : Ink.QUIET);
                }
                if (answer.hint() != null && part == answer.height() - 1) {
                    // In a row of its own it belongs below the answer
                    double x = answer.hintBelow() ? DialogueLayout.MARGIN + DialogueLayout.ANSWER_INDENT : right - answer.hint().width();
                    layout.text(Part.HINT, row, x, answer.hint(), chosen ? Ink.GOLD : Ink.QUIET);
                }
            }
        }
    }

    private String help() {
        if (!asking && timed) return "";
        String keys = !asking ? german ? "Klick: Weiter" : "Click: Continue"
                : answers.size() == 1 ? german ? "Klick: Antworten" : "Click: Answer"
                : (german ? "Mausrad oder " : "Scroll or ") + "1–" + Math.min(DialogueInput.KEYS, answers.size()) + (german ? ", Klick" : ", click");
        return leavable ? keys + (german ? "  ·  Schleichen: Verlassen" : "  ·  Sneak: Leave") : keys;
    }

    private void play(String sound, float volume, float pitch) {
        player.playSound(player.getLocation(), sound, SoundCategory.MASTER, volume, pitch);
    }
}
