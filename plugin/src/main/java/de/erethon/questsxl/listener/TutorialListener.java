package de.erethon.questsxl.listener;

import de.erethon.aergia.Aergia;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.events.PlayerSelectedClassEvent;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.event.QCharacterLoginEvent;
import de.erethon.questsxl.location.NamedLocation;
import de.erethon.questsxl.location.NamedLocationChangedEvent;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.quest.ActiveQuest;
import de.erethon.questsxl.quest.QQuest;
import de.erethon.questsxl.livingworld.instancing.InstanceManager;
import de.erethon.questsxl.livingworld.instancing.InstanceTemplate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

import java.time.Duration;
import java.util.Locale;

/**
 * Keeps the tutorial safe and running. It may stand in the void or next to other places, so everything except the
 * protection of its blocks only concerns players who are doing the tutorial.
 * What happens there is up to the quest "Tutorial". Where it happens comes from the named locations of
 * {@link TutorialPlaces}.
 */
public class TutorialListener implements Listener {

    public static final String QUEST = "Tutorial";
    private static volatile TutorialPlaces places;

    /** Every player gets a private copy of the fight area, so the quest's mobs and envoys are only visible to them. */
    public static final String INSTANCE = "tutorial_island";
    /** After this stage only the way to the envoys is left. */
    private static final int LAST_FIGHT_STAGE = 5;
    private static final Title.Times BORDER_TITLE = Title.Times.times(Duration.ZERO, Duration.ofSeconds(2), Duration.ofMillis(500));

    private final QuestsXL plugin;

    public TutorialListener(QuestsXL plugin) {
        this.plugin = plugin;
        loadPlaces();
        InstanceManager instances = plugin.getInstanceManager();
        if (instances != null) instances.whenTemplatesLoaded().thenRun(() -> updateInstanceTemplate(instances));
    }

    private void loadPlaces() {
        places = TutorialPlaces.read(plugin.getNamedLocationRegistry()::get);
        if (places == null) {
            QuestsXL.log("Named location '" + TutorialPlaces.START + "' is missing, the tutorial has no island.");
        } else if (places.fight() == null) {
            QuestsXL.log("Named locations '" + TutorialPlaces.FIGHT_CORNER_1 + "' and '" + TutorialPlaces.FIGHT_CORNER_2
                    + "' are missing or too far apart, the tutorial fights are not private.");
        }
    }

    @EventHandler
    public void onPlaceChanged(NamedLocationChangedEvent event) {
        if (!event.getLocationId().toLowerCase(Locale.ROOT).startsWith(TutorialPlaces.GROUP + ".")) return;
        reload();
    }

    /** Takes the places from the named locations again. */
    public void reload() {
        loadPlaces();
        InstanceManager instances = plugin.getInstanceManager();
        if (instances == null) return;
        // Hermes saves locations from its own threads
        Bukkit.getScheduler().runTask(plugin, () -> instances.whenTemplatesLoaded().thenRun(() -> updateInstanceTemplate(instances)));
    }

    /**
     * The island stays in the shared world, the instance only keeps each player's mobs private. A template from
     * before that captured the island blocks is deleted first, which puts the blocks back.
     */
    private void updateInstanceTemplate(InstanceManager instances) {
        TutorialPlaces current = places;
        if (current == null || current.fight() == null) return;
        World world = Bukkit.getWorld(current.world());
        if (world == null) return;
        InstanceTemplate existing = instances.getTemplate(INSTANCE);
        if (existing != null && existing.isEntitiesOnly()) {
            if (world.equals(existing.getWorld()) && current.fight().equals(existing.getBounds())) return;
            existing.setWorld(world);
            existing.setBounds(current.fight());
            instances.saveTemplate(existing);
            return;
        }
        if (existing != null) {
            instances.deleteTemplate(INSTANCE).whenComplete((deleted, error) -> {
                if (Boolean.TRUE.equals(deleted)) {
                    Bukkit.getScheduler().runTask(plugin, () -> updateInstanceTemplate(instances));
                } else {
                    QuestsXL.log("Could not replace the old tutorial instance template: "
                            + (error != null ? error.getMessage() : "delete refused"));
                }
            });
            return;
        }
        try {
            instances.createTemplate(INSTANCE, world, current.fight(), true);
        } catch (RuntimeException e) {
            QuestsXL.log("Could not create the tutorial instance: " + e.getMessage());
        }
    }

