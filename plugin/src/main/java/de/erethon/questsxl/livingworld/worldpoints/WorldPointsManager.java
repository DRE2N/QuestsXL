package de.erethon.questsxl.livingworld.worldpoints;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.mastery.MasteryConfig;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.error.FriendlyError;
import de.erethon.questsxl.livingworld.ContentGuide;
import de.erethon.questsxl.livingworld.Explorable;
import de.erethon.questsxl.livingworld.PlayerExplorer;
import de.erethon.questsxl.livingworld.explorables.PointOfInterest;
import de.erethon.questsxl.livingworld.respawn.RespawnPoint;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.livingworld.worldpoints.WorldPointsConfig.Course;
import de.erethon.questsxl.livingworld.worldpoints.WorldPointsConfig.CourseType;
import de.erethon.questsxl.livingworld.worldpoints.WorldPointsConfig.Watchtower;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.AbstractHorse;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import de.erethon.spellbook.spells.vfx.GuideLines;
import de.erethon.spellbook.spells.vfx.PlainParticles;

/** Runs the watchtowers and courses. Both award mastery points once per account; courses can be repeated for a better time. */
public final class WorldPointsManager {

    private static final TextColor GOLD = TextColor.color(0xF0C878);
    private static final TextColor LIGHT = TextColor.color(0xF1ECE2);
    private static final int MAX_MARKERS = 12;
    private static final int MARKER_SECONDS = 20;
    private static final double KEEN_EYE_RANGE = 96;
    private static final int KEEN_EYE_SECONDS = 6;
    private static final int KEEN_EYE_PAUSE_TICKS = 900;
    private static final double GATE_VIEW = 200;
    private static final int RING_PARTICLES = 28;
    private static final int RING_EDGES = 16;

    private final QuestsXL plugin;
    private final File file;
    private final PlaceMarkers markers;
    private final Map<UUID, CourseRun> runs = new HashMap<>();
    /** A course or tower the player has to leave before it can start again. */
    private final Map<UUID, String> blockedCourse = new HashMap<>();
    private final Map<UUID, String> currentTower = new HashMap<>();
    /** Tick at which the keen eye of a player opens again. */
    private final Map<UUID, Integer> keenEyeReady = new HashMap<>();
    private WorldPointsConfig config = WorldPointsConfig.EMPTY;
    private BukkitTask task;
    private int tick;

