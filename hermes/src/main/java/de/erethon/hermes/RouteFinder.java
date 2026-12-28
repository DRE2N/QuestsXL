package de.erethon.hermes;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/** Finds places for the parts of a road, and tells whether players and wagons can walk from one to the next. */
final class RouteFinder {
    static final int RADIUS = 48;
    private static final int DIRECTIONS = 32;
    private static final int SUGGESTIONS = 4;
    private static final int NEAR = 8, FAR = 20, CAMP = 16, SHORTEST_END = 28, LONGEST_END = 44;
    /** Higher than this has to be climbed around, deeper than this hurts. */
    private static final int CLIMB = 1, DROP = 3;

    record Point(int x, int y, int z) {}

    /** @param climb blocks up and down along the way, less is better for a wagon */
    record Route(Point center, Point near, Point far, Point camp, Point end, int climb) {}

    /** @param at where the way is blocked, null if there is no ground at one of the ends */
    record Blocked(String from, String to, String reason, Point at) {}

    private record Ray(int direction, List<Point> points, int climb) {
        int length() {
            return points.size() - 1;
        }
    }

    private final BiFunction<Integer, Integer, Integer> ground;

    /** @param ground the height to stand on, null for water and for places that are not loaded */
    RouteFinder(BiFunction<Integer, Integer, Integer> ground) {
        this.ground = ground;
    }

    /** @return the best first, empty if nothing around the center can be walked to */
    List<Route> suggest(int x, int z) {
        List<Ray> rays = new ArrayList<>();
        for (int direction = 0; direction < DIRECTIONS; direction++) {
            Ray ray = ray(x, z, direction);
            if (ray != null) rays.add(ray);
        }
        List<Route> found = new ArrayList<>();
        Map<Route, int[]> directions = new LinkedHashMap<>();
        for (Ray far : rays) {
            if (far.length() < SHORTEST_END) continue;
            for (Ray near : rays) {
                int bend = DIRECTIONS / 2 - apart(far, near);
                if (near.length() < NEAR || bend > DIRECTIONS / 6) continue;
                Ray camp = rays.stream().filter(ray -> ray.length() >= CAMP && apart(ray, far) >= DIRECTIONS / 8 && apart(ray, near) >= DIRECTIONS / 8)
                        .min(Comparator.comparingInt(Ray::climb)).orElse(null);
                if (camp == null) continue;
                Route route = new Route(far.points().getFirst(), near.points().get(NEAR), far.points().get(FAR), camp.points().get(CAMP),
                        far.points().get(Math.min(LONGEST_END, far.length())), far.climb() + near.climb() + bend);
                found.add(route);
                directions.put(route, new int[]{far.direction(), near.direction()});
            }
        }
        found.sort(Comparator.comparingInt(Route::climb));
        List<Route> best = new ArrayList<>();
        for (Route route : found) {
            int direction = directions.get(route)[0];
            if (best.stream().allMatch(other -> apart(directions.get(other)[0], direction) >= DIRECTIONS / 8)) best.add(route);
            if (best.size() == SUGGESTIONS) break;
        }
        return best;
    }

    /** @return the parts of the way that cannot be walked in a straight line */
    List<Blocked> check(Map<String, Point> places) {
        List<Blocked> blocked = new ArrayList<>();
        for (String[] leg : new String[][]{{"near", "center"}, {"center", "far"}, {"far", "end"}, {"camp", "center"}}) {
            Point from = places.get(leg[0]), to = places.get(leg[1]);
            if (from == null || to == null) continue;
            Blocked problem = walk(leg[0], leg[1], from, to);
            if (problem != null) blocked.add(problem);
        }
        return blocked;
    }

    private Blocked walk(String from, String to, Point start, Point end) {
        int steps = Math.max(1, Math.max(Math.abs(end.x() - start.x()), Math.abs(end.z() - start.z())));
        Integer last = null;
        for (int step = 0; step <= steps; step++) {
            int x = start.x() + Math.round((end.x() - start.x()) * (float) step / steps), z = start.z() + Math.round((end.z() - start.z()) * (float) step / steps);
            Integer y = ground.apply(x, z);
            if (y == null) return new Blocked(from, to, "Water or unknown ground", new Point(x, last == null ? start.y() : last, z));
            if (last != null && (y - last > CLIMB || last - y > DROP)) return new Blocked(from, to, "Too steep", new Point(x, y, z));
            last = y;
        }
        return null;
    }

    private Ray ray(int x, int z, int direction) {
        double angle = 2 * Math.PI * direction / DIRECTIONS;
        List<Point> points = new ArrayList<>();
        int climb = 0;
        for (int distance = 0; distance <= LONGEST_END; distance++) {
            int px = x + (int) Math.round(Math.cos(angle) * distance), pz = z + (int) Math.round(Math.sin(angle) * distance);
            Integer y = ground.apply(px, pz);
            if (y == null) break;
            if (!points.isEmpty()) {
                int step = y - points.getLast().y();
                if (step > CLIMB || -step > DROP) break;
                climb += Math.abs(step);
            }
            points.add(new Point(px, y, pz));
        }
        return points.isEmpty() ? null : new Ray(direction, points, climb);
    }

    private static int apart(Ray left, Ray right) {
        return apart(left.direction(), right.direction());
    }

    private static int apart(int left, int right) {
        int difference = Math.abs(left - right);
        return Math.min(difference, DIRECTIONS - difference);
    }
}
