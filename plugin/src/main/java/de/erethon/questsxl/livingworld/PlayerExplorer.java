package de.erethon.questsxl.livingworld;

import de.erethon.hecate.hint.Hint;
import de.erethon.hecate.hint.Hints;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.livingworld.respawn.RespawnPointUnlockMode;
import de.erethon.questsxl.player.QPlayer;
import de.erethon.questsxl.livingworld.explorables.PointOfInterest;
import de.erethon.questsxl.livingworld.respawn.RespawnPoint;
import de.erethon.questsxl.livingworld.respawn.WaypointDisplays;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Location;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Keeps track of a player's progress in the exploration of the world.
 */
public class PlayerExplorer {

    private static final String WORLD_POINTS_KEY = "worldPoints";
    private static final String RESPAWN_POINT_USES_KEY = "respawnPointUses";
    private static final String RESPAWN_POINTS_KEY = "respawnPoints";
    /** How close players have to get to a respawn point to unlock it, in blocks. It is above the ground, so that is less than 4 blocks from the stone. */
    private static final double DISCOVERY_RANGE = 4.5;

    private final QuestsXL plugin = QuestsXL.get();
    private final Exploration exploration = plugin.getExploration();

    private QPlayer qPlayer;
    private Map<ExplorationSet, Set<CompletedExplorable>> completedExplorables = new HashMap<>();
    private String lastRespawnPointId; // Store the ID of the last respawn point used
    private String nearestRespawnPointId; // Store the ID of the nearest respawn point
    private ExplorationSet currentClosestSet;
    private ContentGuide contentGuide;

    // Track standalone explorables completion
    private final Set<CompletedExplorable> completedStandaloneExplorables = new HashSet<>();

    /** {@link Explorable#key() Keys} of everything in the two collections above, asked for on every step and in every guide update. */
    private final Set<String> completedKeys = new HashSet<>();

    private final Set<String> climbedWatchtowers = new HashSet<>();
    /** Places seen from a watchtower but not visited yet. */
    private final Set<String> revealedPlaces = new HashSet<>();
    /** Best time per finished course in milliseconds. */
    private final Map<String, Long> courseTimes = new HashMap<>();
    /** When the player last used the respawn points that have a cooldown. */
    private final Map<String, Long> respawnPointUses = new HashMap<>();
    /** Sets that got a respawn point the player had found before. */
    private final Set<ExplorationSet> setsWithMoved = new HashSet<>();

    public PlayerExplorer(QPlayer qPlayer) {
        this.qPlayer = qPlayer;
        contentGuide = new ContentGuide(qPlayer, this);
    }

    public void start() {
        contentGuide.start();
        finishMoves();
        refreshWaypoints();
    }

    public void stop() {
        contentGuide.stop();
    }

    /**
    * Marks an explorable as completed by the player.
    * @param set The exploration set the explorable belongs to
    * @param explorable The explorable that was completed
    * @return true if the explorable was marked as completed, false if it was already completed
     */
    public boolean completeExplorable(ExplorationSet set, Explorable explorable, long timestamp) {
        Set<CompletedExplorable> explorableSet = completedExplorables.computeIfAbsent(set, k -> new HashSet<>());
        if (explorableSet.stream().anyMatch(e -> e.explorable().key().equals(explorable.key()))) {
            return false;
        }
        CompletedExplorable completed = new CompletedExplorable(set, explorable, timestamp);
        explorableSet.add(completed);
        completedKeys.add(explorable.key());
        if (explorable instanceof RespawnPoint respawnPoint) light(respawnPoint);

        qPlayer.sendMessage(MiniMessage.miniMessage().deserialize("<gray><strikethrough>                    </strikethrough> <dark_gray>[<#edcc4b>❄<dark_gray>]<#edcc4b> <gray><strikethrough>                    </strikethrough>"));
        qPlayer.sendMessage(Component.text(" "));
        // Send unlock message based on explorable type
        Hints.show(qPlayer.getPlayer(), explorable instanceof RespawnPoint ? Hint.RESPAWN_POINT : Hint.DISCOVERY);
        if (explorable instanceof RespawnPoint respawnPoint) {
            qPlayer.sendMessage(Component.translatable("qxl.explorable.respawn.unlocked",
                respawnPoint.displayName().get()));
        } else if (explorable instanceof PointOfInterest poi) {
            qPlayer.sendMessage(Component.translatable("qxl.explorable.poi.discovered",
                poi.displayName().get()));
        } else {
            qPlayer.sendMessage(Component.translatable("qxl.explorable.discovered",
                explorable.displayName().get()));
        }
        if (explorable.description() != null) {
            qPlayer.sendMessage(explorable.description().get());
        }

        set.checkCompletion(qPlayer);
        qPlayer.saveToDatabase(); // Always save to database to ensure persistence
        return true;
    }

