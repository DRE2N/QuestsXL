package de.erethon.questsxl.dialogue;

import de.erethon.questsxl.QuestsXL;
import net.kyori.adventure.key.Key;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Blurs and darkens what is far behind the NPC. The client can't fade an effect, so there are several strengths of it.
 * An experiment, {@code dialogues.backgroundBlur} in the config turns it off.
 */
final class DialogueFocus {

    private static final String NAME = "dialogue_focus_";
    private static final int STRENGTHS = 5;
    private static final int STEP_TICKS = 2;

    private final Player player;
    private boolean shown;
    private int strength;
    private int ticks;

    private DialogueFocus(Player player) {
        this.player = player;
    }

    static @Nullable DialogueFocus of(@NotNull Player player) {
        return QuestsXL.get().getConfig().getBoolean("dialogues.backgroundBlur", true) ? new DialogueFocus(player) : null;
    }

    void setShown(boolean shown) {
        this.shown = shown;
    }

    void tick() {
        int wanted = shown ? STRENGTHS : 0;
        if (strength == wanted || ++ticks % STEP_TICKS != 0) return;
        strength += Integer.signum(wanted - strength);
        apply();
    }

    void remove() {
        strength = 0;
        apply();
    }

    private void apply() {
        List<Key> effects = new ArrayList<>(player.postEffects().values());
        effects.removeIf(effect -> effect.namespace().equals("questsxl") && effect.value().startsWith(NAME));
        // First, so that skill areas and the maps stay sharp
        if (strength > 0) effects.addFirst(Key.key("questsxl", NAME + strength));
        player.postEffects().set(effects);
    }
}
