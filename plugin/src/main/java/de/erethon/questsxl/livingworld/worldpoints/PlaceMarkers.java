package de.erethon.questsxl.livingworld.worldpoints;

import net.kyori.adventure.text.Component;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Labels only one player sees, hanging in the sky in the direction of far places. They show through terrain. */
public final class PlaceMarkers {

    public record Marker(Component text, Location target) {}

    private static final double DISTANCE = 22;
    private static final int MOVE_TICKS = 2;

    private final Plugin plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();

    public PlaceMarkers(Plugin plugin) {
        this.plugin = plugin;
    }

    /** Replaces the labels the player currently sees. */
    public void show(Player player, List<Marker> markers, int seconds) {
        clear(player.getUniqueId());
        if (markers.isEmpty()) return;
        Session session = new Session(player, markers, seconds * 20);
        sessions.put(player.getUniqueId(), session);
        session.runTaskTimer(plugin, MOVE_TICKS, MOVE_TICKS);
    }

    public boolean isShowing(UUID player) {
        return sessions.containsKey(player);
    }

    public void clear(UUID player) {
        Session session = sessions.remove(player);
        if (session != null) session.remove();
    }

    public void clearAll() {
        List.copyOf(sessions.keySet()).forEach(this::clear);
    }

    private static Location position(Player player, Location target) {
        Location eye = player.getEyeLocation();
        Vector direction = target.toVector().subtract(eye.toVector());
        double length = direction.length();
        if (length < 1) return eye;
        return eye.add(direction.multiply(Math.min(DISTANCE, length) / length)).setRotation(0, 0);
    }

    private final class Session extends BukkitRunnable {
        private final Player player;
        private final List<Marker> markers;
        private final List<TextDisplay> displays = new ArrayList<>();
        private int ticks;

        private Session(Player player, List<Marker> markers, int ticks) {
            this.player = player;
            this.markers = List.copyOf(markers);
            this.ticks = ticks;
            for (Marker marker : this.markers) {
                displays.add(player.getWorld().spawn(position(player, marker.target()), TextDisplay.class, display -> {
                    display.setVisibleByDefault(false);
                    display.setPersistent(false);
                    display.setBillboard(Display.Billboard.CENTER);
                    display.setSeeThrough(true);
                    display.setShadowed(true);
                    display.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                    display.setBrightness(new Display.Brightness(15, 15));
                    display.setTeleportDuration(MOVE_TICKS);
                    display.text(marker.text());
                }));
            }
            displays.forEach(display -> player.showEntity(plugin, display));
        }

        @Override
        public void run() {
            ticks -= MOVE_TICKS;
            if (ticks <= 0 || !player.isOnline() || displays.isEmpty() || displays.getFirst().getWorld() != player.getWorld()) {
                sessions.remove(player.getUniqueId(), this);
                remove();
                return;
            }
            for (int i = 0; i < displays.size(); i++) {
                displays.get(i).teleport(position(player, markers.get(i).target()));
            }
        }

        private void remove() {
            cancel();
            displays.forEach(TextDisplay::remove);
        }
    }
}