    /** @return false if the player climbed it before */
    public boolean completeWatchtower(String id) {
        return climbedWatchtowers.add(id);
    }

    public boolean hasClimbed(String id) {
        return climbedWatchtowers.contains(id);
    }

    public void reveal(String explorableId) {
        revealedPlaces.add(explorableId);
    }

    public boolean isRevealed(Explorable explorable) {
        return revealedPlaces.contains(explorable.id());
    }

    /** Best time in milliseconds, null if the player never finished the course. */
    public @Nullable Long getCourseTime(String id) {
        return courseTimes.get(id);
    }

    /** @return whether this is the player's best time so far */
    public boolean finishCourse(String id, long millis) {
        Long previous = courseTimes.get(id);
        if (previous != null && previous <= millis) {
            return false;
        }
        courseTimes.put(id, millis);
        return true;
    }

    public @Nullable ExplorationSet getSet(String id) {
        for (ExplorationSet set : completedExplorables.keySet()) {
            if (set.id().equals(id)) {
                return set;
            }
        }
        return null;
    }

    /**
     * Displays the progress of the player in the exploration set in
     * a nice format in the player's chat.
     * @param set The exploration set to display progress for
     */
    public void displayProgressForSet(ExplorationSet set) {
        Set<CompletedExplorable> list = completedExplorables.get(set);
        if (list == null) {
            return;
        }
        MiniMessage mm = MiniMessage.miniMessage();
        Component title = mm.deserialize("<strikethrough>     </strikethrough> <gradient:blue:purple> " + set.displayName().get() + " </gradient> <strikethrough>     </strikethrough>");
        Component description = mm.deserialize("<gray><i> " + set.description().get() + " </gray>");
        qPlayer.sendMessage(title);
        qPlayer.sendMessage(description);
        int total = set.entries().size();
        int completed = (int) list.stream().filter(e -> set.entries().contains(e.explorable())).count();
        Component header = mm.deserialize("<gradient:blue:purple> " + completed + "/" + total + " </gradient>");
        qPlayer.sendMessage(header);
        for (Explorable explorable : set.entries()) {
            boolean done = list.stream().anyMatch(e -> e.explorable().key().equals(explorable.key()));
            if (done) {
                qPlayer.sendMessage(mm.deserialize("<dark_gray> - <explorable>", Placeholder.component("explorable", explorable.displayName().get())));
            }
        }
    }

    public void displayWorldProgress() {

    }

    /** Only for reading, see {@link #forget(ExplorationSet, Explorable)}. */
    public Map<ExplorationSet, Set<CompletedExplorable>> getCompletedExplorables() {
        return Collections.unmodifiableMap(completedExplorables);
    }

    /** @return whether the player had discovered it as part of the set */
    public boolean forget(ExplorationSet set, Explorable explorable) {
        Set<CompletedExplorable> completed = completedExplorables.get(set);
        boolean removed = completed != null && completed.removeIf(e -> e.explorable().equals(explorable));
        if (removed) refreshCompletedKeys();
        return removed;
    }

    /** @return how many places of the set the player had discovered */
    public int forgetAll(ExplorationSet set) {
        Set<CompletedExplorable> completed = completedExplorables.get(set);
        if (completed == null) {
            return 0;
        }
        int removed = completed.size();
        completed.clear();
        refreshCompletedKeys();
        return removed;
    }

    /** @return whether the player had discovered it outside of any set */
    public boolean forgetStandalone(Explorable explorable) {
        boolean removed = completedStandaloneExplorables.removeIf(e -> e.explorable().key().equals(explorable.key()));
        if (removed) refreshCompletedKeys();
        return removed;
    }

    private void refreshCompletedKeys() {
        completedKeys.clear();
        completedExplorables.values().forEach(set -> set.forEach(e -> completedKeys.add(e.explorable().key())));
        completedStandaloneExplorables.forEach(e -> completedKeys.add(e.explorable().key()));
        refreshWaypoints();
    }

