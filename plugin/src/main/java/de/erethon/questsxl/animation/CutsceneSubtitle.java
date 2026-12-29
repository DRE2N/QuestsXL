package de.erethon.questsxl.animation;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.translation.GlobalTranslator;

import java.util.Locale;

/**
 * Puts a subtitle onto the bottom bar of the letterbox. The font draws the action bar lower. How high the bar is in text
 * pixels depends on the client's GUI scale, so the text shader of the Erethon pack (hecate:subtitle.glsl) enlarges the
 * text and centers it. It recognises the text by the last three bits of its color channels, which are the same on both
 * sides.
 */
final class CutsceneSubtitle {

    private static final Key FONT = Key.key("questsxl", "subtitle");
    private static final int MARK = 0x030106;

    private CutsceneSubtitle() {
    }

    static Component onBar(Component text, Locale locale) {
        // Translations bring their own colors
        return mark(GlobalTranslator.render(text, locale).colorIfAbsent(NamedTextColor.WHITE)).font(FONT);
    }

    private static Component mark(Component text) {
        Component result = text.children(text.children().stream().map(CutsceneSubtitle::mark).toList());
        TextColor color = text.color();
        if (color == null) return result;
        int shadow = mark(color.value() >> 2 & 0x3F3F3F);
        return result.color(TextColor.color(mark(color.value()))).shadowColor(ShadowColor.shadowColor(0xFF000000 | shadow));
    }

    static int mark(int rgb) {
        return rgb & 0xF8F8F8 | MARK;
    }
}