    /** Whether this is in the area of the tutorial, at any height. */
    public static boolean isInside(String world, double x, double z) {
        TutorialPlaces current = places;
        return current != null && current.isNearby(world, x, z);
    }

    private static boolean isNearby(Location location) {
        TutorialPlaces current = places;
        World world = location.getWorld();
        return current != null && world != null && current.isNearby(world.getName(), location.getX(), location.getY(), location.getZ());
    }

    private ActiveQuest activeTutorial(Player player) {
        QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        QQuest quest = plugin.getQuestManager().getByName(QUEST);
        return qPlayer == null || quest == null ? null : qPlayer.getActiveQuest(quest);
    }

    /** Whether the player is doing the tutorial, or about to start it after choosing a class. */
    public boolean isNewcomer(Player player) {
        if (activeTutorial(player) != null) return true;
        return isAtStart(player.getLocation()) && Hecate.getInstance().getDatabaseManager().getHPlayer(player.getUniqueId()) != null
                && !Hecate.getInstance().getHintManager().isTutorialDone(player.getUniqueId());
    }

    /** Whether the player is doing the tutorial and has not wandered off somewhere else. */
    private boolean isInTutorial(Player player, Location location) {
        return isNearby(location) && activeTutorial(player) != null;
    }

    private static Location checkpoint(Location from) {
        NamedLocation checkpoint = places.checkpoint(from.getX(), from.getZ());
        return new Location(from.getWorld(), checkpoint.x(), checkpoint.y(), checkpoint.z(), checkpoint.yaw(), checkpoint.pitch());
    }