    private void refreshWaypoints() {
        WaypointDisplays displays = plugin.getWaypointDisplays();
        if (displays != null) displays.refresh(qPlayer.getPlayer());
    }

    private void light(RespawnPoint point) {
        WaypointDisplays displays = plugin.getWaypointDisplays();
        if (displays != null) displays.light(qPlayer.getPlayer(), point);
    }

    public boolean hasCompletedSet(ExplorationSet set) {
        return set != null && set.isCompleted(completedExplorables.get(set));
    }

    public boolean hasExplored(Explorable explorable) {
        return completedKeys.contains(explorable.key());
    }

    public Set<Explorable> getExploredInSet(ExplorationSet set) {
        Set<CompletedExplorable> explorableSet = completedExplorables.get(set);
        if (explorableSet == null) {
            return new HashSet<>();
        }
        Set<Explorable> explored = new HashSet<>();
        for (CompletedExplorable completed : explorableSet) {
            explored.add(completed.explorable());
        }
        return explored;
    }

    /**
     * Updates the closest set to the player's location.
     * Caution: This method is expensive and should not be called too often.
     */
    public void updateClosestSet() {
        currentClosestSet = exploration.getClosestSet(qPlayer.getPlayer().getLocation());
    }

    public ExplorationSet getCurrentClosestSet() {
        return currentClosestSet;
    }

    public ContentGuide getContentGuide() {
        return contentGuide;
    }

    /**
     * Checks if the player is near any unexplored explorables and automatically discovers them.
     * This method should be called when the player moves to check for proximity-based discoveries.
     * It runs on every block a player walks, so the distance comes before anything else. Main thread only.
     */
    public void checkProximityDiscoveries() {
        if (!qPlayer.isDataLoaded()) return;
        Location playerLocation = qPlayer.getPlayer().getLocation();
        // Discovering something can run actions, so collect first
        List<RespawnPoint> respawnPoints = new ArrayList<>();
        List<PointOfInterest> pointsOfInterest = new ArrayList<>();
        Exploration exploration = plugin.getExploration();
        exploration.forEachInSets(explorable -> {
            if (explorable instanceof PointOfInterest poi) {
                if (poi.isInRange(playerLocation) && !hasExplored(poi)) pointsOfInterest.add(poi);
            } else if (explorable instanceof RespawnPoint respawnPoint && isDiscoverable(respawnPoint, playerLocation)) {
                respawnPoints.add(respawnPoint);
            }
        });
        exploration.forEachStandalone(explorable -> {
            if (explorable instanceof RespawnPoint respawnPoint && isDiscoverable(respawnPoint, playerLocation)) {
                respawnPoints.add(respawnPoint);
            }
        });

        for (RespawnPoint respawnPoint : respawnPoints) {
            if (hasExplored(respawnPoint)) {
                continue; // Listed twice
            }
            unlock(respawnPoint);
        }
        for (PointOfInterest poi : pointsOfInterest) {
            if (!hasExplored(poi)) {
                poi.attemptDiscovery(qPlayer);
            }
        }
    }

    private boolean isDiscoverable(RespawnPoint respawnPoint, Location playerLocation) {
        return respawnPoint.getUnlockMode() == RespawnPointUnlockMode.NEAR
                && respawnPoint.isInRange(playerLocation, DISCOVERY_RANGE)
                && respawnPoint.isVisibleTo(qPlayer)
                && !respawnPoint.isUnlockedFor(qPlayer);
    }

    /**
     * Unlocks a respawn point, as part of its exploration set if it has one.
     * @return false if the player had it before
     */
    public boolean unlock(RespawnPoint respawnPoint) {
        ExplorationSet set = exploration.getSetContaining(respawnPoint);
        long now = System.currentTimeMillis();
        return set != null ? completeExplorable(set, respawnPoint, now) : completeStandaloneExplorable(respawnPoint, now);
    }

    /** Call it when a respawn point has got another set. */
    public void moveToItsSet(RespawnPoint point) {
        Long found = null;
        for (Set<CompletedExplorable> completed : completedExplorables.values()) {
            for (CompletedExplorable entry : completed) {
                if (entry.explorable() == point) found = entry.timestamp();
            }
            completed.removeIf(entry -> entry.explorable() == point);
        }
        for (CompletedExplorable entry : completedStandaloneExplorables) {
            if (entry.explorable() == point) found = entry.timestamp();
        }
        completedStandaloneExplorables.removeIf(entry -> entry.explorable() == point);
        if (found == null) return;
        refreshCompletedKeys();
        loadRespawnPoint(point, null, found);
        refreshWaypoints();
        finishMoves();
    }

