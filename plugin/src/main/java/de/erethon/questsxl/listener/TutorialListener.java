package de.erethon.questsxl.listener;

import de.erethon.aergia.Aergia;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.events.PlayerSelectedClassEvent;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.event.QCharacterLoginEvent;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.quest.QQuest;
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

/**
 * Keeps the tutorial island safe and running. The island lies in the void far outside the map.
 * What happens there is up to the quest "Tutorial", the island itself is fixed.
 */
public class TutorialListener implements Listener {

    private static final String QUEST = "Tutorial";
    private static final String WORLD = "Erethon";
    private static final double CENTER_X = 60000.5;
    private static final double CENTER_Z = 60050.5;
    private static final double RADIUS = 250;
    private static final double START_Y = 101;
    private static final double START_Z = 60000.5;
    private static final double FALL_Y = 85;
    /** Z of every place the island path returns to after a fall, in order. */
    private static final double[] CHECKPOINTS = {START_Z, 60016.5, 60043.5, 60077.5};

    private final QuestsXL plugin;

    public TutorialListener(QuestsXL plugin) {
        this.plugin = plugin;
    }

    public static boolean isInside(String world, double x, double z) {
        return WORLD.equals(world) && Math.abs(x - CENTER_X) <= RADIUS && Math.abs(z - CENTER_Z) <= RADIUS;
    }

    private static boolean isInside(Location location) {
        World world = location.getWorld();
        return world != null && isInside(world.getName(), location.getX(), location.getZ());
    }

    /** The last checkpoint at or before this place, so a fall never costs more than one platform. */
    public static double checkpointZ(double z) {
        double best = CHECKPOINTS[0];
        for (double checkpoint : CHECKPOINTS) {
            if (checkpoint <= z) best = checkpoint;
        }
        return best;
    }

    private static Location checkpoint(Location from) {
        return new Location(from.getWorld(), CENTER_X, START_Y, checkpointZ(from.getZ()), 0, 0);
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
                qPlayer.startQuest(quest);
                if (qPlayer.hasQuest(quest)) return;
            }
            // Nothing left to do here. Nobody may be stuck on the island, builders excepted.
            if (player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) leave(player);
        });
    }

    private void leave(Player player) {
        Location spawn = plugin.isAergiaEnabled() ? Aergia.inst().getWarps().getSpawn() : null;
        player.teleport(spawn != null && spawn.isWorldLoaded() ? spawn : player.getWorld().getSpawnLocation());
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location to = event.getTo();
        if (to.getY() >= FALL_Y || !event.hasChangedBlock() || !isInside(to)) return;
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

    @EventHandler(priority = EventPriority.HIGH)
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
