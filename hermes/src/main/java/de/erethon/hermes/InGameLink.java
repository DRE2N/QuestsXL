package de.erethon.hermes;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.livingworld.worldpoints.PlaceMarkers;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** Connects the web editor to the character of the person who uses it. */
final class InGameLink implements Listener {
    private static final int PICK_SECONDS = 60;
    private static final int MARKER_SECONDS = 60;
    private static final int MOST_MARKERS = 60;

    record Place(String world, double x, double y, double z, float yaw, float pitch) {
        static Place of(Location location) {
            return new Place(location.getWorld().getName(), round(location.getX()), round(location.getY()), round(location.getZ()),
                    Math.round(location.getYaw()), Math.round(location.getPitch()));
        }

        private static double round(double value) {
            return Math.round(value * 10) / 10d;
        }
    }

    record Marker(String label, double x, double y, double z) {}
    record Dot(String name, String kind, double x, double y, double z) {}
    record TestStart(boolean started, String note) {}

    private final Hermes plugin;
    private final Map<UUID, CompletableFuture<Place>> picks = new ConcurrentHashMap<>();

    InGameLink(Hermes plugin) {
        this.plugin = plugin;
    }

    /** Runs on the main thread and waits for the result. */
    <T> T onServer(Supplier<T> action) {
        CompletableFuture<T> result = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                result.complete(action.get());
            } catch (RuntimeException exception) {
                result.completeExceptionally(exception);
            }
        });
        try {
            return result.orTimeout(5, TimeUnit.SECONDS).join();
        } catch (java.util.concurrent.CompletionException exception) {
            if (exception.getCause() instanceof IllegalArgumentException refused) throw refused;
            throw exception;
        }
    }

    boolean isOnline(HermesWebUser user) {
        return Bukkit.getPlayer(user.playerId()) != null;
    }

    Place position(HermesWebUser user) {
        return onServer(() -> Place.of(player(user).getLocation()));
    }

    void teleport(HermesWebUser user, Place target) {
        onServer(() -> {
            Player player = player(user);
            Location location = new Location(WorldMap.world(target.world), target.x, target.y, target.z, player.getYaw(), player.getPitch());
            // Coordinates of blocks point to their corner.
            if (target.x == Math.floor(target.x) && target.z == Math.floor(target.z)) location.add(.5, 0, .5);
            player.teleportAsync(location);
            return null;
        });
    }

    /** Lets the player click a block. The result is null if they don't in time or ask for another one. */
    CompletableFuture<Place> pick(HermesWebUser user) {
        CompletableFuture<Place> pick = new CompletableFuture<Place>().completeOnTimeout(null, PICK_SECONDS, TimeUnit.SECONDS);
        onServer(() -> {
            Player player = player(user);
            CompletableFuture<Place> previous = picks.put(player.getUniqueId(), pick);
            if (previous != null) previous.complete(null);
            pick.whenComplete((place, exception) -> picks.remove(player.getUniqueId(), pick));
            player.sendActionBar(german(player) ? Component.text("Klicke auf einen Block, um ihn in Hermes zu verwenden", NamedTextColor.GOLD)
                    : Component.text("Click a block to use it in Hermes", NamedTextColor.GOLD));
            return null;
        });
        return pick;
    }

    void cancelPick(HermesWebUser user) {
        CompletableFuture<Place> pick = picks.remove(user.playerId());
        if (pick != null) pick.complete(null);
    }

    void show(HermesWebUser user, String world, List<Marker> markers) {
        if (markers.size() > MOST_MARKERS) throw new IllegalArgumentException("At most " + MOST_MARKERS + " places can be shown at once.");
        onServer(() -> {
            Player player = player(user);
            if (!player.getWorld().getName().equals(world)) throw new IllegalArgumentException("You are in another world.");
            QuestsXL.get().getWorldPointsManager().getMarkers().show(player, markers.stream().map(marker -> new PlaceMarkers.Marker(
                    Component.text("◆ ", NamedTextColor.GOLD).append(Component.text(marker.label, NamedTextColor.WHITE)),
                    new Location(player.getWorld(), marker.x + .5, marker.y + 1.5, marker.z + .5))).toList(), MARKER_SECONDS);
            return null;
        });
    }

    /** The players in the area and the mobs of a running event. */
    List<Dot> dots(HermesWebUser user, String worldName, int x, int z, int radius, String eventId) {
        return onServer(() -> {
            List<Dot> dots = new ArrayList<>();
            for (Player player : WorldMap.world(worldName).getPlayers()) {
                Location at = player.getLocation();
                if (Math.abs(at.getX() - x) > radius || Math.abs(at.getZ() - z) > radius) continue;
                dots.add(new Dot(player.getName(), player.getUniqueId().equals(user.playerId()) ? "you" : "player", at.getX(), at.getY(), at.getZ()));
            }
            QEvent event = eventId.isBlank() ? null : QuestsXL.get().getEventManager().getByID(eventId);
            if (event != null) {
                for (UUID id : event.getOwnedMobIds()) {
                    Entity mob = Bukkit.getEntity(id);
                    if (mob != null) dots.add(new Dot(mob.getName(), "mob", mob.getX(), mob.getY(), mob.getZ()));
                }
            }
            return dots;
        });
    }

    /** Starts the published version of an event without rewards, with the player at the center. */
    TestStart startTest(HermesWebUser user, String eventId) {
        return onServer(() -> {
            Player player = player(user);
            QEvent event = event(eventId);
            Location center = event.getLocation();
            if (event.isPlaytest()) event.stopPlaytest();
            boolean away = !player.getWorld().equals(center.getWorld()) || player.getLocation().distanceSquared(center) > (double) event.getRange() * event.getRange();
            if (away) player.teleport(center.clone().add(.5, 0, .5));
            if (!event.startPlaytest()) {
                return new TestStart(false, "The event did not start. It is already running, or an incident or event chain uses this place.");
            }
            boolean counts = player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE;
            return new TestStart(true, counts ? "" : "You are in " + player.getGameMode().name().toLowerCase(java.util.Locale.ROOT)
                    + " mode, so the event does not count you as a player.");
        });
    }

    /** Starts a run through a dungeon as it is in the editor, for the player alone. */
    void playDungeon(HermesWebUser user, String id, String yaml, long seed, int level, int chamber) {
        var run = HermesDungeons.run(id, yaml, seed, level, chamber);
        onServer(() -> {
            run.accept(player(user));
            return null;
        });
    }

    void stopTest(String eventId) {
        onServer(() -> {
            QEvent event = event(eventId);
            if (!event.isPlaytest()) throw new IllegalArgumentException("This event is not being tested.");
            event.stopPlaytest();
            return null;
        });
    }

    private static QEvent event(String id) {
        QEvent event = QuestsXL.get().getEventManager().getByID(id);
        if (event == null) throw new IllegalArgumentException("This event is not loaded on the server. Publish it first.");
        return event;
    }

    Hermes plugin() {
        return plugin;
    }

    static Player player(HermesWebUser user) {
        Player player = Bukkit.getPlayer(user.playerId());
        if (player == null) throw new IllegalArgumentException("Join the server as " + user.playerName() + " to use this.");
        return player;
    }

    private static boolean german(Player player) {
        return player.locale().getLanguage().equals("de");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getClickedBlock() == null
                || event.getAction() != Action.RIGHT_CLICK_BLOCK && event.getAction() != Action.LEFT_CLICK_BLOCK) return;
        CompletableFuture<Place> pick = picks.remove(event.getPlayer().getUniqueId());
        if (pick == null) return;
        event.setCancelled(true);
        pick.complete(Place.of(event.getClickedBlock().getLocation()));
        event.getPlayer().sendActionBar(german(event.getPlayer()) ? Component.text("Übernommen", NamedTextColor.GREEN) : Component.text("Got it", NamedTextColor.GREEN));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        CompletableFuture<Place> pick = picks.remove(event.getPlayer().getUniqueId());
        if (pick != null) pick.complete(null);
    }
}
