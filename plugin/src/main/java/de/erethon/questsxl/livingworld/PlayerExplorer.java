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
    /** How close players have to get to a respawn point to unlock it, in blocks. */
    private static final double DISCOVERY_RANGE = 3;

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

    /** Ids of everything in the two collections above, asked for on every step and in every guide update. */
    private final Set<String> completedIds = new HashSet<>();

    private final Set<String> climbedWatchtowers = new HashSet<>();
    /** Places seen from a watchtower but not visited yet. */
    private final Set<String> revealedPlaces = new HashSet<>();
    /** Best time per finished course in milliseconds. */
    private final Map<String, Long> courseTimes = new HashMap<>();

    public PlayerExplorer(QPlayer qPlayer) {
        this.qPlayer = qPlayer;
        contentGuide = new ContentGuide(qPlayer, this);
    }

    public void start() {
        contentGuide.start();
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
        if (explorableSet.stream().anyMatch(e -> e.explorable().id().equals(explorable.id()))) {
            return false;
        }
        CompletedExplorable completed = new CompletedExplorable(set, explorable, timestamp);
        explorableSet.add(completed);
        completedIds.add(explorable.id());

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
            // Use ID-based comparison for consistency
            boolean done = list.stream().anyMatch(e -> e.explorable().id().equals(explorable.id()));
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
        if (removed) refreshCompletedIds();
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
        refreshCompletedIds();
        return removed;
    }

    /** @return whether the player had discovered it outside of any set */
    public boolean forgetStandalone(String explorableId) {
        boolean removed = completedStandaloneExplorables.removeIf(e -> e.explorable().id().equals(explorableId));
        if (removed) refreshCompletedIds();
        return removed;
    }

    private void refreshCompletedIds() {
        completedIds.clear();
        completedExplorables.values().forEach(set -> set.forEach(e -> completedIds.add(e.explorable().id())));
        completedStandaloneExplorables.forEach(e -> completedIds.add(e.explorable().id()));
    }

    public boolean hasCompletedSet(ExplorationSet set) {
        return set != null && set.isCompleted(completedExplorables.get(set));
    }

    public boolean hasExplored(Explorable explorable) {
        return completedIds.contains(explorable.id());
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
            ExplorationSet set = exploration.getSetContaining(respawnPoint);
            // Respawn points outside of any set are explored directly
            boolean discovered = set != null
                    ? completeExplorable(set, respawnPoint, System.currentTimeMillis())
                    : completeStandaloneExplorable(respawnPoint, System.currentTimeMillis());
            if (discovered) {
                qPlayer.getPlayer().playSound(respawnPoint.location(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 0.66f, 1.5f);
            }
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
     * Finds the exploration set that contains the given explorable.
     */
    private ExplorationSet findSetForExplorable(Explorable explorable) {
        for (ExplorationSet set : plugin.getExploration().getSets()) {
            if (set.entries().contains(explorable)) {
                return set;
            }
        }
        return null;
    }

    /**
     * Unlocks a standalone respawn point (not part of any exploration set).
     * @param respawnPointId The ID of the respawn point to unlock
     * @return true if the respawn point was unlocked, false if it was already unlocked
     */
    public boolean unlockStandaloneRespawnPoint(String respawnPointId) {
        RespawnPoint respawnPoint = plugin.getRespawnPointManager().getRespawnPoint(respawnPointId);
        if (respawnPoint == null) {
            return false;
        }

        // Check if it's already unlocked
        if (hasStandaloneExplorable(respawnPoint)) {
            return false;
        }

        // Add to the completedStandaloneExplorables collection
        addStandalone(respawnPoint, System.currentTimeMillis());

        qPlayer.sendMessage(Component.translatable("qxl.explorable.respawn.unlocked",
            respawnPoint.getDisplayName().get()));

        // Save to database to ensure persistence across server restarts
        qPlayer.saveToDatabase();

        return true;
    }

    /**
     * Locks a standalone respawn point (removes it from unlocked list).
     * @param respawnPointId The ID of the respawn point to lock
     * @return true if the respawn point was locked, false if it wasn't unlocked
     */
    public boolean lockStandaloneRespawnPoint(String respawnPointId) {
        boolean wasUnlocked = forgetStandalone(respawnPointId);

        // Save to database if something was actually removed
        if (wasUnlocked) {
            qPlayer.saveToDatabase();
        }

        return wasUnlocked;
    }

    /**
     * Checks if a standalone respawn point is unlocked.
     * @param respawnPointId The ID of the respawn point to check
     * @return true if the respawn point is unlocked, false otherwise
     */
    public boolean isStandaloneRespawnPointUnlocked(String respawnPointId) {
        return completedStandaloneExplorables.stream()
            .anyMatch(completed -> completed.explorable().id().equals(respawnPointId));
    }

    /**
     * Checks if a respawn point is unlocked (works for both exploration-based and standalone).
     * @param respawnPoint The respawn point to check
     * @return true if the respawn point is unlocked, false otherwise
     */
    public boolean isRespawnPointUnlocked(RespawnPoint respawnPoint) {
        return hasExplored(respawnPoint);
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

        // Save completed explorables
        completedExplorables.forEach((set, list) -> {
            JsonObject setJson = new JsonObject();
            list.forEach(e -> {
                setJson.add(e.explorable().id(), e.toJson());
            });
            json.add(set.id(), setJson);
        });

        // Save standalone explorables
        if (!completedStandaloneExplorables.isEmpty()) {
            JsonObject standaloneExplorableJson = new JsonObject();
            for (CompletedExplorable completed : completedStandaloneExplorables) {
                standaloneExplorableJson.add(completed.explorable().id(), completed.toJson());
            }
            json.add("standaloneExplorables", standaloneExplorableJson);
        }

        // Save last and nearest respawn point IDs
        if (lastRespawnPointId != null) {
            json.addProperty("lastRespawnPoint", lastRespawnPointId);
        }
        if (nearestRespawnPointId != null) {
            json.addProperty("nearestRespawnPoint", nearestRespawnPointId);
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

        // Load completed explorables
        json.entrySet().forEach(e -> {
            String key = e.getKey();

            // Skip special keys
            if (key.equals("standaloneExplorables") || key.equals("standaloneRespawnPoints") ||
                key.equals("lastRespawnPoint") || key.equals("nearestRespawnPoint") || key.equals(WORLD_POINTS_KEY)) {
                return;
            }

            ExplorationSet set = explorer.exploration.getSet(key);
            if (set == null) {
                return;
            }
            JsonObject setJson = e.getValue().getAsJsonObject();
            setJson.entrySet().forEach(entry -> {
                Explorable explorable = set.getExplorable(entry.getKey());
                if (explorable == null) {
                    return;
                }

                JsonObject completedJson = entry.getValue().getAsJsonObject();
                long timestamp = completedJson.get("timestamp").getAsLong();

                explorer.loadExplorable(set, explorable, timestamp);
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
                JsonObject completedJson = entry.getValue().getAsJsonObject();
                long timestamp = completedJson.get("timestamp").getAsLong();

                // First try to find it as a standalone explorable
                Explorable explorable = explorer.plugin.getExploration().getStandaloneExplorable(explorableId);

                // If not found as standalone explorable, try to find it as a respawn point
                if (explorable == null) {
                    RespawnPoint respawnPoint = explorer.plugin.getRespawnPointManager().getRespawnPoint(explorableId);
                    if (respawnPoint != null) {
                        explorable = respawnPoint;
                    }
                }

                if (explorable != null) {
                    explorer.addStandalone(explorable, timestamp);
                }
            });
        }

        // Load last and nearest respawn point IDs
        if (json.has("lastRespawnPoint")) {
            explorer.lastRespawnPointId = json.get("lastRespawnPoint").getAsString();
        }
        if (json.has("nearestRespawnPoint")) {
            explorer.nearestRespawnPointId = json.get("nearestRespawnPoint").getAsString();
        }
        explorer.loadWorldPoints(json);

        return explorer;
    }

    private void loadExplorable(ExplorationSet set, Explorable explorable, long timestamp) {
        Set<CompletedExplorable> explorableSet = completedExplorables.computeIfAbsent(set, k -> new HashSet<>());
        CompletedExplorable completed = new CompletedExplorable(set, explorable, timestamp);
        explorableSet.add(completed);
        completedIds.add(explorable.id());
    }

    private void addStandalone(Explorable explorable, long timestamp) {
        completedStandaloneExplorables.add(new CompletedExplorable(null, explorable, timestamp));
        completedIds.add(explorable.id());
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
            .anyMatch(e -> e.explorable().id().equals(explorable.id()));
    }

    /** Only for reading, see {@link #forgetStandalone(String)}. */
    public Set<CompletedExplorable> getCompletedStandaloneExplorables() {
        return Collections.unmodifiableSet(completedStandaloneExplorables);
    }
}