    /**
     * Adds a respawn point the player has found before. The set it belongs to may have changed since.
     * @param savedSet the set it was saved in, null if none
     */
    private void loadRespawnPoint(String id, @Nullable ExplorationSet savedSet, long timestamp) {
        RespawnPoint point = plugin.getRespawnPointManager().getRespawnPoint(id);
        if (point != null) loadRespawnPoint(point, savedSet, timestamp);
    }

    private void loadRespawnPoint(RespawnPoint point, @Nullable ExplorationSet savedSet, long timestamp) {
        if (hasExplored(point)) return;
        ExplorationSet set = exploration.getSetContaining(point);
        if (set == null) {
            addStandalone(point, timestamp);
            return;
        }
        loadExplorable(set, point, timestamp);
        if (set != savedSet) setsWithMoved.add(set);
    }

    /** A set can be complete now without a new discovery. */
    private void finishMoves() {
        if (setsWithMoved.isEmpty()) return;
        List<ExplorationSet> sets = List.copyOf(setsWithMoved);
        setsWithMoved.clear();
        sets.forEach(set -> set.checkCompletion(qPlayer));
        qPlayer.saveToDatabase();
    }

    /** When the player used a respawn point the last time, 0 if never. Only known for those with a cooldown. */
    public long getLastUse(RespawnPoint point) {
        return respawnPointUses.getOrDefault(point.id(), 0L);
    }

    public void rememberUse(RespawnPoint point) {
        lastRespawnPointId = point.id();
        if (point.getCooldown() > 0) respawnPointUses.put(point.id(), System.currentTimeMillis());
    }

    /**
     * Checks if a respawn point is unlocked, no matter how players unlock it.
     * @param respawnPoint The respawn point to check
     * @return true if the respawn point is unlocked, false otherwise
     */
    public boolean isRespawnPointUnlocked(RespawnPoint respawnPoint) {
        return respawnPoint.isUnlockedFor(qPlayer);
    }

    /**
     * Sets the last respawn point used by the player.
     * @param respawnPointId The ID of the respawn point
     */
    public void setLastRespawnPoint(String respawnPointId) {
        this.lastRespawnPointId = respawnPointId;
    }

    /**
     * Gets the last respawn point used by the player.
     * @return The RespawnPoint object, or null if none set or point doesn't exist
     */
    public RespawnPoint getLastRespawnPoint() {
        if (lastRespawnPointId == null) {
            return null;
        }
        return plugin.getRespawnPointManager().getRespawnPoint(lastRespawnPointId);
    }

    /**
     * Sets the nearest respawn point to the player.
     * @param respawnPointId The ID of the respawn point
     */
    public void setNearestRespawnPoint(String respawnPointId) {
        this.nearestRespawnPointId = respawnPointId;
    }

    /**
     * Gets the nearest respawn point to the player.
     * @return The RespawnPoint object, or null if none set or point doesn't exist
     */
    public RespawnPoint getNearestRespawnPoint() {
        if (nearestRespawnPointId == null) {
            return null;
        }
        return plugin.getRespawnPointManager().getRespawnPoint(nearestRespawnPointId);
    }

    /**
     * Updates the nearest respawn point based on the player's current location.
     * Should be called periodically to keep the nearest point up to date.
     */
    public void updateNearestRespawnPoint() {
        RespawnPoint nearest = null;
        double nearestDistance = Double.MAX_VALUE;

        for (RespawnPoint respawnPoint : plugin.getRespawnPointManager().getRespawnPoints()) {
            if (!isRespawnPointUnlocked(respawnPoint)) {
                continue;
            }
            Location playerLocation = qPlayer.getPlayer().getLocation();
            if (playerLocation.getWorld() == null
                    || !playerLocation.getWorld().equals(respawnPoint.getLocation().getWorld())) continue;

            double distance = playerLocation.distance(respawnPoint.getLocation());
            if (distance < nearestDistance) {
                nearest = respawnPoint;
                nearestDistance = distance;
            }
        }

        if (nearest != null) {
            setNearestRespawnPoint(nearest.getId());
        }
    }

