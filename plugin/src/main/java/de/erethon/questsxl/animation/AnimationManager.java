package de.erethon.questsxl.animation;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.location.NamedLocationChangedEvent;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class AnimationManager implements Listener {

    private static final String CUTSCENE = "cutscene_";

    List<QAnimation> animations = new ArrayList<>();
    List<QCutscene> cutscenes = new ArrayList<>();
    private final Map<UUID, CutscenePlayback> playing = new HashMap<>();
    private final CutsceneRecovery recovery;
    private final CutsceneEditor editor = new CutsceneEditor(this);
    private final org.bukkit.scheduler.BukkitTask editorHints;

    public AnimationManager(File folder) {
        recovery = QuestsXL.get().getCutsceneRecovery();
        load(folder);
        QuestsXL.get().getServer().getPluginManager().registerEvents(this, QuestsXL.get());
        editorHints = QuestsXL.get().getServer().getScheduler().runTaskTimer(QuestsXL.get(), editor::refresh, 20L, 20L);
    }

    public QAnimation getAnimation(String id) {
        for (QAnimation animation : animations) {
            if (animation.getId().equalsIgnoreCase(id)) {
                return animation;
            }
        }
        return null;
    }

    public QCutscene getCutscene(String id) {
        for (QCutscene cutscene : cutscenes) {
            if (cutscene.getId().equalsIgnoreCase(id)) {
                return cutscene;
            }
        }
        return null;
    }

    public List<QAnimation> getAnimations() {
        return animations;
    }

    public List<QCutscene> getCutscenes() {
        return cutscenes;
    }

    public CutsceneEditor getEditor() {
        return editor;
    }

    public void putCutscene(QCutscene scene) {
        cutscenes.removeIf(existing -> existing.getId().equalsIgnoreCase(scene.getId()));
        cutscenes.add(scene);
        saveCutscene(scene);
    }

    public boolean play(QCutscene scene, Player player, Runnable onFinish) {
        if (scene.getKeyframes().size() < 2 || !player.isOnline()) return false;
        stop(player);
        editor.close(player);
        CutscenePlayback playback = new CutscenePlayback(this, scene, player, onFinish);
        // Registered before the first teleport, so listeners already see the camera move as part of a cutscene
        playing.put(player.getUniqueId(), playback);
        try {
            playback.start();
            return true;
        } catch (RuntimeException failure) {
            playing.remove(player.getUniqueId(), playback);
            playback.abandon();
            QuestsXL.get().getLogger().warning("Could not start cutscene " + scene.getId() + ": " + failure.getMessage());
            return false;
        }
    }

    /** While true, the player's position follows the camera and says nothing about where they really are. */
    public boolean isPlaying(Player player) {
        return playing.containsKey(player.getUniqueId());
    }

    void removePlayback(Player player, CutscenePlayback playback) {
        playing.remove(player.getUniqueId(), playback);
    }

    void markPlayer(Player player, GameMode mode, Location location, ItemStack helmet, boolean saveHelmet) {
        recovery.mark(player, mode, location, helmet, saveHelmet);
    }

    void clearPlayer(Player player) {
        recovery.clear(player);
    }

    public void stop(Player player) {
        CutscenePlayback playback = playing.get(player.getUniqueId());
        if (playback != null) playback.close(false);
    }

    public void shutdown() {
        editorHints.cancel();
        editor.shutdown();
        for (CutscenePlayback playback : List.copyOf(playing.values())) playback.close(false);
        playing.clear();
        CutscenePlayback.releaseAllChunks();
    }

    /** Cutscenes measured from a named location move along with it. */
    @EventHandler
    public void onAnchorChanged(NamedLocationChangedEvent event) {
        if (event.isDeleted()) return;
        // Hermes saves locations from its own threads
        QuestsXL.get().getServer().getScheduler().runTask(QuestsXL.get(), () -> cutscenes.replaceAll(scene -> {
            if (!event.getLocationId().equalsIgnoreCase(scene.getAnchor())) return scene;
            QCutscene moved = new QCutscene(scene.getId());
            try {
                moved.load(scene.save());
                return moved;
            } catch (IllegalArgumentException failure) {
                QuestsXL.get().getLogger().warning("Could not move cutscene " + scene.getId() + ": " + failure.getMessage());
                return scene;
            }
        }));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        editor.close(event.getPlayer());
        stop(event.getPlayer());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        editor.close(event.getPlayer(), false);
        stop(event.getPlayer());
    }

    @EventHandler(ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        editor.close(event.getEntity(), false);
        stop(event.getEntity());
    }

    @EventHandler
    public void onInput(PlayerInputEvent event) {
        editor.onInput(event.getPlayer(), event.getInput());
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        editor.onMove(event);
    }

    public void load(File folder) {
        File[] files = folder.listFiles((directory, name) -> name.endsWith(".yml"));
        if (files == null) return;
        for (File file : files) load(file, file.getName());
        QuestsXL.log("Loaded " + animations.size() + " animations.");
        QuestsXL.log("Loaded " + cutscenes.size() + " cutscenes.");
    }

    /**
     * Reads these files of the folder again. Cutscenes that someone is watching end as they began.
     *
     * @return brings back what was there before
     */
    public Runnable reload(File folder, Collection<String> files) {
        List<QAnimation> animationsBefore = List.copyOf(animations);
        List<QCutscene> cutscenesBefore = List.copyOf(cutscenes);
        for (String name : files) {
            String id = name.substring(0, name.lastIndexOf('.'));
            if (id.startsWith(CUTSCENE)) cutscenes.removeIf(scene -> scene.getId().equals(id.substring(CUTSCENE.length())));
            else animations.removeIf(animation -> animation.getId().equals(id));
            File file = new File(folder, name);
            if (file.isFile()) load(file, name);
        }
        return () -> {
            animations = new ArrayList<>(animationsBefore);
            cutscenes = new ArrayList<>(cutscenesBefore);
        };
    }

    private void load(File file, String name) {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        String id = name.substring(0, name.lastIndexOf('.'));
        if (!id.startsWith(CUTSCENE)) {
            QAnimation animation = new QAnimation(id);
            animation.load(config);
            animations.add(animation);
            return;
        }
        QCutscene cutscene = new QCutscene(id.substring(CUTSCENE.length()));
        try {
            cutscene.load(config);
            cutscenes.add(cutscene);
        } catch (IllegalArgumentException failure) {
            QuestsXL.get().getLogger().warning("Skipping cutscene " + name + ": " + failure.getMessage());
        }
    }

    /** Cutscenes are written when they are edited. Writing them here would undo changes published in the meantime. */
    public void save() {
        for (QAnimation animation : animations) {
            YamlConfiguration configuration = animation.save();
            try {
                configuration.save(new File(QuestsXL.ANIMATIONS + "/" + animation.getId() + ".yml"));
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    private void saveCutscene(QCutscene scene) {
        try {
            scene.save().save(new File(QuestsXL.ANIMATIONS, "cutscene_" + scene.getId() + ".yml"));
        } catch (IOException failure) {
            QuestsXL.get().getLogger().severe("Could not save cutscene " + scene.getId() + ": " + failure.getMessage());
        }
    }
}
