package de.erethon.questsxl.livingworld.respawn;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.HCharacter;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.gui.WaypointTravelDialog;
import de.erethon.questsxl.player.QPlayer;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;

/**
 * Travel between waypoints for a fee. A player clicks the stone of a waypoint they have found and picks another one
 * of theirs. They stand still for a moment, then the fee is taken and they arrive. The fee comes back if they do not.
 */
public final class WaypointTravel implements Listener {

    /** Lets another plugin keep players from travelling, such as out of a fight or into one. */
    public interface Blocker {
        /** @return a short reason shown to the player, or null if they may travel */
        @Nullable Component check(@NotNull Player player, @NotNull Location from, @NotNull Location to);
    }

    /**
     * A waypoint the player has found, seen from the one they stand at.
     *
     * @param distance in blocks
     * @param refusal  why they cannot go there right now, null if they can
     */
    public record Destination(RespawnPoint point, long distance, long fee, @Nullable Component refusal) {
    }

    // Argus sorts payments by how their reason begins
    private static final String REASON = "Waypoint travel: ";
    private static final String REFUND_REASON = "Waypoint travel refund: ";
    /** How far from the stone a player may stand, in blocks. Its steps reach a little further than a click. */
    private static final double RANGE = 8;
    /** How far a player may move while they wait, in blocks. Looking around is fine. */
    private static final double STILL = 0.5;
    private static final int CHANNEL_CHECK_TICKS = 5;
    // Other plugins register once, so this has to survive a reload of the content
    private static final List<Blocker> BLOCKERS = new CopyOnWriteArrayList<>();

    private final QuestsXL plugin;
    private final TravelSettings settings;
    /** Players who wait, pay or are on their way. A second click does nothing for them, so nobody pays twice. */
    private final Set<UUID> travelling = ConcurrentHashMap.newKeySet();
    private final Map<UUID, BukkitTask> channels = new HashMap<>();

    public WaypointTravel(QuestsXL plugin) {
        this.plugin = plugin;
        this.settings = TravelSettings.load(plugin.getConfig().getConfigurationSection("waypointTravel"));
    }

    public static void registerBlocker(@NotNull Blocker blocker) {
        BLOCKERS.add(blocker);
    }

    @EventHandler
    public void onInteract(PlayerInteractEntityEvent event) {
        WaypointDisplays displays = plugin.getWaypointDisplays();
        RespawnPoint point = displays == null ? null : displays.pointAt(event.getRightClicked());
        if (point == null) return;
        event.setCancelled(true);
        // The client sends a click for each hand
        if (event.getHand() == EquipmentSlot.HAND) open(event.getPlayer(), point);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!channels.isEmpty() && event.getEntity() instanceof Player player) interrupt(player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        interrupt(event.getPlayer());
    }

    /** Shows the player where they can go from this waypoint. */
    public void open(Player player, RespawnPoint origin) {
        QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        if (!settings.enabled() || qPlayer == null || !qPlayer.isDataLoaded() || travelling.contains(player.getUniqueId())) return;
        Component refusal = refusal(player, qPlayer, origin, null);
        if (refusal != null) {
            player.sendActionBar(refusal);
            return;
        }
        balance(player.getUniqueId()).thenAccept(balance -> sync(() -> {
            // The balance takes a moment to arrive
            if (plugin.getDatabaseManager().getCachedCurrentPlayer(player) != qPlayer || refusal(player, qPlayer, origin, null) != null) return;
            WaypointTravelDialog.open(player, this, origin, balance, destinations(player, qPlayer, origin, balance));
        }));
    }

