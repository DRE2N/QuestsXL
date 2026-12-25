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
import org.bukkit.util.BoundingBox;

/**
 * Keeps the tutorial island safe and running. The island lies in the void far outside the map.
 * What happens there is up to the quest "Tutorial". Where the island is comes from the named location
 * {@value #ANCHOR}.
 */
public class TutorialListener implements Listener {

    public static final String QUEST = "Tutorial";
    /**
     * Arrival spot on the island. Every other place of the tutorial is measured from here, so moving this named
     * location together with the island blocks moves the whole tutorial.
     */
    public static final String ANCHOR = "tutorial.start";
    private static final Anchor DEFAULT_ANCHOR = new Anchor("Erethon", 60000.5, 101, 60000.5);
    private static volatile Anchor anchor = DEFAULT_ANCHOR;

    // Offsets from the anchor
    private static final double CENTER_DZ = 50;
    private static final double RADIUS = 250;
    private static final double FALL_DY = -16;
    /** Z offset of every place the island path returns to after a fall, in order. */
    private static final double[] CHECKPOINTS_DZ = {0, 16, 43, 77};

    /** Every player gets a private copy of the fight section, so the quest's mobs are theirs alone. */
    public static final String INSTANCE = "tutorial_island";
    /** From the arrival platform to the bridge before the envoys. The envoy platform stays in the shared world. */
    private static final BoundingBox INSTANCE_OFFSETS = new BoundingBox(-30.5, -16, -15.5, 29.5, 29, 70.5);

    /** Leaving the private copy before the ambush is over would make the quest's mobs disappear. */
    private static final double FIGHT_END_DZ = 67.5;
    private static final int LAST_FIGHT_STAGE = 5;

    private record Anchor(String world, double x, double y, double z) {
        BoundingBox instanceBounds() {
            return INSTANCE_OFFSETS.clone().shift(x, y, z);
        }
    }

    private final QuestsXL plugin;

    public TutorialListener(QuestsXL plugin) {
        this.plugin = plugin;
        loadAnchor();
        InstanceManager instances = plugin.getInstanceManager();
        if (instances != null) instances.whenTemplatesLoaded().thenRun(() -> createInstanceTemplate(instances));
    }

    private void loadAnchor() {
        NamedLocation location = plugin.getNamedLocationRegistry().get(ANCHOR).orElse(null);
        if (location == null) {
            QuestsXL.log("Named location '" + ANCHOR + "' is missing, the tutorial uses its default position.");
            anchor = DEFAULT_ANCHOR;
            return;
        }
        anchor = new Anchor(location.world(), location.x(), location.y(), location.z());
    }

    @EventHandler
    public void onAnchorChanged(NamedLocationChangedEvent event) {
        if (ANCHOR.equalsIgnoreCase(event.getLocationId())) loadAnchor();
    }

    /** Sets the anchor directly, for tests. */
    static void setAnchor(String world, double x, double y, double z) {
        anchor = world == null ? DEFAULT_ANCHOR : new Anchor(world, x, y, z);
    }

    /**
     * The island stays in the shared world, the instance only keeps each player's mobs private. A template from
     * before that captured the island blocks is deleted first, which puts the blocks back.
     */
    private void createInstanceTemplate(InstanceManager instances) {
        InstanceTemplate existing = instances.getTemplate(INSTANCE);
        if (existing != null && existing.isEntitiesOnly()) return;
        if (existing != null) {
            instances.deleteTemplate(INSTANCE).whenComplete((deleted, error) -> {
                if (Boolean.TRUE.equals(deleted)) {
                    Bukkit.getScheduler().runTask(plugin, () -> createInstanceTemplate(instances));
                } else {
                    QuestsXL.log("Could not replace the old tutorial instance template: "
                            + (error != null ? error.getMessage() : "delete refused"));
                }
            });
            return;
        }
        Anchor current = anchor;
        World world = Bukkit.getWorld(current.world());
        if (world == null) return;
        try {
            instances.createTemplate(INSTANCE, world, current.instanceBounds(), true);
        } catch (RuntimeException e) {
            QuestsXL.log("Could not create the tutorial instance: " + e.getMessage());
        }
    }

    public static boolean isInside(String world, double x, double z) {
        Anchor current = anchor;
        return current.world().equals(world) && Math.abs(x - current.x()) <= RADIUS
                && Math.abs(z - (current.z() + CENTER_DZ)) <= RADIUS;
    }

    private static boolean isInside(Location location) {
        World world = location.getWorld();
        return world != null && isInside(world.getName(), location.getX(), location.getZ());
    }

