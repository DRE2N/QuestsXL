package de.erethon.questsxl.dialogue;

import de.erethon.questsxl.QuestsXL;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A native window for players without the resource pack. Geyser turns it into a form for Bedrock Edition, and those
 * players have neither the fonts nor clickable text. Every press closes it, so it shows all lines up to the next answer
 * together. Timed lines go to the chat, because a window would interrupt whatever the player is doing.
 */
final class DialogueForm implements DialogueView {

    private final Player player;
    private final ActiveDialogue dialogue;
    private final boolean leavable;
    private final boolean german;
    private final List<Component> unread = new ArrayList<>();
    private Component sender = Component.empty();
    private List<Component> lines = List.of();
    private List<Answer> answers = List.of();
    private boolean timed;
    private boolean asking;
    private boolean ending;
    private boolean hidden;
    /** Buttons of older windows do nothing. */
    private int shown;

    DialogueForm(@NotNull Player player, @NotNull ActiveDialogue dialogue, boolean leavable) {
        this.player = player;
        this.dialogue = dialogue;
        this.leavable = leavable;
        german = player.locale().getLanguage().equals("de");
    }

    @Override
    public void begin(@NotNull Component sender, @NotNull List<Component> lines, @NotNull List<Answer> answers) {
        this.sender = sender;
        this.lines = lines;
        this.answers = answers;
        if (asking) unread.clear();
        asking = false;
    }

    @Override
    public void say(int line, boolean timed, boolean known) {
        this.timed = timed;
        Component text = lines.get(line);
        if (timed) {
            player.sendMessage(Component.empty().append(sender.colorIfAbsent(NamedTextColor.GOLD))
                    .append(Component.text(": ", NamedTextColor.GRAY)).append(text));
            unread.clear();
        }
        // The answers need the question above them
        unread.add(text);
    }

    @Override
    public boolean skip() {
        if (!asking && !ending) return false;
        // The player closed the window and asks for it again
        show();
        return true;
    }

    @Override
    public boolean isSaid() {
        return true;
    }

    @Override
    public boolean collects() {
        return !timed;
    }

    @Override
    public void ask(int selected) {
        asking = true;
        show();
    }

    @Override
    public boolean end() {
        if (timed || asking || unread.isEmpty()) return false;
        ending = true;
        show();
        return true;
    }

    private void show() {
        if (hidden) return;
        int window = ++shown;
        List<ActionButton> buttons = new ArrayList<>();
        if (asking) {
            for (int index = 0; index < answers.size(); index++) {
                int answer = index;
                Component label = answers.get(index).text();
                if (answers.get(index).hint() instanceof Component hint) label = label.append(Component.text(" (")).append(hint).append(Component.text(")"));
                buttons.add(button(label, 300, window, () -> dialogue.choose(answer)));
            }
        } else {
            buttons.add(button(Component.text(german ? "Weiter" : "Continue"), 300, window, dialogue::finish));
        }
        @Nullable ActionButton leave = asking && leavable
                ? button(Component.text(german ? "Verlassen" : "Leave"), 150, window, dialogue::cancel) : null;
        Component text = Component.empty();
        for (int index = 0; index < unread.size(); index++) {
            if (index > 0) text = text.append(Component.text("\n\n"));
            text = text.append(unread.get(index));
        }
        Component body = text;
        player.showDialog(Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(sender)
                        .canCloseWithEscape(leave != null)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(body, 400)))
                        .build())
                .type(DialogType.multiAction(buttons, leave, 1))));
    }

    private ActionButton button(Component label, int width, int window, Runnable action) {
        return ActionButton.builder(label).width(width).action(DialogAction.staticAction(ClickEvent.callback(audience -> {
            if (!(audience instanceof Player clicked) || !clicked.getUniqueId().equals(player.getUniqueId())) return;
            Bukkit.getScheduler().runTask(QuestsXL.get(), () -> {
                if (window != shown || !dialogue.isActive()) return;
                shown++;
                action.run();
            });
        }))).build();
    }

    @Override
    public void setHidden(boolean hidden) {
        if (this.hidden == hidden) return;
        this.hidden = hidden;
        if (hidden) {
            shown++;
            player.closeDialog();
        } else if (asking || ending) {
            show();
        }
    }

    @Override
    public void tick(boolean timed) {
    }

    @Override
    public void close() {
        // Only if the window is still open, because an answer may have opened another one
        if (asking || ending) {
            int window = shown;
            shown = -1;
            if (window > 0 && dialogue.isInterrupted()) player.closeDialog();
        }
    }
}
