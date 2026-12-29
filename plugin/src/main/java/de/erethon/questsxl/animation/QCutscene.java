package de.erethon.questsxl.animation;

import de.erethon.questsxl.QuestsXL;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** A camera path whose keyframe times are measured in server ticks. */
public final class QCutscene {

    public record Keyframe(int tick, Location location) {
        public Keyframe {
            if (tick < 0 || location == null || location.getWorld() == null) {
                throw new IllegalArgumentException("A keyframe needs a non-negative tick and a world location");
            }
            location = location.clone();
        }
    }

    public record Subtitle(int tick, int duration, String text) {
        public Subtitle {
            if (tick < 0 || duration < 1 || text == null || text.isBlank()) {
                throw new IllegalArgumentException("A subtitle needs a non-negative start tick, positive duration and text");
            }
        }
    }

    private final String id;
    private final List<Keyframe> keyframes = new ArrayList<>();
    private final List<Subtitle> subtitles = new ArrayList<>();
    private boolean cameraOverlay;
    /** Named location the keyframes are stored relative to, so the scene moves with that location. */
    private String anchor;
    private Location anchorOrigin;

    public QCutscene(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public List<Keyframe> getKeyframes() {
        return List.copyOf(keyframes);
    }

    public boolean hasCameraOverlay() {
        return cameraOverlay;
    }

    public void setCameraOverlay(boolean cameraOverlay) {
        this.cameraOverlay = cameraOverlay;
    }

    public List<Subtitle> getSubtitles() {
        return List.copyOf(subtitles);
    }

    public void addSubtitle(int tick, int duration, String text) {
        Subtitle subtitle = new Subtitle(tick, duration, text);
        if (tick + (long) duration > duration()) {
            throw new IllegalArgumentException("Subtitle must end by the last keyframe");
        }
        for (Subtitle existing : subtitles) {
            if (tick < existing.tick() + (long) existing.duration()
                    && existing.tick() < tick + (long) duration) {
                throw new IllegalArgumentException("Subtitle times cannot overlap");
            }
        }
        subtitles.add(subtitle);
        subtitles.sort(java.util.Comparator.comparingInt(Subtitle::tick));
    }

    public void removeSubtitle(int index) {
        subtitles.remove(index);
    }

    public Subtitle subtitleAt(int tick) {
        for (Subtitle subtitle : subtitles) {
            if (tick >= subtitle.tick() && tick < subtitle.tick() + (long) subtitle.duration()) return subtitle;
        }
        return null;
    }

    public void addKeyframe(int tick, Location location) {
        if (!keyframes.isEmpty()) {
            Keyframe previous = keyframes.getLast();
            if (tick <= previous.tick() || previous.location().getWorld() != location.getWorld()) {
                throw new IllegalArgumentException("Keyframes must have increasing ticks and stay in one world");
            }
        } else if (tick != 0) {
            throw new IllegalArgumentException("The first keyframe must be at tick 0");
        }
        keyframes.add(new Keyframe(tick, location));
    }

    public void removeKeyframe(int index) {
        if (!subtitles.isEmpty() && (index == 0 || index == keyframes.size() - 1)) {
            throw new IllegalStateException("Remove subtitles before changing the first or last keyframe");
        }
        keyframes.remove(index);
        if (!keyframes.isEmpty() && keyframes.getFirst().tick() != 0) {
            int offset = keyframes.getFirst().tick();
            List<Keyframe> shifted = keyframes.stream()
                    .map(frame -> new Keyframe(frame.tick() - offset, frame.location())).toList();
            keyframes.clear();
            keyframes.addAll(shifted);
        }
    }

    public int duration() {
        return keyframes.isEmpty() ? 0 : keyframes.getLast().tick();
    }

    public Location sample(double tick) {
        if (keyframes.isEmpty()) throw new IllegalStateException("Cutscene has no keyframes");
        if (tick <= 0 || keyframes.size() == 1) return keyframes.getFirst().location().clone();
        if (tick >= duration()) return keyframes.getLast().location().clone();

        int segment = 0;
        while (keyframes.get(segment + 1).tick() < tick) segment++;
        Keyframe from = keyframes.get(segment);
        Keyframe to = keyframes.get(segment + 1);
        double span = to.tick() - from.tick();
        double t = (tick - from.tick()) / span;
        Location a = from.location();
        Location b = to.location();
        // Keep the camera on the authored segment and smooth only its rotation.
        double x = a.getX() + (b.getX() - a.getX()) * t;
        double y = a.getY() + (b.getY() - a.getY()) * t;
        double z = a.getZ() + (b.getZ() - a.getZ()) * t;
        Location before = keyframes.get(Math.max(0, segment - 1)).location();
        Location after = keyframes.get(Math.min(keyframes.size() - 1, segment + 2)).location();
        double beforeTime = keyframes.get(Math.max(0, segment - 1)).tick();
        double afterTime = keyframes.get(Math.min(keyframes.size() - 1, segment + 2)).tick();

        double yawA = a.getYaw();
        double yawB = yawA + angleDelta(yawA, b.getYaw());
        double yawBefore = yawA - angleDelta(before.getYaw(), yawA);
        double yawAfter = yawB + angleDelta(b.getYaw(), after.getYaw());
        float yaw = (float) coordinate(yawBefore, yawA, yawB, yawAfter, beforeTime, from.tick(), to.tick(), afterTime, span, t);
        float pitch = (float) coordinate(before.getPitch(), a.getPitch(), b.getPitch(), after.getPitch(),
                beforeTime, from.tick(), to.tick(), afterTime, span, t);
        return new Location(a.getWorld(), x, y, z, yaw, Math.max(-90, Math.min(90, pitch)));
    }

    private static double coordinate(double before, double a, double b, double after,
                                     double beforeTick, double aTick, double bTick, double afterTick,
                                     double span, double t) {
        double m0 = (b - before) * span / (bTick - beforeTick);
        double m1 = (after - a) * span / (afterTick - aTick);
        double t2 = t * t;
        double t3 = t2 * t;
        return (2 * t3 - 3 * t2 + 1) * a + (t3 - 2 * t2 + t) * m0
                + (-2 * t3 + 3 * t2) * b + (t3 - t2) * m1;
    }

    private static double angleDelta(double from, double to) {
        return (to - from + 540) % 360 - 180;
    }

    public boolean play(Player player, Runnable onFinish) {
        return QuestsXL.get().getAnimationManager().play(this, player, onFinish);
    }

    /** Saves this scene relative to the same named location as the other one. The keyframes stay where they are. */
    public void anchorLike(QCutscene other) {
        anchor = other.anchor;
        anchorOrigin = other.anchorOrigin;
    }

    public String getAnchor() {
        return anchor;
    }

    public void load(YamlConfiguration config) {
        load(config, ref -> QuestsXL.get().getNamedLocationRegistry().resolve(ref).toBukkitLocation());
    }

    /**
     * Loads the scene. With an {@code anchor} set, keyframe x/y/z are offsets from that named location and the
     * keyframes use its world.
     */
    public void load(YamlConfiguration config, Function<String, Location> anchors) {
        keyframes.clear();
        subtitles.clear();
        cameraOverlay = config.getBoolean("cameraOverlay", false);
        anchor = config.getString("anchor");
        if (anchor != null && anchor.isBlank()) anchor = null;
        try {
            anchorOrigin = anchor == null ? null : anchors.apply(anchor);
        } catch (RuntimeException failure) {
            throw new IllegalArgumentException("Cutscene " + id + " anchor: " + failure.getMessage(), failure);
        }
        for (Map<?, ?> frame : config.getMapList("keyframes")) {
            World world = anchorOrigin != null ? anchorOrigin.getWorld() : Bukkit.getWorld(String.valueOf(frame.get("world")));
            if (world == null) throw new IllegalArgumentException("Unknown world in cutscene " + id);
            double x = number(frame, "x").doubleValue();
            double y = number(frame, "y").doubleValue();
            double z = number(frame, "z").doubleValue();
            if (anchorOrigin != null) {
                x += anchorOrigin.getX();
                y += anchorOrigin.getY();
                z += anchorOrigin.getZ();
            }
            addKeyframe(number(frame, "tick").intValue(), new Location(world, x, y, z,
                    number(frame, "yaw").floatValue(), number(frame, "pitch").floatValue()));
        }
        if (keyframes.isEmpty()) throw new IllegalArgumentException("Cutscene " + id + " has no keyframes");
        for (Map<?, ?> cue : config.getMapList("subtitles")) {
            Object text = cue.get("text");
            if (!(text instanceof String message)) {
                throw new IllegalArgumentException("Subtitle in cutscene " + id + " needs text");
            }
            addSubtitle(number(cue, "tick").intValue(), number(cue, "duration").intValue(), message);
        }
    }

    private static Number number(Map<?, ?> frame, String key) {
        Object value = frame.get(key);
        if (!(value instanceof Number number)) throw new IllegalArgumentException("Missing keyframe field: " + key);
        return number;
    }

    public YamlConfiguration save() {
        YamlConfiguration config = new YamlConfiguration();
        List<Map<String, Object>> frames = new ArrayList<>();
        for (Keyframe frame : keyframes) {
            Location location = frame.location();
            double x = location.getX();
            double y = location.getY();
            double z = location.getZ();
            if (anchorOrigin != null) {
                x -= anchorOrigin.getX();
                y -= anchorOrigin.getY();
                z -= anchorOrigin.getZ();
            }
            frames.add(Map.of("tick", frame.tick(), "world", location.getWorld().getName(),
                    "x", x, "y", y, "z", z,
                    "yaw", location.getYaw(), "pitch", location.getPitch()));
        }
        if (anchor != null) config.set("anchor", anchor);
        config.set("keyframes", frames);
        config.set("cameraOverlay", cameraOverlay);
        List<Map<String, Object>> cues = new ArrayList<>();
        for (Subtitle subtitle : subtitles) {
            cues.add(Map.of("tick", subtitle.tick(), "duration", subtitle.duration(), "text", subtitle.text()));
        }
        config.set("subtitles", cues);
        return config;
    }
}
