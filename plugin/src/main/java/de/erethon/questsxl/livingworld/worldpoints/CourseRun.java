package de.erethon.questsxl.livingworld.worldpoints;

import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

/** One player's attempt at a course. The clock only starts once they leave the first gate. */
final class CourseRun {

    enum Step { RUNNING, GATE, FINISHED, OUT_OF_TIME, LOST }

    /** Further than any horse or glider gets in one tick. */
    private static final double TELEPORT_DISTANCE = 12;

    private final WorldPointsConfig.Course course;
    private final int graceTicks;
    private Vector last;
    private int next = 1;
    private int ticks;
    private int idleTicks;
    private boolean started;

    CourseRun(WorldPointsConfig.Course course, Vector position) {
        this.course = course;
        this.last = position.clone();
        this.graceTicks = course.type() == WorldPointsConfig.CourseType.FLIGHT ? 40 : 30;
    }

    /** @param moving whether the player still glides, or still rides */
    @NotNull Step tick(Vector position, boolean moving) {
        Vector from = last;
        last = position.clone();
        if (from.distanceSquared(position) > TELEPORT_DISTANCE * TELEPORT_DISTANCE) return Step.LOST;
        idleTicks = moving ? 0 : idleTicks + 1;
        if (idleTicks > graceTicks) return Step.LOST;
        double radius = course.radius();
        if (!started) {
            if (position.distanceSquared(course.gates().getFirst()) <= radius * radius) return Step.RUNNING;
            started = true;
        }
        ticks++;
        if (ticks > course.maxSeconds() * 20) return Step.OUT_OF_TIME;
        if (distanceToPath(course.gates().get(next), from, position) > radius) return Step.RUNNING;
        next++;
        return next >= course.gates().size() ? Step.FINISHED : Step.GATE;
    }

    /** Fast players skip several blocks per tick, so the whole way since the last tick counts. */
    static double distanceToPath(Vector point, Vector from, Vector to) {
        Vector path = to.clone().subtract(from);
        double length = path.lengthSquared();
        double part = length < 1.0E-6 ? 0 : Math.clamp(point.clone().subtract(from).dot(path) / length, 0, 1);
        return from.clone().add(path.multiply(part)).distance(point);
    }

    WorldPointsConfig.Course course() {
        return course;
    }

    int next() {
        return next;
    }

    boolean started() {
        return started;
    }

    long millis() {
        return ticks * 50L;
    }
}
