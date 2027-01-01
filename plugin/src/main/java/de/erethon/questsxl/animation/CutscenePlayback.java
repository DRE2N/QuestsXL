package de.erethon.questsxl.animation;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.livingworld.instancing.InstancedArea;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.scoreboard.SidebarFont;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Owns one viewer's temporary camera and restores their state on every exit path. */
final class CutscenePlayback {

    private enum Phase { FADE_TO_BLACK, LOAD, REVEAL, FLY, FADE_TO_END }

    private final AnimationManager manager;
    private final QCutscene scene;
    private final Player player;
    /** Null once it has run. */
    private Runnable onFinish;
    private final boolean fades;
    private Location origin;
    private GameMode originalMode;
    private Entity originalTarget;
    private ItemStack originalHelmet;
    private Phase phase = Phase.FADE_TO_BLACK;
    private int phaseTicks;
    /** Whether the player has left their place, so that they have to be brought back. */
    private boolean entered;
    private ArmorStand camera;
    private BukkitTask task;
    private int tick;
    private boolean closed;
    private QCutscene.Subtitle displayedSubtitle;
    /** Its text, parsed once: it is sent again every tick. */
    private Component displayedText;
    /** Longest wait for the chunks in sight before the camera moves anyway. With the fade it is three seconds. */
    private static final int MAX_PRELOAD_TICKS = 60 - CutsceneFade.FADE_TICKS;
    /** Without its camera there is no cutscene, so this can take longer. */
    private static final int MAX_TRACKING_TICKS = 200;
    /** Plugin chunk tickets are not counted, so playbacks that share a chunk count their claims here. */
    private static final Map<ChunkClaim, Integer> CHUNK_CLAIMS = new HashMap<>();
    /** Chunks stay claimed for this long after the return, until the player themself keeps them loaded again. */
    private static final int RELEASE_DELAY_TICKS = 100;
    private final Set<ChunkClaim> claims = new HashSet<>();
    private int pendingChunks;
    private int preloadTicks;
    private int trackingTicks;
    private int settledTicks;
    private final ClientSync sync = new ClientSync();
    private boolean attached;

    CutscenePlayback(AnimationManager manager, QCutscene scene, Player player, Runnable onFinish) {
        this.manager = manager;
        this.scene = scene;
        this.player = player;
        this.onFinish = onFinish;
        this.fades = CutsceneFade.available(player);
    }

    void start() {
        if (fades) {
            CutsceneFade.toBlack(player);
        } else {
            enter();
        }
        task = QuestsXL.get().getServer().getScheduler().runTaskTimer(QuestsXL.get(), this::advance, 1L, 1L);
    }