    private List<Destination> destinations(Player player, QPlayer qPlayer, RespawnPoint origin, long balance) {
        List<Destination> destinations = new ArrayList<>();
        Location from = origin.location();
        for (RespawnPoint point : plugin.getRespawnPointManager().getRespawnPoints()) {
            Location to = point.location();
            if (point == origin || to == null || to.getWorld() != from.getWorld() || !point.isUnlockedFor(qPlayer)) continue;
            double distance = from.distance(to);
            long fee = settings.fee(distance);
            Component refusal = refusal(player, qPlayer, origin, point);
            if (refusal == null && fee > balance) refusal = Component.translatable("qxl.travel.notEnough");
            destinations.add(new Destination(point, Math.round(distance), fee, refusal));
        }
        destinations.sort(Comparator.comparingLong(Destination::distance));
        return destinations;
    }

    /** Starts the trip the player has picked. Everything is checked again, the window may have been open for a while. */
    public void start(Player player, RespawnPoint origin, RespawnPoint destination) {
        UUID id = player.getUniqueId();
        QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        if (!settings.enabled() || qPlayer == null || !travelling.add(id)) return;
        Component refusal = refusal(player, qPlayer, origin, destination);
        if (refusal != null) {
            travelling.remove(id);
            player.sendActionBar(refusal);
            return;
        }
        if (settings.channelSeconds() <= 0) {
            pay(player, origin, destination);
            return;
        }
        Location start = player.getLocation();
        Location target = destination.location();
        // Loads while the player waits, so that the arrival does not hold up the server
        target.getWorld().getChunkAtAsync(target);
        int[] ticks = {settings.channelSeconds() * 20};
        channels.put(id, Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            Location now = player.getLocation();
            if (player.isDead() || now.getWorld() != start.getWorld() || now.distanceSquared(start) > STILL * STILL || inCombat(player)) {
                interrupt(player);
                return;
            }
            if (ticks[0] > 0) {
                player.sendActionBar(Component.translatable("qxl.travel.channel", destination.displayName().get(),
                        Component.text((ticks[0] + 19) / 20)));
                ticks[0] -= CHANNEL_CHECK_TICKS;
                return;
            }
            channels.remove(id).cancel();
            pay(player, origin, destination);
        }, 0, CHANNEL_CHECK_TICKS));
    }

    /** Ends the wait of a player who moved, was hit or left. Nothing has been paid at that point. */
    private void interrupt(Player player) {
        BukkitTask channel = channels.remove(player.getUniqueId());
        if (channel == null) return;
        channel.cancel();
        travelling.remove(player.getUniqueId());
        if (player.isOnline()) player.sendActionBar(Component.translatable("qxl.travel.cancelled"));
    }

    private void pay(Player player, RespawnPoint origin, RespawnPoint destination) {
        UUID id = player.getUniqueId();
        QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        Component refusal = qPlayer == null ? Component.translatable("qxl.travel.failed") : refusal(player, qPlayer, origin, destination);
        if (refusal != null) {
            travelling.remove(id);
            player.sendActionBar(refusal);
            return;
        }
        long fee = settings.fee(origin.location().distance(destination.location()));
        if (fee > 0 && !TravelFees.isAvailable()) {
            travelling.remove(id);
            player.sendActionBar(Component.translatable("qxl.travel.failed"));
            return;
        }
        if (fee <= 0) {
            arrive(player, destination, 0);
            return;
        }
        TravelFees.take(id, fee, REASON + destination.getId()).whenComplete((done, error) -> {
            // Nothing runs on the main thread once the server stops, so a fee that was taken goes straight back
            if (!plugin.isEnabled() || Bukkit.isStopping()) {
                if (error == null) refund(id, destination, fee);
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (error == null) arrive(player, destination, fee);
                else unpaid(player, destination, fee, error);
            });
        });
    }

    private void unpaid(Player player, RespawnPoint destination, long fee, Throwable error) {
        travelling.remove(player.getUniqueId());
        boolean poor = TravelFees.isShortOfMoney(error);
        if (!poor) {
            plugin.getLogger().log(Level.WARNING, "Could not take " + fee + " herone from " + player.getName() + " for travelling to "
                    + destination.getId() + ". They stayed where they were, it was booked if eco_transactions has it", error);
        }
        player.sendActionBar(Component.translatable(poor ? "qxl.travel.notEnough" : "qxl.travel.failed"));
    }

    /** The fee has been paid at this point, so it goes back on every way out but the arrival. */
    private void arrive(Player player, RespawnPoint destination, long fee) {
        UUID id = player.getUniqueId();
        CompletableFuture<Boolean> teleport;
        try {
            // A player who left or died while the fee was taken does not travel
            teleport = player.isOnline() && !player.isDead()
                    ? player.teleportAsync(destination.arrival(), PlayerTeleportEvent.TeleportCause.PLUGIN)
                    : CompletableFuture.completedFuture(false);
        } catch (RuntimeException failure) {
            teleport = CompletableFuture.failedFuture(failure);
        }
        teleport.whenComplete((arrived, error) -> {
            travelling.remove(id);
            if (error == null && Boolean.TRUE.equals(arrived)) {
                Component name = destination.displayName().get();
                player.sendMessage(fee > 0 ? Component.translatable("qxl.travel.arrived", name, WaypointTravelDialog.amount(player, fee))
                        : Component.translatable("qxl.travel.arrived.free", name));
                return;
            }
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Could not bring " + player.getName() + " to the waypoint " + destination.getId(), error);
            }
            refund(id, destination, fee);
            if (player.isOnline()) player.sendActionBar(Component.translatable(fee > 0 ? "qxl.travel.refunded" : "qxl.travel.failed"));
        });
    }

    private void refund(UUID player, RespawnPoint destination, long fee) {
        if (fee <= 0) return;
        TravelFees.giveBack(player, fee, REFUND_REASON + destination.getId()).whenComplete((done, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.SEVERE, "Could not give " + fee + " herone back to " + player
                        + " who paid for travelling to the waypoint " + destination.getId() + " but did not arrive", error);
            }
        });
    }

    /**
     * Why the player cannot travel, null if they can. They have to stand at a waypoint of theirs, which also keeps
     * everyone in a dungeon where they are. Without a destination this is only about where they stand.
     */
    private @Nullable Component refusal(Player player, QPlayer qPlayer, RespawnPoint origin, @Nullable RespawnPoint destination) {
        Location from = origin.location();
        if (from == null || player.isDead() || !origin.isInRange(player.getLocation(), RANGE) || !origin.isUnlockedFor(qPlayer)) {
            return Component.translatable("qxl.travel.refused.away");
        }
        if (inCombat(player)) return Component.translatable("qxl.travel.refused.combat");
        if (plugin.getInstanceManager().getOccupiedInstance(qPlayer) != null) return Component.translatable("qxl.travel.refused.here");
        if (destination == null) return null;
        Location to = destination.location();
        if (to == null || to.getWorld() != from.getWorld() || !destination.isUnlockedFor(qPlayer)) {
            return Component.translatable("qxl.travel.refused.unknown");
        }
        // Waypoints with a pause between respawns keep it for arrivals, or the pause could be bought off
        if (!destination.canRespawn(qPlayer)) return Component.translatable("qxl.travel.refused.cooldown");
        for (Blocker blocker : BLOCKERS) {
            Component reason = blocker.check(player, from, to);
            if (reason != null) return reason;
        }
        return null;
    }

    private static boolean inCombat(Player player) {
        HCharacter character = Hecate.getInstance().getDatabaseManager().getCurrentCharacter(player);
        return character != null && character.isInCastMode();
    }

    /** Without Tyche or its answer nobody has money, so only free trips are left. */
    private CompletableFuture<Long> balance(UUID player) {
        if (!TravelFees.isAvailable()) return CompletableFuture.completedFuture(0L);
        return TravelFees.balance(player).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "Could not read the herone of " + player + " for travelling between waypoints", error);
            return 0L;
        });
    }

    private void sync(Runnable action) {
        if (Bukkit.isPrimaryThread()) action.run();
        else if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, action);
    }
}
