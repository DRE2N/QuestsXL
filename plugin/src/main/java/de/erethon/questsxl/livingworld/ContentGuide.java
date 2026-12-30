package de.erethon.questsxl.livingworld;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.Completable;
import de.erethon.questsxl.common.script.QLocation;
import de.erethon.questsxl.common.script.QTranslatable;
import de.erethon.questsxl.component.objective.ActiveObjective;
import de.erethon.questsxl.livingworld.explorables.PointOfInterest;
import de.erethon.questsxl.livingworld.explorables.LootChest;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.scoreboard.SidebarFont;
import de.erethon.questsxl.quest.ActiveQuest;
import de.erethon.questsxl.livingworld.respawn.RespawnPoint;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public class ContentGuide {

    static char LEFT = '←';
    static char FORWARD_RIGHT = '↗';
    static char RIGHT = '→';
    static char FORWARD_LEFT = '↖';
    static char BACKWARD = '↓';
    static char BACKWARD_RIGHT = '↘';
    static char FORWARD = '↑';
    static char BACKWARD_LEFT = '↙';
    static char UNKNOWN = '-';
    static char UP = '▲';
    static char DOWN = '▼';
    static char SAME = '◆';

    public static final double MAX_DISTANCE_FOR_HINT = 64;
    private static final double ARRIVAL_DISTANCE = 6;
    private static final double WAYPOINT_DISTANCE = 12;
    private static final int ARRIVED_TICKS = 70;
    private static final TextColor ARROW = TextColor.color(0xF0C878);
    private static final TextColor NAME = TextColor.color(0xF1ECE2);
    private static final TextColor DISTANCE = TextColor.color(0xA8ADA9);
    private static final TextColor DISCOVERY = TextColor.color(0xC79BEA);
    private static final int UPDATE_INTERVAL_TICKS = 1;
    private static final int TARGET_REFRESH_INTERVAL_TICKS = 25;

    private final QPlayer player;
    private final PlayerExplorer explorer;
    private BukkitRunnable task;
    private Explorable closest;
    private double distance = 0;
    private int ticksUntilTargetRefresh = 0;
    private Component status;
    private Target course;
    private Target tracked;
    private Target objective;
    private Target target;
    private Component arrived;
    private int arrivedTicks;
    private boolean shownOnMap;
    private Target discovery;
    private Explorable discovered;
    private boolean discoveryRevealed;
    // What the hint in the sidebar was built from
    private Component hint;
    private Target hintTarget;
    private char hintMarker;
    private long hintDistance;

    /** What the guide can lead to. */
    public enum Kind { COURSE, PLACE, WAYPOINT, EVENT, QUEST, DISCOVERY }

    public record Target(String id, Kind kind, Component name, Location location) {
    }

    public ContentGuide(QPlayer player, PlayerExplorer explorer) {
        this.player = player;
        this.explorer = explorer;
    }

    public void start() {
        if (task != null) return;
        task = new BukkitRunnable() {
            @Override
            public void run() {
                if (ticksUntilTargetRefresh <= 0) {
                    updateClosestExplorable();
                    updateObjective();
                    ticksUntilTargetRefresh = TARGET_REFRESH_INTERVAL_TICKS;
                }
                ticksUntilTargetRefresh -= UPDATE_INTERVAL_TICKS;
                updateTarget();
                updateText();
            }
        };
        task.runTaskTimer(QuestsXL.get(), 0, UPDATE_INTERVAL_TICKS);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        closest = null;
        status = null;
        course = null;
        target = null;
        arrivedTicks = 0;
        player.setContentGuideText(null);
    }

    /** Shown instead of any hint until cleared with null, e.g. while on a course. */
    public void setStatus(Component status) {
        this.status = status;
        course = null;
    }

    /** Like {@link #setStatus(Component)}, and leads to the next gate. */
    public void setCourse(Component status, String id, Component name, Location gate) {
        this.status = status;
        course = new Target(id, Kind.COURSE, name, gate);
    }

    /** Where the player is being led right now, null if nowhere. */
    public Target getTarget() {
        return target;
    }

    /** A minimap shows the target with its distance, so the sidebar does not repeat it. */
    public void setShownOnMap(boolean shownOnMap) {
        this.shownOnMap = shownOnMap;
    }

    /** Points the way to a place at any distance until the player arrives or picks another one. */
    public void track(String id, Component name, Location location) {
        tracked = new Target(id, Kind.PLACE, name, location.clone());
    }

    /** Like {@link #track(String, Component, Location)} for a place picked on a map, where the height does not matter. */
    public void trackWaypoint(String id, Component name, Location location) {
        tracked = new Target(id, Kind.WAYPOINT, name, location.clone());
    }

    public void stopTracking() {
        tracked = null;
    }

    public boolean isTracking() {
        return tracked != null;
    }

    public boolean isTracking(String id) {
        return tracked != null && id.equals(tracked.id());
    }

    private void updateClosestExplorable() {
        Explorable newClosest = null;
        double closestDistance = Double.MAX_VALUE;

        // First, check for unexplored items in the current closest set
        if (explorer.getCurrentClosestSet() != null && !explorer.hasCompletedSet(explorer.getCurrentClosestSet())) {
            Explorable setClosest = getClosestUnexploredInSet(explorer.getCurrentClosestSet());
            if (setClosest != null && distance < closestDistance) {
                newClosest = setClosest;
                closestDistance = distance;
            }
        }

        QuestsXL plugin = QuestsXL.get();
        Location playerLoc = player.getPlayer().getLocation();

        // Check explorables in exploration sets
        for (ExplorationSet set : plugin.getExploration().getSets()) {
            Location average = set.averageLocation();
            if (average == null || average.getWorld() != playerLoc.getWorld()) {
                continue;
            }
            if (average.distanceSquared(playerLoc) > 64 * 64) { // Skip sets that are too far away
                continue;
            }
            for (Explorable explorable : set.entries()) {
                if (explorable instanceof PointOfInterest poi) {
                    double dist = poi.location().distance(playerLoc);
                    if (dist < closestDistance && dist <= MAX_DISTANCE_FOR_HINT && !explorer.hasExplored(poi)) {
                        newClosest = poi;
                        closestDistance = dist;
                    }
                } else if (explorable instanceof LootChest chest) {
                    double dist = chest.location().distance(playerLoc);
                    if (dist < closestDistance && dist <= MAX_DISTANCE_FOR_HINT
                            && !plugin.getLootChestManager().hasPlayerLootedChest(player, chest.id())) {
                        newClosest = chest;
                        closestDistance = dist;
                    }
                } else if (explorable instanceof RespawnPoint respawnPoint) {
                    double dist = respawnPoint.location().distance(playerLoc);
                    if (dist < closestDistance && dist <= MAX_DISTANCE_FOR_HINT
                            && respawnPoint.isVisibleTo(player) && !respawnPoint.isUnlockedFor(player)) {
                        newClosest = respawnPoint;
                        closestDistance = dist;
                    }
                }
            }
        }

        // Check standalone explorables (including standalone respawn points)
        for (Explorable explorable : plugin.getExploration().getStandaloneExplorables()) {
            if (explorable.location().getWorld() != playerLoc.getWorld()) {
                continue;
            }
            if (explorable.location().distanceSquared(playerLoc) > 64 * 64) { // Skip if too far away
                continue;
            }

            if (explorable instanceof RespawnPoint respawnPoint) {
                double dist = respawnPoint.location().distance(playerLoc);
                if (dist < closestDistance && dist <= MAX_DISTANCE_FOR_HINT
                        && respawnPoint.isVisibleTo(player) && !respawnPoint.isUnlockedFor(player)) {
                    newClosest = respawnPoint;
                    closestDistance = dist;
                }
            } else {
                double dist = explorable.location().distance(playerLoc);
                if (dist < closestDistance && dist <= MAX_DISTANCE_FOR_HINT && !explorer.hasExplored(explorable)) {
                    newClosest = explorable;
                    closestDistance = dist;
                }
            }
        }

        // Update distance for the chosen closest explorable
        closest = newClosest;
        distance = closestDistance;
    }

    private void updateTarget() {
        Location from = player.getPlayer().getLocation();
        // The way to an incident ends where it begins, from there on its objectives show the way.
        if (tracked != null && objective != null && leadsToIncident(tracked, from)) stopTracking();
        Target next = course != null ? course : tracked;
        if (next == null || next.location().getWorld() != from.getWorld()) {
            next = objective;
        }
        if (next == null && closest != null && closest.location().getWorld() == from.getWorld()
                && closest.location().distanceSquared(from) <= MAX_DISTANCE_FOR_HINT * MAX_DISTANCE_FOR_HINT) {
            next = discoveryTarget();
        }
        if (next != null && next == tracked && hasReached(next, from)) {
            arrive(next);
            next = null;
        }
        target = next;
    }

    /** The name only changes once the player has seen the place. */
    private Target discoveryTarget() {
        boolean revealed = explorer.isRevealed(closest);
        if (discovery == null || discovered != closest || discoveryRevealed != revealed) {
            discovery = new Target(closest.id(), Kind.DISCOVERY, discoveryName(closest), closest.location());
            discovered = closest;
            discoveryRevealed = revealed;
        }
        return discovery;
    }

    private boolean leadsToIncident(Target place, Location from) {
        QEvent event = player.getTrackedEvent();
        if (event == null || !event.isIncident() || !place.location().getWorld().equals(from.getWorld())) return false;
        Location center = event.getCenterLocation();
        return Math.hypot(place.location().getX() - center.getX(), place.location().getZ() - center.getZ()) <= WAYPOINT_DISTANCE;
    }

    private static boolean hasReached(Target place, Location from) {
        if (place.kind() == Kind.WAYPOINT) {
            return Math.hypot(place.location().getX() - from.getX(), place.location().getZ() - from.getZ()) <= WAYPOINT_DISTANCE;
        }
        return place.location().distance(from) <= ARRIVAL_DISTANCE;
    }

    private void arrive(Target place) {
        stopTracking();
        arrived = SidebarFont.symbol(SidebarFont.Symbol.DONE, SidebarFont.available(player.getPlayer())).append(Component.space()).append(place.name().colorIfAbsent(NAME));
        arrivedTicks = ARRIVED_TICKS;
        Player arriving = player.getPlayer();
        arriving.playSound(arriving.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.9f, 1.2f);
        arriving.playSound(arriving.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.5f, 1.5f);
    }

    /** Names are only given away once the player has seen the place. */
    private Component discoveryName(Explorable explorable) {
        return switch (explorable) {
            case RespawnPoint point -> Component.translatable("qxl.guide.respawn", point.displayName().get());
            case LootChest ignored -> Component.translatable("qxl.guide.chest");
            default -> explorer.isRevealed(explorable) ? explorable.displayName().get() : Component.translatable("qxl.guide.undiscovered");
        };
    }

    private void updateText() {
        if (arrivedTicks > 0) {
            arrivedTicks--;
        }
        if (status != null) {
            player.setContentGuideText(status);
        } else if (arrivedTicks > 0) {
            player.setContentGuideText(arrived);
        } else if (target == null || shownOnMap) {
            player.setContentGuideText(null);
        } else {
            player.setContentGuideText(hint());
        }
    }

    private Component hint() {
        Location from = player.getPlayer().getLocation();
        char marker = getDirectionalMarker(from, target.location());
        double blocks = target.location().distance(from);
        long shown = shownDistance(blocks);
        if (hint == null || hintTarget != target || hintMarker != marker || hintDistance != shown) {
            hint = Component.text(marker + " ", target.kind() == Kind.DISCOVERY ? DISCOVERY : ARROW)
                    .append(target.name().colorIfAbsent(NAME))
                    .append(Component.text(" " + distance(blocks), DISTANCE));
            hintTarget = target;
            hintMarker = marker;
            hintDistance = shown;
        }
        return hint;
    }

    /** Equal for all distances that {@link #distance} shows as the same text. */
    static long shownDistance(double blocks) {
        long meters = Math.round(blocks);
        return meters < 1000 ? meters : 1000 + (long) Math.floor(blocks / 100);
    }

    static String distance(double blocks) {
        long meters = Math.round(blocks);
        return meters < 1000 ? meters + " m" : String.format(Locale.ROOT, "%.1f km", Math.floor(blocks / 100) / 10);
    }

    /** The closest objective of the tracked event or quest that leads to a fixed place. */
    private void updateObjective() {
        Target found = null;
        QEvent event = player.getTrackedEvent();
        if (event != null) {
            found = closestObjective(event.getCurrentObjectives(), null, Kind.EVENT, event.id(), event.displayName());
        }
        ActiveQuest quest = player.getTrackedQuest();
        if (found == null && quest != null) {
            found = closestObjective(player.getCurrentObjectives(), quest.getQuest(), Kind.QUEST, quest.getQuest().id(), quest.getQuest().displayName());
        }
        objective = found;
    }

    private Target closestObjective(Set<ActiveObjective> objectives, Completable owner, Kind kind, String id, QTranslatable name) {
        Location from = player.getPlayer().getLocation();
        Location best = null;
        QTranslatable bestName = name;
        // Nobody knows the places of incidents, so their mobs are shown as well.
        QEvent mobs = kind == Kind.EVENT && player.getTrackedEvent() != null && player.getTrackedEvent().isIncident() ? player.getTrackedEvent() : null;
        for (ActiveObjective active : objectives) {
            if (active.isCompleted() || owner != null && active.getCompletable() != owner || active.getObjective().isHidden()) {
                continue;
            }
            if (mobs != null) {
                for (UUID mobId : mobs.getOwnedMobIds()) {
                    Entity mob = Bukkit.getEntity(mobId);
                    if (mob == null || mob.isDead() || mob.getWorld() != from.getWorld() || !active.getObjective().leadsTo(mob)) continue;
                    Location location = mob.getLocation();
                    if (best == null || location.distanceSquared(from) < best.distanceSquared(from)) {
                        best = location;
                        bestName = nameOf(active, kind, name);
                    }
                }
            }
            QLocation goal = active.getObjective().guideLocation();
            if (goal == null || !goal.isFixed()) {
                continue;
            }
            Location location;
            try {
                location = goal.get(from);
            } catch (IllegalArgumentException | IllegalStateException e) {
                continue; // Reported where the objective is loaded
            }
            if (location.getWorld() == from.getWorld() && (best == null || location.distanceSquared(from) < best.distanceSquared(from))) {
                best = location;
                bestName = nameOf(active, kind, name);
            }
        }
        return best == null ? null : new Target(id, kind, bestName == null ? Component.text(id) : bestName.get(), best);
    }

    /** The name of an event is already above its objectives. */
    private static QTranslatable nameOf(ActiveObjective active, Kind kind, QTranslatable name) {
        QTranslatable goal = kind == Kind.EVENT ? active.getObjective().guideName() : null;
        return goal == null ? name : goal;
    }

    private Explorable getClosestInSet(ExplorationSet set) {
        Explorable closest = set.getClosest(player.getPlayer().getLocation());
        if (closest == null) {
            distance = 0;
            return null;
        }
        if (closest.location().getWorld() != player.getPlayer().getLocation().getWorld()) {
            distance = 0;
            return null;
        }
        distance = Math.sqrt(closest.location().distanceSquared(player.getPlayer().getLocation()));
        return closest;
    }

    private Explorable getClosestUnexploredInSet(ExplorationSet set) {
        Explorable closest = set.getClosestUnexplored(player.getPlayer().getLocation(), explorer.getExploredInSet(set));
        if (closest == null) {
            distance = 0;
            return null;
        }
        if (closest.location().getWorld() != player.getPlayer().getLocation().getWorld()) {
            distance = 0;
            return null;
        }
        distance = Math.sqrt(closest.location().distanceSquared(player.getPlayer().getLocation()));
        return closest;
    }

    public static char getDirectionalMarker(Player player, Location toLoc) {
        return getDirectionalMarker(player.getLocation(), toLoc);
    }

    private static char getDirectionalMarker(Location fromLoc, Location toLoc) {
        if (toLoc.getWorld() != fromLoc.getWorld()) {
            return UNKNOWN;
        }
        // The length of the vectors does not change the angle
        double x1 = toLoc.getX() - fromLoc.getX();
        double z1 = toLoc.getZ() - fromLoc.getZ();
        if (x1 == 0 && z1 == 0 && toLoc.getY() == fromLoc.getY()) {
            return UNKNOWN;
        }
        Vector fromVector = fromLoc.getDirection();
        double x2 = fromVector.getX();
        double z2 = fromVector.getZ();
        double angle = Math.atan2(x1*z2-z1*x2, x1*x2+z1*z2) * 180 / Math.PI;

        if (angle >= -22.5 && angle <= 22.5) {
            return FORWARD;
        }
        if (angle >= 22.5 && angle <= 67.5) {
            // Looking forward right, target is more on the left
            return FORWARD_LEFT;
        }
        if (angle <= -22.5 && angle >= -67.5) {
            // Looking forward left
            return FORWARD_RIGHT;
        }
        if (angle >= 67.5 && angle <= 112.5) {
            // Looking right
            return LEFT;
        }
        if (angle <= -67.5 && angle >= -112.5) {
            // Looking left
            return RIGHT;
        }
        if (angle <= -112.5 && angle >= -157.5) {
            return BACKWARD_RIGHT;
        }
        if (angle >= 112.5 && angle <= 157.5) {
            return BACKWARD_LEFT;
        }
        if (angle >= 157.5 || angle <= -157.5) {
            return BACKWARD;
        }
        return UNKNOWN;
    }

    public char getVerticalMarker(Location toLoc) {
        Location fromLoc = player.getLocation().clone();
        int fromY = fromLoc.getBlockY();
        int toY = toLoc.getBlockY();
        if (fromY < toY) {
            return UP;
        }
        // toY + 1 because of jumping
        if (fromY > toY + 1) {
            return DOWN;
        }
        return SAME;
    }
}
