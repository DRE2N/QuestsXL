package de.erethon.questsxl.listener;

import de.erethon.questsxl.location.NamedLocation;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Where the tutorial takes place, read from the named locations {@code tutorial.*}. Everything the quest itself
 * needs, like the spawns of the bandits, is referenced there and not listed here.
 *
 * @param checkpoints the arrival spot and then every checkpoint, in the order players reach them
 * @param spots       the checkpoints and every other place of the way, for telling who is nearby
 * @param fight       the area every player has to themselves during the tutorial, or null if its corners are not set
 */
record TutorialPlaces(String world, List<NamedLocation> checkpoints, List<NamedLocation> spots, BoundingBox fight) {

    static final String GROUP = "tutorial";
    static final String START = "tutorial.start";
    /** Followed by 1, 2, 3... The first number that is not set ends the list. */
    static final String CHECKPOINT = "tutorial.checkpoint_";
    static final String FIGHT_CORNER_1 = "tutorial.fight_corner_1";
    static final String FIGHT_CORNER_2 = "tutorial.fight_corner_2";

    private static final List<String> SPOTS = List.of("tutorial.guard", "tutorial.bandits", "tutorial.captain", "tutorial.ambush", "tutorial.envoys",
            "tutorial.envoy_blue", "tutorial.envoy_green", "tutorial.envoy_red", "tutorial.farewell");

    /** How far around each place nobody can build. The tutorial may stand next to places that have nothing to do with it. */
    private static final double PROTECTED = 30;
    private static final double PROTECTED_BELOW = 20;
    private static final double PROTECTED_ABOVE = 40;
    /** How far around each place players who do the tutorial are looked after. */
    private static final double NEARBY = 60;
    private static final double NEARBY_HEIGHT = 80;
    private static final double AT_START = 10;
    /** A larger fight area means that only one of its corners has been moved so far. */
    private static final double FIGHT_LIMIT = 300;
    private static final double FALL_DEPTH = 16;
    /** Players are held back a little before the edge of the fight area. */
    private static final double FIGHT_MARGIN = 3;

    /** @return null if there is no arrival spot */
    static TutorialPlaces read(Function<String, Optional<NamedLocation>> locations) {
        NamedLocation start = locations.apply(START).orElse(null);
        if (start == null) return null;
        List<NamedLocation> checkpoints = new ArrayList<>();
        checkpoints.add(start);
        for (int i = 1; ; i++) {
            NamedLocation checkpoint = locations.apply(CHECKPOINT + i).orElse(null);
            if (checkpoint == null) break;
            if (checkpoint.world().equals(start.world())) checkpoints.add(checkpoint);
        }
        List<NamedLocation> spots = new ArrayList<>(checkpoints);
        for (String id : SPOTS) locations.apply(id).filter(spot -> spot.world().equals(start.world())).ifPresent(spots::add);
        return new TutorialPlaces(start.world(), List.copyOf(checkpoints), List.copyOf(spots),
                fightArea(start.world(), locations.apply(FIGHT_CORNER_1).orElse(null), locations.apply(FIGHT_CORNER_2).orElse(null)));
    }

    /** Both corner blocks belong to the area. */
    private static BoundingBox fightArea(String world, NamedLocation a, NamedLocation b) {
        if (a == null || b == null || !a.world().equals(world) || !b.world().equals(world)) return null;
        if (Math.abs(a.x() - b.x()) > FIGHT_LIMIT || Math.abs(a.z() - b.z()) > FIGHT_LIMIT) return null;
        return new BoundingBox(
                Math.floor(Math.min(a.x(), b.x())), Math.floor(Math.min(a.y(), b.y())), Math.floor(Math.min(a.z(), b.z())),
                Math.floor(Math.max(a.x(), b.x())) + 1, Math.floor(Math.max(a.y(), b.y())) + 1, Math.floor(Math.max(a.z(), b.z())) + 1);
    }

    /** Whether players who do the tutorial are looked after here. */
    boolean isNearby(String world, double x, double y, double z) {
        return isAround(world, x, y, z, NEARBY, NEARBY_HEIGHT, NEARBY_HEIGHT);
    }

    /** Same as above for any height. */
    boolean isNearby(String world, double x, double z) {
        return isAround(world, x, 0, z, NEARBY, Double.MAX_VALUE, Double.MAX_VALUE);
    }

    boolean isProtected(String world, double x, double y, double z) {
        return isAround(world, x, y, z, PROTECTED, PROTECTED_BELOW, PROTECTED_ABOVE)
                || fight != null && this.world.equals(world) && fight.contains(x, y, z);
    }

    boolean isAtStart(String world, double x, double y, double z) {
        return this.world.equals(world) && isAround(checkpoints.getFirst(), x, y, z, AT_START, AT_START, AT_START);
    }

    private boolean isAround(String world, double x, double y, double z, double radius, double below, double above) {
        if (!this.world.equals(world)) return false;
        for (NamedLocation spot : spots) {
            if (isAround(spot, x, y, z, radius, below, above)) return true;
        }
        return false;
    }

    private static boolean isAround(NamedLocation spot, double x, double y, double z, double radius, double below, double above) {
        return Math.abs(x - spot.x()) <= radius && Math.abs(z - spot.z()) <= radius && y >= spot.y() - below && y <= spot.y() + above;
    }

    /** The checkpoint at the beginning of the closest piece of the way, so a fall never skips anything. */
    NamedLocation checkpoint(double x, double z) {
        return checkpoints.get(section(x, z));
    }

    boolean isFallen(double x, double y, double z) {
        int section = section(x, z);
        double lowest = checkpoints.get(section).y();
        if (section + 1 < checkpoints.size()) lowest = Math.min(lowest, checkpoints.get(section + 1).y());
        return y < lowest - FALL_DEPTH;
    }

    private int section(double x, double z) {
        int best = 0;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < checkpoints.size(); i++) {
            NamedLocation from = checkpoints.get(i);
            NamedLocation to = checkpoints.get(Math.min(i + 1, checkpoints.size() - 1));
            double dx = to.x() - from.x();
            double dz = to.z() - from.z();
            double length = dx * dx + dz * dz;
            double t = length == 0 ? 0 : Math.clamp(((x - from.x()) * dx + (z - from.z()) * dz) / length, 0, 1);
            double offX = x - (from.x() + t * dx);
            double offZ = z - (from.z() + t * dz);
            double distance = offX * offX + offZ * offZ;
            // Standing exactly on a checkpoint counts as having reached it
            if (distance <= bestDistance) {
                best = i;
                bestDistance = distance;
            }
        }
        return best;
    }

    /** Whether this place is within the fight area and not at its edge. The height does not matter. */
    boolean isInFight(double x, double z) {
        return fight != null && x >= fight.getMinX() + FIGHT_MARGIN && x <= fight.getMaxX() - FIGHT_MARGIN
                && z >= fight.getMinZ() + FIGHT_MARGIN && z <= fight.getMaxZ() - FIGHT_MARGIN;
    }
}