    /*
    JSON Serialization
    */
    public JsonObject toJson() {
        JsonObject json = new JsonObject();

        // Respawn points have their own section, because their ID can be the one of another place
        JsonObject respawnPoints = new JsonObject();

        // Save completed explorables
        completedExplorables.forEach((set, list) -> {
            JsonObject setJson = new JsonObject();
            list.forEach(e -> (e.explorable() instanceof RespawnPoint ? respawnPoints : setJson).add(e.explorable().id(), e.toJson()));
            json.add(set.id(), setJson);
        });

        // Save standalone explorables
        if (!completedStandaloneExplorables.isEmpty()) {
            JsonObject standaloneExplorableJson = new JsonObject();
            for (CompletedExplorable completed : completedStandaloneExplorables) {
                (completed.explorable() instanceof RespawnPoint ? respawnPoints : standaloneExplorableJson)
                        .add(completed.explorable().id(), completed.toJson());
            }
            json.add("standaloneExplorables", standaloneExplorableJson);
        }
        json.add(RESPAWN_POINTS_KEY, respawnPoints);

        // Save last and nearest respawn point IDs
        if (lastRespawnPointId != null) {
            json.addProperty("lastRespawnPoint", lastRespawnPointId);
        }
        if (nearestRespawnPointId != null) {
            json.addProperty("nearestRespawnPoint", nearestRespawnPointId);
        }

        if (!respawnPointUses.isEmpty()) {
            JsonObject uses = new JsonObject();
            respawnPointUses.forEach(uses::addProperty);
            json.add(RESPAWN_POINT_USES_KEY, uses);
        }

        JsonObject worldPoints = new JsonObject();
        worldPoints.add("watchtowers", toArray(climbedWatchtowers));
        worldPoints.add("revealed", toArray(revealedPlaces));
        JsonObject courses = new JsonObject();
        courseTimes.forEach(courses::addProperty);
        worldPoints.add("courses", courses);
        json.add(WORLD_POINTS_KEY, worldPoints);

        return json;
    }

    private static JsonArray toArray(Set<String> values) {
        JsonArray array = new JsonArray();
        values.forEach(array::add);
        return array;
    }

    private void loadWorldPoints(JsonObject json) {
        if (!json.has(WORLD_POINTS_KEY)) {
            return;
        }
        JsonObject worldPoints = json.getAsJsonObject(WORLD_POINTS_KEY);
        worldPoints.getAsJsonArray("watchtowers").forEach(id -> climbedWatchtowers.add(id.getAsString()));
        worldPoints.getAsJsonArray("revealed").forEach(id -> revealedPlaces.add(id.getAsString()));
        worldPoints.getAsJsonObject("courses").entrySet().forEach(entry -> courseTimes.put(entry.getKey(), entry.getValue().getAsLong()));
    }

    public static PlayerExplorer fromJson(QPlayer qPlayer, JsonObject json) {
        PlayerExplorer explorer = new PlayerExplorer(qPlayer);
        // Before they had their own section, respawn points were saved like any other place
        boolean oldFormat = !json.has(RESPAWN_POINTS_KEY);

        // Load completed explorables
        json.entrySet().forEach(e -> {
            String key = e.getKey();

            // Skip special keys
            if (key.equals("standaloneExplorables") || key.equals("standaloneRespawnPoints") ||
                key.equals("lastRespawnPoint") || key.equals("nearestRespawnPoint") || key.equals(WORLD_POINTS_KEY) || key.equals(RESPAWN_POINT_USES_KEY) || key.equals(RESPAWN_POINTS_KEY)) {
                return;
            }

            ExplorationSet set = explorer.exploration.getSet(key);
            JsonObject setJson = e.getValue().getAsJsonObject();
            setJson.entrySet().forEach(entry -> {
                long timestamp = entry.getValue().getAsJsonObject().get("timestamp").getAsLong();
                Explorable explorable = set == null ? null : set.getExplorable(entry.getKey());
                if (explorable != null && !(explorable instanceof RespawnPoint)) {
                    explorer.loadExplorable(set, explorable, timestamp);
                }
                if (oldFormat) explorer.loadRespawnPoint(entry.getKey(), set, timestamp);
            });
        });

        // Load standalone explorables - handle both old and new key names
        JsonObject standaloneExplorableJson = null;
        if (json.has("standaloneExplorables")) {
            standaloneExplorableJson = json.getAsJsonObject("standaloneExplorables");
        } else if (json.has("standaloneRespawnPoints")) {
            // Handle legacy key name
            standaloneExplorableJson = json.getAsJsonObject("standaloneRespawnPoints");
        }

        if (standaloneExplorableJson != null) {
            standaloneExplorableJson.entrySet().forEach(entry -> {
                String explorableId = entry.getKey();
                long timestamp = entry.getValue().getAsJsonObject().get("timestamp").getAsLong();
                Explorable explorable = explorer.exploration.getStandaloneExplorable(explorableId);
                if (explorable != null && !(explorable instanceof RespawnPoint)) {
                    explorer.addStandalone(explorable, timestamp);
                }
                if (oldFormat) explorer.loadRespawnPoint(explorableId, null, timestamp);
            });
        }

        if (!oldFormat) {
            json.getAsJsonObject(RESPAWN_POINTS_KEY).entrySet().forEach(entry -> {
                JsonObject completedJson = entry.getValue().getAsJsonObject();
                ExplorationSet set = completedJson.has("set") ? explorer.exploration.getSet(completedJson.get("set").getAsString()) : null;
                explorer.loadRespawnPoint(entry.getKey(), set, completedJson.get("timestamp").getAsLong());
            });
        }

        // Load last and nearest respawn point IDs
        if (json.has("lastRespawnPoint")) {
            explorer.lastRespawnPointId = json.get("lastRespawnPoint").getAsString();
        }
        if (json.has("nearestRespawnPoint")) {
            explorer.nearestRespawnPointId = json.get("nearestRespawnPoint").getAsString();
        }
        if (json.has(RESPAWN_POINT_USES_KEY)) {
            json.getAsJsonObject(RESPAWN_POINT_USES_KEY).entrySet()
                    .forEach(entry -> explorer.respawnPointUses.put(entry.getKey(), entry.getValue().getAsLong()));
        }
        explorer.loadWorldPoints(json);

        return explorer;
    }