    /** The last checkpoint at or before this place, so a fall never costs more than one platform. */
    public static double checkpointZ(double z) {
        double startZ = anchor.z();
        double best = startZ + CHECKPOINTS_DZ[0];
        for (double offset : CHECKPOINTS_DZ) {
            if (startZ + offset <= z) best = startZ + offset;
        }
        return best;
    }

    private static Location checkpoint(Location from) {
        Anchor current = anchor;
        return new Location(from.getWorld(), current.x(), current.y(), checkpointZ(from.getZ()), 0, 0);
    }

    // Class selection happens after the character login, so a new character needs its own start
    @EventHandler(priority = EventPriority.MONITOR)
    public void onClassSelected(PlayerSelectedClassEvent event) {
        resume(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onLogin(QCharacterLoginEvent event) {
        resume(event.getPlayer());
    }

    private void resume(Player player) {
        if (!isInside(player.getLocation())) return;
        QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        if (qPlayer == null) return;
        qPlayer.runWhenReady(() -> {
            QQuest quest = plugin.getQuestManager().getByName(QUEST);
            if (quest != null && !Hecate.getInstance().getHintManager().isTutorialDone(player.getUniqueId())) {
                boolean resumed = qPlayer.hasQuest(quest);
                qPlayer.startQuest(quest);
                if (qPlayer.hasQuest(quest)) {
                    // A fresh start enters the instance through the quest, a resumed one has to get back in here
                    if (resumed) reenterInstance(qPlayer, player);
                    return;
                }
            }
            // Nothing left to do here. Nobody may be stuck on the island, builders excepted.
            if (player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) leave(player);
        });
    }

    private void reenterInstance(QPlayer qPlayer, Player player) {
        InstanceManager instances = plugin.getInstanceManager();
        if (instances == null || instances.getTemplate(INSTANCE) == null || instances.getActiveInstance(qPlayer) != null) return;
        if (!anchor.instanceBounds().contains(player.getLocation().toVector())) return;
        instances.enterInstance(qPlayer, INSTANCE);
    }

    private void leave(Player player) {
        Location spawn = plugin.isAergiaEnabled() ? Aergia.inst().getWarps().getSpawn() : null;
        player.teleport(spawn != null && spawn.isWorldLoaded() ? spawn : player.getWorld().getSpawnLocation());
    }

    @EventHandler(ignoreCancelled = true)
    public void onLeaveFight(PlayerMoveEvent event) {
        Location to = event.getTo();
        double fightEndZ = anchor.z() + FIGHT_END_DZ;
        if (to.getZ() <= fightEndZ || event.getFrom().getZ() > fightEndZ || !isInside(to)) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) return;
        QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        QQuest quest = plugin.getQuestManager().getByName(QUEST);
        if (qPlayer == null || quest == null) return;
        ActiveQuest active = qPlayer.getActiveQuest(quest);
        if (active == null || active.getCurrentStage() == null || active.getCurrentStage().getId() > LAST_FIGHT_STAGE) return;
        Location back = event.getFrom().clone();
        back.setZ(Math.min(back.getZ(), fightEndZ - 0.5));
        event.setTo(back);
        player.sendActionBar(QTranslatable.fromString("en=<red>The bandits block the way. Deal with them first!; de=<red>Die Banditen versperren den Weg. Erledige sie zuerst!").get());
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location to = event.getTo();
        if (to.getY() >= anchor.y() + FALL_DY || !event.hasChangedBlock() || !isInside(to)) return;
        Player player = event.getPlayer();
        if (player.isDead() || player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) return;
        player.setFallDistance(0);
        player.teleport(checkpoint(to));
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !isInside(player.getLocation())) return;
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL || isPlayerAttack(event, player)) event.setCancelled(true);
    }

    private static boolean isPlayerAttack(EntityDamageEvent event, Player victim) {
        if (!(event instanceof EntityDamageByEntityEvent attack)) return false;
        Object source = attack.getDamager() instanceof Projectile projectile ? projectile.getShooter() : attack.getDamager();
        return source instanceof Player attacker && attacker != victim;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        if (!isInside(event.getPlayer().getLocation())) return;
        event.setKeepInventory(true);
        event.getDrops().clear();
        event.setKeepLevel(true);
        event.setDroppedExp(0);
    }

    // After the respawn points, which would send the player to the mainland
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent event) {
        Location death = event.getPlayer().getLocation();
        if (isInside(death)) event.setRespawnLocation(checkpoint(death));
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
        return player.getGameMode() != GameMode.CREATIVE && isInside(location);
    }
}
