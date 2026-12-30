package de.erethon.questsxl.scoreboard;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;

/** Decorative glyphs for the quest sidebar. All meaning remains in adjacent text. */
public final class SidebarFont {
    private static final String PACK_LOADED_MARKER = "erethon_skill_vfx_loaded";
    private static final Key FONT = Key.key("questsxl", "sidebar");
    private static final int STEPS = 20;
    private static final Component[] QUEST_BARS = bars(0xE420);
    private static final Component[] EVENT_BARS = bars(0xE450);
    private static final Component SEPARATOR = glyph(0xE480);
    private static final Component TEXT_SEPARATOR = Component.text("────────────", NamedTextColor.DARK_GRAY);
    private static final Component[] SYMBOLS = {glyph(0xE400), glyph(0xE401), glyph(0xE402), glyph(0xE403), glyph(0xE404)};
    private static final Component[] TEXT_SYMBOLS = {
            Component.text("◆", TextColor.color(0x55D387)),
            Component.text("⚔", TextColor.color(0xF2A05D)),
            Component.text("✦", TextColor.color(0xE6C86E)),
            Component.text("✓", TextColor.color(0x80D9A9)),
            Component.text("•", TextColor.color(0x9BC6BB))
    };

    /** In the order of the glyphs and of the texts above. */
    public enum Symbol { QUEST, EVENT, GUIDE, DONE, BULLET }

    private SidebarFont() { }

    public static boolean available(Player player) {
        // Hecate sets this after its local merged resource pack loads.
        return player.hasMetadata(PACK_LOADED_MARKER);
    }

    public static Component symbol(Symbol symbol, boolean available) {
        return (available ? SYMBOLS : TEXT_SYMBOLS)[symbol.ordinal()];
    }

    public static Component progress(boolean quest, int progress, int goal, boolean available) {
        double fraction = goal <= 0 ? 0 : Math.clamp((double) progress / goal, 0, 1);
        int step = progress <= 0 ? 0 : Math.clamp((int) Math.ceil(fraction * STEPS), 1, STEPS);
        TextColor color = TextColor.color(quest ? 0x55D387 : 0xF2A05D);
        return available ? (quest ? QUEST_BARS : EVENT_BARS)[step] : textBar(step, color);
    }

    public static Component separator(boolean available) {
        return available ? SEPARATOR : TEXT_SEPARATOR;
    }

    /**
     * Names like "[Daily] Cut Wood" put the kind of quest first. In the sidebar the name leads,
     * and the kind follows in a quiet colour.
     */
    static net.kyori.adventure.text.TextComponent heading(Component name, TextColor color) {
        String text = PlainTextComponentSerializer.plainText().serialize(name).trim();
        int end = text.startsWith("[") ? text.indexOf(']') : -1;
        if (end <= 1 || end == text.length() - 1) {
            return Component.text(text, color);
        }
        return Component.text(text.substring(end + 1).trim(), color)
                .append(Component.text("  " + text.substring(1, end).trim(), TextColor.color(0x8C9A92)));
    }

    private static Component textBar(int step, TextColor color) {
        int filled = (step + 1) / 2;
        return Component.text("■".repeat(filled), color)
                .append(Component.text("□".repeat(10 - filled), NamedTextColor.DARK_GRAY));
    }

    private static Component[] bars(int firstCodepoint) {
        Component[] result = new Component[STEPS + 1];
        for (int index = 0; index < result.length; index++) result[index] = glyph(firstCodepoint + index);
        return result;
    }

    private static Component glyph(int codepoint) {
        // Keep the custom font on the glyph child. Text appended by callers
        // must inherit Minecraft's ordinary font, not the icon-only font.
        return Component.empty().append(Component.text(String.valueOf((char) codepoint)).font(FONT));
    }
}
