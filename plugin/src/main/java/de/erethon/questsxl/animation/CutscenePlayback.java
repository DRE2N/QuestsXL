package de.erethon.questsxl.animation;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.scoreboard.SidebarFont;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Owns one viewer's temporary camera and restores their state on every exit path. */
final class CutscenePlayback {

    private final AnimationManager manager;
    private final QCutscene scene;
    private final Player player;
    private final Runnable onFinish;
    private final Location origin;
    private final GameMode originalMode;
    private final Entity originalTarget;
    private final ItemStack originalHelmet;
    private ArmorStand camera;
    private BukkitTask task;
    private int tick;
    private boolean closed;
    private static final Key SUBTITLE_FONT = Key.key("questsxl", "subtitle");
    private QCutscene.Subtitle displayedSubtitle;
    /** Longest wait for the camera path to load before the camera moves anyway. */
    private static final int MAX_PRELOAD_TICKS = 100;
    /** Plugin chunk tickets are not counted, so playbacks that share a chunk count their claims here. */
    private static final Map<String, Integer> CHUNK_CLAIMS = new HashMap<>();
    private final Set<Long> ticketChunks = new HashSet<>();
    private int pendingChunks;
    private int preloadTicks;
    private int trackingTicks;
    private boolean attached;

    CutscenePlayback(AnimationManager manager, QCutscene scene, Player player, Runnable onFinish) {
        this.manager = manager;
        this.scene = scene;
        this.player = player;
        this.onFinish = onFinish;
        this.origin = player.getLocation().clone();
        this.originalMode = player.getGameMode();
        this.originalTarget = originalMode == GameMode.SPECTATOR ? player.getSpectatorTarget() : null;
        ItemStack helmet = player.getInventory().getHelmet();
        this.originalHelmet = helmet == null ? null : helmet.clone();
    }

    void start() {
        Location start = scene.sample(0);
        if (!player.teleport(start)) throw new IllegalStateException("Could not move player to cutscene");
        try {
            camera = start.getWorld().spawn(start, ArmorStand.class, stand -> {
                stand.setInvisible(true);
                stand.setGravity(false);
                stand.setMarker(true);
                stand.setInvulnerable(true);
                stand.setSilent(true);
                stand.setPersistent(false);
            });
            manager.markPlayer(player, originalMode, origin, originalHelmet, scene.hasCameraOverlay());
            if (scene.hasCameraOverlay()) player.getInventory().setHelmet(CutsceneOverlay.createItem());
            player.setGameMode(GameMode.SPECTATOR);
            // Keep the viewer at the destination until the client has received the camera.
            preloadPath(start.getWorld());
            task = QuestsXL.get().getServer().getScheduler().runTaskTimer(QuestsXL.get(), this::advance, 1L, 1L);
        } catch (RuntimeException failure) {
            close(false);
            throw failure;
        }
    }

    private void advance() {
        if (closed) return;
        if (!player.isOnline() || !camera.isValid() || player.getGameMode() != GameMode.SPECTATOR
                || player.getWorld() != camera.getWorld() || (attached && player.getSpectatorTarget() != camera)) {
            close(false);
            return;
        }
        if (!attached) {
            // A camera packet sent in the teleport tick can arrive before its target is tracked.
            preloadTicks++;
            boolean tracked = player.isChunkSent(camera.getChunk()) && camera.getTrackedBy().contains(player);
            trackingTicks = tracked ? trackingTicks + 1 : 0;
            if (trackingTicks < 3 || pendingChunks > 0) {
                if (preloadTicks < MAX_PRELOAD_TICKS) return;
                if (!tracked) {
                    QuestsXL.get().getLogger().warning("Camera never tracked for " + scene.getId());
                    close(false);
                    return;
                }
            }
            player.setSpectatorTarget(camera);
            attached = true;
            showSubtitle(0);
            return;
        }
        tick++;
        camera.teleport(scene.sample(tick));
        showSubtitle(tick);
        if (tick >= scene.duration()) close(true);
    }