    private void loadExplorable(ExplorationSet set, Explorable explorable, long timestamp) {
        Set<CompletedExplorable> explorableSet = completedExplorables.computeIfAbsent(set, k -> new HashSet<>());
        CompletedExplorable completed = new CompletedExplorable(set, explorable, timestamp);
        explorableSet.add(completed);
        completedKeys.add(explorable.key());
    }

    private void addStandalone(Explorable explorable, long timestamp) {
        completedStandaloneExplorables.add(new CompletedExplorable(null, explorable, timestamp));
        completedKeys.add(explorable.key());
    }

    /**
     * Marks a standalone explorable as completed by the player.
     * @param explorable The explorable that was completed
     * @param timestamp The time when it was completed
     * @return true if the explorable was marked as completed, false if it was already completed
     */
    public boolean completeStandaloneExplorable(Explorable explorable, long timestamp) {
        // Check if already explored
        if (hasStandaloneExplorable(explorable)) {
            return false;
        }

        // Add to standalone collection
        addStandalone(explorable, timestamp);
        if (explorable instanceof RespawnPoint respawnPoint) light(respawnPoint);

        // Send unlock message
        qPlayer.sendMessage(MiniMessage.miniMessage().deserialize("<dark_purple><strikethrough>          </strikethrough> <dark_gray>[<#edcc4b>❄<dark_gray>]<#edcc4b> <dark_purple><strikethrough>          </strikethrough>"));
        qPlayer.sendMessage(Component.text(" "));

        Hints.show(qPlayer.getPlayer(), explorable instanceof RespawnPoint ? Hint.RESPAWN_POINT : Hint.DISCOVERY);
        if (explorable instanceof RespawnPoint) {
            qPlayer.sendMessage(Component.translatable("qxl.explorable.respawn.unlocked",
                explorable.displayName().get()));
        } else {
            qPlayer.sendMessage(Component.translatable("qxl.explorable.discovered",
                explorable.displayName().get()));
        }

        if (explorable.description() != null) {
            qPlayer.sendMessage(explorable.description().get());
        }

        // Save to database to ensure persistence
        qPlayer.saveToDatabase();

        return true;
    }

    /**
     * Checks if a standalone explorable has been completed
     */
    public boolean hasStandaloneExplorable(Explorable explorable) {
        return completedStandaloneExplorables.stream()
            .anyMatch(e -> e.explorable().key().equals(explorable.key()));
    }

    /** Only for reading, see {@link #forgetStandalone(Explorable)}. */
    public Set<CompletedExplorable> getCompletedStandaloneExplorables() {
        return Collections.unmodifiableSet(completedStandaloneExplorables);
    }
}
