package de.erethon.questsxl.dialogue;

import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** How a player sees a dialogue. {@link ActiveDialogue} decides what is said and when. */
interface DialogueView {

    /** For a calm reader. */
    double TICKS_PER_LETTER = 20.0 / 15;

    /** @param hint what choosing it means, such as its price */
    record Answer(@NotNull Component text, @Nullable Component hint) {
    }

    /**
     * Prepares a stage. All texts are translated already.
     * @param answers what the player can say after the last line, may be empty
     */
    void begin(@NotNull Component sender, @NotNull List<Component> lines, @NotNull List<Answer> answers);

    /**
     * @param timed the next line follows by itself
     * @param known the player has read this before, so nobody has to wait for the letters
     */
    void say(int line, boolean timed, boolean known);

    /** Shows more of the line at once, or its next page. @return false if all of it is visible already */
    boolean skip();

    /** Whether all of the line is visible. */
    boolean isSaid();

    /** Whether lines are collected until there is something to press, so that nobody has to wait for them. */
    default boolean collects() {
        return false;
    }

    void ask(int selected);

    /** The last line was said. @return true if the player still has to read it and presses a button afterwards */
    default boolean end() {
        return false;
    }

    /** Takes the dialogue off the screen for a while, or puts it back. */
    void setHidden(boolean hidden);

    /** @param timed the next line follows by itself */
    void tick(boolean timed);

    void close();
}