    // Class selection happens after the character login, so a new character needs its own start
    @EventHandler(priority = EventPriority.MONITOR)
    public void onClassSelected(PlayerSelectedClassEvent event) {
        resume(event.getPlayer(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onLogin(QCharacterLoginEvent event) {
        resume(event.getPlayer(), false);
    }

    private void resume(Player player, boolean newCharacter) {
        if (!isNearby(player.getLocation())) return;
        QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        if (qPlayer == null) return;
        qPlayer.runWhenReady(() -> {
            QQuest quest = plugin.getQuestManager().getByName(QUEST);
            if (quest != null && qPlayer.getActiveQuest(quest) != null) {
                reenterInstance(qPlayer, player);
                return;
            }
            // Others may just be passing by
            if (!newCharacter && !isAtStart(player.getLocation())) return;
            if (quest != null && !Hecate.getInstance().getHintManager().isTutorialDone(player.getUniqueId())) {
                // Enters the instance through the quest
                qPlayer.startQuest(quest);
                if (qPlayer.hasQuest(quest)) return;
            }
            // A new character that cannot do the tutorial may not be stuck there, builders excepted.
            if (newCharacter && player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) leave(player);
        });
    }

    /** For a quest that is started by command: outside of the instance the player would not see its mobs. */
    public void bringToStart(Player player) {
        TutorialPlaces current = places;
        if (current == null || isInInstanceArea(current, player.getLocation())) return;
        World world = Bukkit.getWorld(current.world());
        if (world == null) return;
        NamedLocation start = current.checkpoints().getFirst();
        player.teleport(new Location(world, start.x(), start.y(), start.z(), start.yaw(), start.pitch()));
    }

    private static boolean isInInstanceArea(TutorialPlaces current, Location location) {
        return current.fight() != null && location.getWorld() != null && current.world().equals(location.getWorld().getName())
                && current.fight().contains(location.toVector());
    }

    /** Builders can leave the area during the tutorial. Their mobs are gone then, so coming back sets them up again. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onReturn(PlayerMoveEvent event) {
        TutorialPlaces current = places;
        if (current == null || !event.hasChangedBlock() || isInInstanceArea(current, event.getFrom()) || !isInInstanceArea(current, event.getTo())) return;
        Player player = event.getPlayer();
        if (plugin.getAnimationManager().isPlaying(player) || activeTutorial(player) == null) return;
        reenterInstanceLater(player);
    }

    private static boolean isAtStart(Location location) {
        TutorialPlaces current = places;
        return current != null && current.isAtStart(location.getWorld().getName(), location.getX(), location.getY(), location.getZ());
    }

    /** Mobs of an instance disappear once its player has left, so the current stage sets them up again. */
    private void reenterInstance(QPlayer qPlayer, Player player) {
        InstanceManager instances = plugin.getInstanceManager();
        if (instances == null || instances.getTemplate(INSTANCE) == null || instances.getActiveInstance(qPlayer) != null) return;
        TutorialPlaces current = places;
        if (current == null || current.fight() == null || !current.fight().contains(player.getLocation().toVector())) return;
        instances.enterInstance(qPlayer, INSTANCE).thenRun(() -> {
            ActiveQuest active = activeTutorial(player);
            if (active != null && !active.hasCompletedStage()) active.getCurrentStage().repeatStartActions(qPlayer);
        }).exceptionally(error -> {
            QuestsXL.log("Could not return " + player.getName() + " to the tutorial instance: " + error.getMessage());
            return null;
        });
    }

    /** A fall or death may lead out of the instance. Waits until the mobs left behind are gone. */
    private void reenterInstanceLater(Player player) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline() || player.isDead() || activeTutorial(player) == null) return;
            reenterInstance(plugin.getDatabaseManager().getCurrentPlayer(player), player);
        }, 5);
    }

    private void leave(Player player) {
        Location spawn = plugin.isAergiaEnabled() ? Aergia.inst().getWarps().getSpawn() : null;
        player.teleport(spawn != null && spawn.isWorldLoaded() ? spawn : player.getWorld().getSpawnLocation());
    }

    @EventHandler(ignoreCancelled = true)
    public void onLeaveFight(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        TutorialPlaces current = places;
        if (current == null || !current.world().equals(to.getWorld().getName())
                || !current.isInFight(from.getX(), from.getZ()) || current.isInFight(to.getX(), to.getZ())) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) return;
        ActiveQuest active = activeTutorial(player);
        if (active == null || active.getCurrentStage() == null) return;
        Location back = from.clone();
        back.setYaw(to.getYaw());
        back.setPitch(to.getPitch());
        event.setTo(back);
        // In combat mode the HUD has the action bar to itself. No fade in, every step against the border shows this again.
        player.showTitle(Title.title(Component.empty(), QTranslatable.fromString(active.getCurrentStage().getId() > LAST_FIGHT_STAGE
                ? "en=<red>Talk to the guard next to the envoys to set out; de=<red>Sprich mit der Wache bei den Gesandten, um aufzubrechen"
                : "en=<red>The bandits block the way. Deal with them first!; de=<red>Die Banditen versperren den Weg. Erledige sie zuerst!").get(), BORDER_TITLE));
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location to = event.getTo();
        TutorialPlaces current = places;
        if (current == null || !event.hasChangedBlock() || !isNearby(to) || !current.isFallen(to.getX(), to.getY(), to.getZ())) return;
        Player player = event.getPlayer();
        if (player.isDead() || player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) return;
        if (!isInTutorial(player, to)) return;
        player.setFallDistance(0);
        player.teleport(checkpoint(to));
        reenterInstanceLater(player);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL && !isPlayerAttack(event, player)) return;
        if (isInTutorial(player, player.getLocation())) event.setCancelled(true);
    }

    private static boolean isPlayerAttack(EntityDamageEvent event, Player victim) {
        if (!(event instanceof EntityDamageByEntityEvent attack)) return false;
        Object source = attack.getDamager() instanceof Projectile projectile ? projectile.getShooter() : attack.getDamager();
        return source instanceof Player attacker && attacker != victim;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        if (!isInTutorial(event.getPlayer(), event.getPlayer().getLocation())) return;
        event.setKeepInventory(true);
        event.getDrops().clear();
        event.setKeepLevel(true);
        event.setDroppedExp(0);
    }

    // After the respawn points, which would send the player to the mainland
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent event) {
        Location death = event.getPlayer().getLocation();
        if (!isInTutorial(event.getPlayer(), death)) return;
        event.setRespawnLocation(checkpoint(death));
        reenterInstanceLater(event.getPlayer());
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (isProtected(event.getPlayer(), event.getBlock().getLocation())) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (isProtected(event.getPlayer(), event.getBlock().getLocation())) event.setCancelled(true);
    }

    private static boolean isProtected(Player player, Location location) {
        TutorialPlaces current = places;
        return current != null && player.getGameMode() != GameMode.CREATIVE
                && current.isProtected(location.getWorld().getName(), location.getX(), location.getY(), location.getZ());
    }
}