    public WorldPointsManager(@NotNull QuestsXL plugin, @NotNull File file) {
        this.plugin = plugin;
        this.file = file;
        this.markers = new PlaceMarkers(plugin);
        reload();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20, 1);
    }

    public void reload() {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (IOException | InvalidConfigurationException ex) {
            plugin.getErrors().add(new FriendlyError("worldPoints.yml", "Could not read watchtowers and courses", ex.getMessage(),
                    "Check the file in Hermes."));
            return;
        }
        for (String error : WorldPointsConfig.validate(yaml)) {
            plugin.getErrors().add(new FriendlyError("worldPoints.yml", "Skipped an entry with a mistake", error, "Check the file in Hermes."));
        }
        apply(WorldPointsConfig.load(yaml));
    }

    private void apply(WorldPointsConfig config) {
        for (UUID id : List.copyOf(runs.keySet())) stopRun(id);
        blockedCourse.clear();
        this.config = config;
    }

    public @NotNull WorldPointsConfig getConfig() {
        return config;
    }

    public @NotNull PlaceMarkers getMarkers() {
        return markers;
    }

    public @NotNull File getFile() {
        return file;
    }

    public void shutdown() {
        if (task != null) task.cancel();
        task = null;
        for (UUID id : List.copyOf(runs.keySet())) stopRun(id);
        markers.clearAll();
    }

    private void tick() {
        tick++;
        for (UUID id : List.copyOf(runs.keySet())) {
            Player player = Bukkit.getPlayer(id);
            if (player == null) {
                runs.remove(id);
            } else {
                tickRun(player, runs.get(id));
            }
        }
        boolean towers = tick % 10 == 0;
        boolean starts = tick % 2 == 0;
        if (!towers && !starts) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getGameMode() == GameMode.SPECTATOR || player.isDead()) continue;
            if (starts) checkCourseStart(player);
            if (towers) checkTowers(player);
            if (tick % 100 == 0) keenEye(player);
        }
        if (tick % 1200 == 0) {
            blockedCourse.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
            currentTower.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
            keenEyeReady.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
        }
    }

    /** Lets undiscovered places nearby shimmer now and then. Their names stay a surprise. */
    private void keenEye(Player player) {
        UUID id = player.getUniqueId();
        if (tick < keenEyeReady.getOrDefault(id, 0) || markers.isShowing(id) || runs.containsKey(id)
                || !Hecate.getInstance().getMasteryManager().hasEffect(player, MasteryConfig.Effect.KEEN_EYE)) return;
        HCharacter character = Hecate.getInstance().getDatabaseManager().getCurrentCharacter(player);
        QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        if (character == null || character.isInCastMode() || qPlayer == null || qPlayer.getExplorer() == null) return;
        Location eye = player.getEyeLocation();
        List<PlaceMarkers.Marker> places = new ArrayList<>();
        for (Explorable explorable : plugin.getExploration().getAllExplorables()) {
            if (explorable instanceof PointOfInterest && near(explorable.location(), eye, KEEN_EYE_RANGE)
                    && !qPlayer.getExplorer().hasExplored(explorable)) {
                places.add(new PlaceMarkers.Marker(Component.text("✦", GOLD), explorable.location()));
            }
        }
        if (places.isEmpty()) return;
        places.sort(Comparator.comparingDouble(place -> place.target().distanceSquared(eye)));
        markers.show(player, places.stream().limit(3).toList(), KEEN_EYE_SECONDS);
        player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.5f, 1.4f);
        keenEyeReady.put(id, tick + KEEN_EYE_PAUSE_TICKS);
    }

    // Watchtowers

    private void checkTowers(Player player) {
        Location location = player.getLocation();
        String inside = null;
        for (Watchtower tower : config.watchtowers().values()) {
            if (!tower.enabled() || !tower.world().equals(player.getWorld().getName())) continue;
            if (location.toVector().distanceSquared(tower.position()) <= tower.radius() * tower.radius()) {
                inside = tower.id();
                break;
            }
        }
        if (inside == null) {
            currentTower.remove(player.getUniqueId());
        } else if (!inside.equals(currentTower.put(player.getUniqueId(), inside))) {
            reachTower(player, config.watchtowers().get(inside));
        }
    }

    private void reachTower(Player player, Watchtower tower) {
        QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        if (qPlayer == null || qPlayer.getExplorer() == null) {
            currentTower.remove(player.getUniqueId());
            return;
        }
        PlayerExplorer explorer = qPlayer.getExplorer();
        boolean german = german(player);
        boolean first = explorer.completeWatchtower(tower.id());
        if (first) {
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.1f);
            player.sendMessage(Component.translatable("qxl.worldpoints.tower.climbed", Component.text(tower.name().get(german))));
            unlockRespawnPoint(explorer, tower);
        }
        Hecate.getInstance().getMasteryManager().awardPoint(player, "tower:" + tower.id());
        showPanorama(player, explorer, tower);
        qPlayer.saveToDatabase();
    }

    private void unlockRespawnPoint(PlayerExplorer explorer, Watchtower tower) {
        if (tower.respawnPoint() == null) return;
        RespawnPoint point = plugin.getRespawnPointManager().getRespawnPoint(tower.respawnPoint());
        if (point == null) return;
        explorer.unlock(point);
    }

    /** Puts everything worth a visit on the map of the player and labels it on the horizon. */
    private void showPanorama(Player player, PlayerExplorer explorer, Watchtower tower) {
        Location eye = player.getEyeLocation();
        boolean german = german(player);
        record Target(Component name, Location location) {}
        List<Target> targets = new ArrayList<>();
        for (Explorable explorable : plugin.getExploration().getAllExplorables()) {
            if (!(explorable instanceof PointOfInterest) || explorer.hasExplored(explorable)) continue;
            if (!near(explorable.location(), eye, tower.panorama())) continue;
            explorer.reveal(explorable.id());
            targets.add(new Target(explorable.displayName().get(), explorable.location()));
        }
        for (Watchtower other : config.openWatchtowers()) {
            if (other != tower && !explorer.hasClimbed(other.id()) && near(other.location(), eye, tower.panorama())) {
                targets.add(new Target(Component.text(other.name().get(german)), other.location()));
            }
        }
        for (Course course : config.openCourses()) {
            if (explorer.getCourseTime(course.id()) == null && near(course.gate(0), eye, tower.panorama())) {
                targets.add(new Target(Component.text(course.name().get(german)), course.gate(0)));
            }
        }
        targets.sort(Comparator.comparingDouble(target -> target.location().distanceSquared(eye)));
        markers.show(player, targets.stream().limit(MAX_MARKERS).map(target -> new PlaceMarkers.Marker(
                target.name().colorIfAbsent(GOLD).append(Component.newline()).append(
                        Component.text(Math.round(target.location().distance(eye)) + " m", LIGHT)), target.location())).toList(), MARKER_SECONDS);
        if (!targets.isEmpty()) {
            player.sendMessage(Component.translatable("qxl.worldpoints.tower.panorama", Component.text(targets.size())));
        }
    }

    private static boolean near(Location location, Location from, double range) {
        return location != null && location.getWorld() == from.getWorld() && location.distanceSquared(from) <= range * range;
    }

    // Courses

    private static boolean moving(Player player, CourseType type) {
        if (player.isFlying()) return false;
        return type == CourseType.FLIGHT ? player.isGliding() : player.getVehicle() instanceof AbstractHorse;
    }

    private void checkCourseStart(Player player) {
        UUID id = player.getUniqueId();
        if (runs.containsKey(id)) return;
        Vector position = player.getLocation().toVector();
        String blocked = blockedCourse.get(id);
        boolean leftBlocked = blocked != null;
        for (Course course : config.courses().values()) {
            if (!course.enabled() || !course.world().equals(player.getWorld().getName())
                    || position.distanceSquared(course.gates().getFirst()) > course.radius() * course.radius()) continue;
            if (course.id().equals(blocked)) {
                leftBlocked = false;
                continue;
            }
            if (!moving(player, course.type())) continue;
            QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
            if (qPlayer == null || qPlayer.getExplorer() == null) return;
            runs.put(id, new CourseRun(course, position));
            player.sendMessage(Component.translatable("qxl.worldpoints.course.start",
                    Component.text(course.name().get(german(player))), Component.text(time(course.goodSeconds() * 1000L))));
            return;
        }
        if (leftBlocked) blockedCourse.remove(id);
    }

    private void tickRun(Player player, CourseRun run) {
        Course course = run.course();
        QPlayer qPlayer = plugin.getDatabaseManager().getCurrentPlayer(player);
        if (qPlayer == null || qPlayer.getExplorer() == null || player.isDead()
                || !course.world().equals(player.getWorld().getName())) {
            stopRun(player.getUniqueId());
            return;
        }
        boolean hadStarted = run.started();
        CourseRun.Step step = run.tick(player.getLocation().toVector(), moving(player, course.type()));
        if (run.started() && !hadStarted) player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1, 1.4f);
        switch (step) {
            case FINISHED -> {
                stopRun(player.getUniqueId());
                blockedCourse.put(player.getUniqueId(), course.id());
                finish(player, qPlayer, course, run.millis());
                return;
            }
            case OUT_OF_TIME, LOST -> {
                stopRun(player.getUniqueId());
                blockedCourse.put(player.getUniqueId(), course.id());
                if (run.started()) {
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.7f);
                    player.sendMessage(Component.translatable(step == CourseRun.Step.LOST
                            ? "qxl.worldpoints.course.left" : "qxl.worldpoints.course.timeout"));
                }
                return;
            }
            case GATE -> player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 1,
                    0.9f + 0.7f * run.next() / course.gates().size());
            default -> { }
        }
        Location gate = course.gate(run.next());
        if (gate == null) return;
        qPlayer.getExplorer().getContentGuide().setCourse(Component.translatable("qxl.worldpoints.course.status",
                Component.text(ContentGuide.getDirectionalMarker(player, gate)), Component.text(run.next()),
                Component.text(course.gates().size() - 1), Component.text(time(run.millis()))),
                course.id(), Component.text(course.name().get(german(player))), gate);
        if (tick % 4 == 0 && near(gate, player.getLocation(), GATE_VIEW)) {
            ring(player, gate, course.gates().get(run.next() - 1), course.radius(), run.next() == course.gates().size() - 1);
        }
    }

    private void ring(Player player, Location gate, Vector from, double radius, boolean last) {
        Vector way = gate.toVector().subtract(from);
        if (way.lengthSquared() < 0.01) way = new Vector(1, 0, 0);
        way.normalize();
        Vector side = Math.abs(way.getY()) > 0.95 ? new Vector(1, 0, 0) : way.getCrossProduct(new Vector(0, 1, 0)).normalize();
        Vector up = side.getCrossProduct(way).normalize();
        // Dust shrinks with distance, so far gates get larger grains.
        float size = (float) Math.clamp(gate.distance(player.getLocation()) / 25, 1.2, 4);
        if (!PlainParticles.wantedBy(player)) {
            Material block = last ? Material.YELLOW_CONCRETE : Material.LIGHT_BLUE_CONCRETE;
            List<GuideLines.Line> lines = new ArrayList<>();
            Vector before = null;
            for (int i = 0; i <= RING_EDGES; i++) {
                double angle = 2 * Math.PI * (i % RING_EDGES) / RING_EDGES;
                Vector corner = gate.toVector().add(side.clone().multiply(Math.cos(angle) * radius)).add(up.clone().multiply(Math.sin(angle) * radius));
                if (before != null) lines.add(new GuideLines.Line(before, corner, block, size * 0.12f));
                before = corner;
            }
            GuideLines.show(player, "course", lines, 12);
            return;
        }
        Particle.DustOptions dust = new Particle.DustOptions(last ? Color.fromRGB(0xF0C878) : Color.fromRGB(0x9FD8E8), size);
        for (int i = 0; i < RING_PARTICLES; i++) {
            double angle = 2 * Math.PI * i / RING_PARTICLES;
            Vector offset = side.clone().multiply(Math.cos(angle) * radius).add(up.clone().multiply(Math.sin(angle) * radius));
            player.spawnParticle(Particle.DUST, gate.getX() + offset.getX(), gate.getY() + offset.getY(), gate.getZ() + offset.getZ(),
                    1, 0, 0, 0, 0, dust, true);
        }
    }

    private void finish(Player player, QPlayer qPlayer, Course course, long millis) {
        Long previous = qPlayer.getExplorer().getCourseTime(course.id());
        boolean best = qPlayer.getExplorer().finishCourse(course.id(), millis);
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.3f);
        Component name = Component.text(course.name().get(german(player)));
        player.sendMessage(Component.translatable("qxl.worldpoints.course.finished", name, Component.text(time(millis))));
        if (previous != null && best) {
            player.sendMessage(Component.translatable("qxl.worldpoints.course.best", Component.text(time(previous))));
        }
        var masteries = Hecate.getInstance().getMasteryManager();
        masteries.awardPoint(player, "course:" + course.id());
        if (millis <= course.goodSeconds() * 1000L) {
            masteries.awardPoint(player, "course:" + course.id() + ":time");
        } else {
            player.sendMessage(Component.translatable("qxl.worldpoints.course.goal", Component.text(time(course.goodSeconds() * 1000L))));
        }
        qPlayer.saveToDatabase();
    }

    private void stopRun(UUID id) {
        if (runs.remove(id) == null) return;
        Player player = Bukkit.getPlayer(id);
        QPlayer qPlayer = player == null ? null : plugin.getDatabaseManager().getCurrentPlayer(player);
        if (qPlayer != null && qPlayer.getExplorer() != null) qPlayer.getExplorer().getContentGuide().setStatus(null);
    }

    /** Found places, climbed watchtowers and finished courses; decides the explorer title. */
    public int countFound(@NotNull PlayerExplorer explorer) {
        int found = 0;
        for (Explorable explorable : plugin.getExploration().getAllExplorables()) {
            if (explorable.countsForProgress() && explorer.hasExplored(explorable)) found++;
        }
        for (Watchtower tower : config.openWatchtowers()) if (explorer.hasClimbed(tower.id())) found++;
        for (Course course : config.openCourses()) if (explorer.getCourseTime(course.id()) != null) found++;
        return found;
    }

    public static @NotNull String time(long millis) {
        return String.format(Locale.ROOT, "%d:%04.1f", millis / 60000, Math.floorDiv(millis % 60000, 100) / 10.0);
    }

    private static boolean german(Player player) {
        return player.locale().getLanguage().equals("de");
    }
}
