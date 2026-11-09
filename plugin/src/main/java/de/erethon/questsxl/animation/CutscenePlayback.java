package de.erethon.questsxl.animation;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.QTranslatable;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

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
    private QCutscene.Subtitle displayedSubtitle;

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
            player.setSpectatorTarget(camera);
            showSubtitle(0);
            task = QuestsXL.get().getServer().getScheduler().runTaskTimer(QuestsXL.get(), this::advance, 1L, 1L);
        } catch (RuntimeException failure) {
            close(false);
            throw failure;
        }
    }

    private void advance() {
        if (closed) return;
        if (!player.isOnline() || !camera.isValid() || player.getGameMode() != GameMode.SPECTATOR
                || player.getWorld() != camera.getWorld() || player.getSpectatorTarget() != camera) {
            close(false);
            return;
        }
        tick++;
        camera.teleport(scene.sample(tick));
        showSubtitle(tick);
        if (tick >= scene.duration()) close(true);
    }

    private void showSubtitle(int currentTick) {
        QCutscene.Subtitle subtitle = scene.subtitleAt(currentTick);
        if (subtitle == null) {
            if (displayedSubtitle != null) player.sendActionBar(Component.empty());
        } else {
            // Resend each tick so the client's action bar does not fade between cues.
            player.sendActionBar(QTranslatable.fromString(subtitle.text()).get());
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
            if (camera != null) camera.remove();
        }
        if (completed && restored && onFinish != null) onFinish.run();
    }
}