    /**
     * The camera only moves smoothly through chunks that are loaded and ticking. A scene far from the viewer would
     * otherwise fly through chunks that are still loading, and the camera would jump between position updates.
     */
    private void preloadPath(World world) {
        Set<Long> chunks = new HashSet<>();
        for (int t = 0; t <= scene.duration(); t += 4) {
            Location point = scene.sample(t);
            int chunkX = point.getBlockX() >> 4;
            int chunkZ = point.getBlockZ() >> 4;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    chunks.add(chunkKey(chunkX + dx, chunkZ + dz));
                }
            }
        }
        pendingChunks = chunks.size();
        for (long key : chunks) {
            int chunkX = (int) key;
            int chunkZ = (int) (key >> 32);
            world.getChunkAtAsync(chunkX, chunkZ).whenComplete((chunk, error) -> {
                pendingChunks--;
                if (closed || error != null) return;
                if (CHUNK_CLAIMS.merge(claimKey(world, key), 1, Integer::sum) == 1) {
                    world.addPluginChunkTicket(chunkX, chunkZ, QuestsXL.get());
                }
                ticketChunks.add(key);
            });
        }
    }

    private static String claimKey(World world, long key) {
        return world.getUID() + ":" + key;
    }

    private static long chunkKey(int chunkX, int chunkZ) {
        return (chunkX & 0xFFFFFFFFL) | ((long) chunkZ << 32);
    }

    private void releaseChunks() {
        World world = camera != null ? camera.getWorld() : null;
        if (world != null) {
            for (long key : ticketChunks) {
                String claim = claimKey(world, key);
                Integer remaining = CHUNK_CLAIMS.computeIfPresent(claim, (ignored, count) -> count > 1 ? count - 1 : null);
                if (remaining == null) world.removePluginChunkTicket((int) key, (int) (key >> 32), QuestsXL.get());
            }
        }
        ticketChunks.clear();
    }

    private void showSubtitle(int currentTick) {
        QCutscene.Subtitle subtitle = scene.subtitleAt(currentTick);
        if (subtitle == null) {
            if (displayedSubtitle != null) player.sendActionBar(Component.empty());
        } else {
            // Resend each tick so the client's action bar does not fade between cues.
            Component text = QTranslatable.fromString(subtitle.text()).get();
            // The subtitle font draws the action bar lower, onto the bottom bar of the letterbox
            if (scene.hasCameraOverlay() && SidebarFont.available(player)) text = text.font(SUBTITLE_FONT);
            player.sendActionBar(text);
        }
        displayedSubtitle = subtitle;
    }

    void close(boolean completed) {
        if (closed) return;
        closed = true;
        manager.removePlayback(player, this);
        if (task != null) task.cancel();
        boolean restored = false;
        try {
            if (player.isOnline()) {
                if (player.getGameMode() == GameMode.SPECTATOR && player.getSpectatorTarget() == camera) {
                    player.setSpectatorTarget(null);
                }
                player.setGameMode(originalMode);
                if (scene.hasCameraOverlay()) player.getInventory().setHelmet(originalHelmet);
                if (displayedSubtitle != null) player.sendActionBar(Component.empty());
                if (!player.teleport(origin)) {
                    throw new IllegalStateException("Could not return player to their pre-cutscene location");
                }
                if (originalMode == GameMode.SPECTATOR && originalTarget != null && originalTarget.isValid()
                        && originalTarget.getWorld() == player.getWorld()) {
                    player.setSpectatorTarget(originalTarget);
                }
                manager.clearPlayer(player);
                restored = true;
            }
        } catch (RuntimeException failure) {
            QuestsXL.get().getLogger().warning("Could not fully restore " + player.getName()
                    + " after cutscene " + scene.getId() + ": " + failure.getMessage());
        } finally {
            releaseChunks();
            if (camera != null) camera.remove();
        }
        if (completed && restored && onFinish != null) onFinish.run();
    }
}
