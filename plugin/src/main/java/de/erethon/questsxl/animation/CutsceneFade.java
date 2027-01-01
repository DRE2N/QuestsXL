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
import org.bukkit.util.Vector;

import java.time.Duration;

/**
 * Hides loading chunks behind a black screen: a title with one black glyph that is larger than any screen. The client
 * fades titles itself. Players without the resource pack see no fade.
 */
final class CutsceneFade {

    /** Until the screen is black, and until it is clear again. */
    static final int FADE_TICKS = 12;
    /** The client still has to build the chunks it has processed, which it does not report. */
    static final int SETTLE_TICKS = 20;
    /** Ends the black screen on its own, should nothing else do so. */
    private static final int LONGEST_TICKS = 400;
    private static final int LONGEST_RETURN_TICKS = 60;
    private static final int VIEW_RADIUS = 6;
    /** Around the camera chunks count in every direction, further away only 60 degrees to each side of its view. */
    private static final int NEAR_RADIUS = 3;
    private static final double SIGHT_COSINE = 0.5;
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

    /** Whether the player has received every chunk this camera looks at, up to the edge of their view distance. */
    static boolean hasReceivedSight(Player player, Location camera) {
        int radius = Math.min(player.getSendViewDistance(), player.getClientViewDistance()) - 1;
        int chunkX = camera.getBlockX() >> 4;
        int chunkZ = camera.getBlockZ() >> 4;
        double yaw = Math.toRadians(camera.getYaw());
        Vector forward = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                int distanceSquared = x * x + z * z;
                if (distanceSquared > radius * radius) continue;
                boolean near = distanceSquared <= NEAR_RADIUS * NEAR_RADIUS;
                if (!near && x * forward.getX() + z * forward.getZ() < Math.sqrt(distanceSquared) * SIGHT_COSINE) continue;
                if (!player.isChunkSent(CutscenePlayback.chunkKey(chunkX + x, chunkZ + z))) return false;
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
            private final ClientSync sync = new ClientSync();

            @Override
            public void run() {
                if (!player.isOnline()) {
                    sync.reset();
                    cancel();
                    onFinish.run();
                    return;
                }
                // The next cutscene has its own black screen
                boolean replaced = manager.isPlaying(player);
                if (!replaced && revealed == 0) {
                    waited++;
                    settled = hasReceivedView(player, player.getLocation()) && sync.isAnswered(player) ? settled + 1 : 0;
                    if (settled < SETTLE_TICKS && waited < LONGEST_RETURN_TICKS) return;
                    fromBlack(player);
                }
                if (!replaced && ++revealed <= FADE_TICKS) return;
                sync.reset();
                cancel();
                onFinish.run();
            }
        }.runTaskTimer(QuestsXL.get(), 1L, 1L);
    }
}