    /** Moves the player to the camera. Their state is read here, because they can still act until the screen is black. */
    private void enter() {
        origin = player.getLocation().clone();
        originalMode = player.getGameMode();
        originalTarget = originalMode == GameMode.SPECTATOR ? player.getSpectatorTarget() : null;
        ItemStack helmet = player.getInventory().getHelmet();
        originalHelmet = helmet == null ? null : helmet.clone();
        Location start = scene.sample(0);
        holdInstance();
        if (!player.teleport(start)) {
            releaseChunks();
            throw new IllegalStateException("Could not move player to cutscene");
        }
        entered = true;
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
        } catch (RuntimeException failure) {
            close(false);
            throw failure;
        }
        enterPhase(Phase.LOAD);
    }

    private void enterPhase(Phase next) {
        phase = next;
        phaseTicks = 0;
    }

    private void advance() {
        if (closed) return;
        phaseTicks++;
        if (phase == Phase.FADE_TO_BLACK) {
            if (!player.isOnline()) {
                close(false);
            } else if (phaseTicks > CutsceneFade.FADE_TICKS) {
                enterFromBlack();
            }
            return;
        }
        if (!player.isOnline() || !camera.isValid() || player.getGameMode() != GameMode.SPECTATOR
                || player.getWorld() != camera.getWorld() || (attached && player.getSpectatorTarget() != camera)) {
            close(false);
            return;
        }
        switch (phase) {
            case LOAD -> load();
            case REVEAL -> {
                if (phaseTicks >= CutsceneFade.FADE_TICKS) fly();
            }
            case FLY -> {
                tick++;
                camera.teleport(scene.sample(tick));
                showSubtitle(tick);
                if (tick < scene.duration()) return;
                if (fades) {
                    CutsceneFade.toBlack(player);
                    enterPhase(Phase.FADE_TO_END);
                } else {
                    close(true);
                }
            }
            case FADE_TO_END -> {
                if (phaseTicks > CutsceneFade.FADE_TICKS) close(true);
            }
        }
    }

    private void enterFromBlack() {
        try {
            enter();
        } catch (RuntimeException failure) {
            QuestsXL.get().getLogger().warning("Could not start cutscene " + scene.getId() + ": " + failure.getMessage());
            close(false);
        }
    }

    /** For a cutscene that could not start. Whoever wanted to play it knows by then and goes on without it. */
    void abandon() {
        onFinish = null;
    }

    private void finish() {
        Runnable next = onFinish;
        onFinish = null;
        if (next != null) next.run();
    }

    private void load() {
        preloadTicks++;
        if (!attached) {
            // A camera packet sent in the teleport tick can arrive before its target is tracked.
            boolean tracked = player.isChunkSent(camera.getChunk()) && camera.getTrackedBy().contains(player);
            trackingTicks = tracked ? trackingTicks + 1 : 0;
            if (trackingTicks < 3) {
                if (preloadTicks < MAX_TRACKING_TICKS) return;
                if (!tracked) {
                    QuestsXL.get().getLogger().warning("Camera never tracked for " + scene.getId());
                    close(false);
                    return;
                }
            }
            player.setSpectatorTarget(camera);
            attached = true;
            return;
        }
        boolean loaded = pendingChunks <= 0 && CutsceneFade.hasReceivedSight(player, camera.getLocation()) && sync.isAnswered(player);
        settledTicks = loaded ? settledTicks + 1 : 0;
        if (settledTicks < CutsceneFade.SETTLE_TICKS && preloadTicks < MAX_PRELOAD_TICKS) return;
        if (fades) {
            CutsceneFade.fromBlack(player);
            enterPhase(Phase.REVEAL);
        } else {
            fly();
        }
    }

    private void fly() {
        enterPhase(Phase.FLY);
        showSubtitle(0);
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
                claim(world, chunkX, chunkZ);
            });
        }
    }

    /** Mobs of the viewer's instance are not saved, so its chunks have to stay loaded however far away the camera is. */
    private void holdInstance() {
        QPlayer viewer = QuestsXL.get().getDatabaseManager().getCurrentPlayer(player);
        InstancedArea instance = viewer == null ? null : QuestsXL.get().getInstanceManager().getActiveInstance(viewer);
        if (instance == null) return;
        World world = instance.getTemplate().getWorld();
        BoundingBox bounds = instance.getTemplate().getBounds();
        if (world == null) return;
        for (int chunkX = (int) Math.floor(bounds.getMinX()) >> 4; chunkX <= (int) Math.floor(bounds.getMaxX()) >> 4; chunkX++) {
            for (int chunkZ = (int) Math.floor(bounds.getMinZ()) >> 4; chunkZ <= (int) Math.floor(bounds.getMaxZ()) >> 4; chunkZ++) {
                if (world.isChunkLoaded(chunkX, chunkZ)) claim(world, chunkX, chunkZ);
            }
        }
    }

    private void claim(World world, int chunkX, int chunkZ) {
        ChunkClaim claim = new ChunkClaim(world, chunkX, chunkZ);
        if (claims.add(claim) && CHUNK_CLAIMS.merge(claim, 1, Integer::sum) == 1) {
            world.addPluginChunkTicket(chunkX, chunkZ, QuestsXL.get());
        }
    }

    /** For a shutdown or reload, which cancels the delayed releases. */
    static void releaseAllChunks() {
        CHUNK_CLAIMS.keySet().forEach(claim -> claim.world().removePluginChunkTicket(claim.x(), claim.z(), QuestsXL.get()));
        CHUNK_CLAIMS.clear();
    }

    private record ChunkClaim(World world, int x, int z) {

        void release() {
            Integer remaining = CHUNK_CLAIMS.computeIfPresent(this, (ignored, count) -> count > 1 ? count - 1 : null);
            if (remaining == null) world.removePluginChunkTicket(x, z, QuestsXL.get());
        }
    }

    static long chunkKey(int chunkX, int chunkZ) {
        return (chunkX & 0xFFFFFFFFL) | ((long) chunkZ << 32);
    }

    private void releaseChunks() {
        Set<ChunkClaim> released = Set.copyOf(claims);
        claims.clear();
        QuestsXL plugin = QuestsXL.get();
        if (plugin.isEnabled()) {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> released.forEach(ChunkClaim::release), RELEASE_DELAY_TICKS);
        } else {
            released.forEach(ChunkClaim::release);
        }
    }

    private void showSubtitle(int currentTick) {
        QCutscene.Subtitle subtitle = scene.subtitleAt(currentTick);
        if (subtitle == null) {
            if (displayedSubtitle != null) player.sendActionBar(Component.empty());
        } else {
            if (!subtitle.equals(displayedSubtitle)) {
                Component text = QTranslatable.fromString(subtitle.text()).get();
                if (scene.hasCameraOverlay() && SidebarFont.available(player)) text = CutsceneSubtitle.onBar(text, player.locale());
                displayedText = text;
            }
            // Resend each tick so the client's action bar does not fade between cues.
            player.sendActionBar(displayedText);
        }
        displayedSubtitle = subtitle;
    }

    void close(boolean completed) {
        if (closed) return;
        closed = true;
        manager.removePlayback(player, this);
        sync.reset();
        if (task != null) task.cancel();
        // Whatever ends it, the quest goes on. Later, because the player may just be dying, leaving or about to see another one
        if (!completed && QuestsXL.get().isEnabled()) QuestsXL.get().getServer().getScheduler().runTask(QuestsXL.get(), this::finish);
        // Stopped behind the black screen
        if (fades && !completed && phase != Phase.REVEAL && phase != Phase.FLY && player.isOnline()) CutsceneFade.fromBlack(player);
        if (!entered) return;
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
            }
        } catch (RuntimeException failure) {
            QuestsXL.get().getLogger().warning("Could not fully restore " + player.getName()
                    + " after cutscene " + scene.getId() + ": " + failure.getMessage());
        } finally {
            releaseChunks();
            if (camera != null) camera.remove();
        }
        if (!completed) return;
        if (fades && player.isOnline()) {
            CutsceneFade.returnFromBlack(manager, player, this::finish);
        } else {
            finish();
        }
    }
}
