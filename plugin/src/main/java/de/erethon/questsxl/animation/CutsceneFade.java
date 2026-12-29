package de.erethon.questsxl.animation;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.scoreboard.SidebarFont;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.time.Duration;

/**
 * Hides loading chunks behind a black screen: a title with one black glyph that is larger than any screen. The client
 * fades titles itself. Players without the resource pack see no fade.
 */
final class CutsceneFade {

    /** Until the screen is black, and until it is clear again. */
    static final int FADE_TICKS = 12;
    /** The client still has to build the chunks it has received. */
    static final int SETTLE_TICKS = 15;
    /** Ends the black screen on its own, should nothing else do so. */
    private static final int LONGEST_TICKS = 300;
    private static final int LONGEST_RETURN_TICKS = 60;
    private static final int VIEW_RADIUS = 6;
    private static final Component BLACK = Component.text("\ue500").font(Key.key("questsxl", "fade")).shadowColor(ShadowColor.none());

    private CutsceneFade() {
    }

    static boolean available(Player player) {
        return SidebarFont.available(player);
    }

    static void toBlack(Player player) {
        show(player, FADE_TICKS, LONGEST_TICKS);
    }

    static void fromBlack(Player player) {
        show(player, 0, 1);
    }

    private static void show(Player player, int fadeIn, int stay) {
        player.showTitle(Title.title(BLACK, Component.empty(), Title.Times.times(ticks(fadeIn), ticks(stay), ticks(FADE_TICKS))));
    }

    private static Duration ticks(int ticks) {
        return Duration.ofMillis(ticks * 50L);
    }

    /** Whether the player has received the chunks around this place, as far as their view distance allows. */
    static boolean hasReceivedView(Player player, Location center) {
        int radius = Math.min(VIEW_RADIUS, player.getViewDistance() - 1);
        int chunkX = center.getBlockX() >> 4;
        int chunkZ = center.getBlockZ() >> 4;
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if (x * x + z * z <= radius * radius && !player.isChunkSent(CutscenePlayback.chunkKey(chunkX + x, chunkZ + z))) return false;
            }
        }
        return true;
    }

    /**
     * For a player who is back at their place behind a black screen. The actions wait for the fade, because their
     * titles would replace it.
     */
    static void returnFromBlack(AnimationManager manager, Player player, Runnable onFinish) {
        new BukkitRunnable() {
            private int waited;
            private int settled;
            private int revealed;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    cancel();
                    return;
                }
                // The next cutscene has its own black screen
                boolean replaced = manager.isPlaying(player);
                if (!replaced && revealed == 0) {
                    waited++;
                    settled = hasReceivedView(player, player.getLocation()) ? settled + 1 : 0;
                    if (settled < SETTLE_TICKS && waited < LONGEST_RETURN_TICKS) return;
                    fromBlack(player);
                }
                if (!replaced && ++revealed <= FADE_TICKS) return;
                cancel();
                if (onFinish != null) onFinish.run();
            }
        }.runTaskTimer(QuestsXL.get(), 1L, 1L);
    }
}
