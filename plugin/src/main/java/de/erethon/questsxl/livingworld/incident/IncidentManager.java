package de.erethon.questsxl.livingworld.incident;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.livingworld.EventRunTrace;
import de.erethon.questsxl.livingworld.EventState;
import de.erethon.questsxl.livingworld.QEvent;
import de.erethon.questsxl.livingworld.QEventManager;
import de.erethon.questsxl.location.NamedLocation;
import de.erethon.questsxl.player.QPlayer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/** Starts temporary QXL events on compatible sites and owns their reservations and expiry. */
public final class IncidentManager {

    private static final int MAX_ACTIVE = 4;
    /** For those that other plugins start in the regions, which are spread over the whole map. */
    private static final int MAX_REGIONAL = 32;
    private static final long ABANDONED_MILLIS = 45_000;

    private final QuestsXL plugin;
    private final QEventManager events;
    private final Map<QEvent, Run> active = new LinkedHashMap<>();
    private final Map<String, Long> refillAt = new HashMap<>();
    private final Map<String, Long> retryRecipeAt = new HashMap<>();
    private volatile IncidentCatalog catalog = IncidentCatalog.EMPTY;
    /** The last playtests, because their events are gone when they end. */
    private final Map<String, EventRunTrace.Snapshot> finished = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, EventRunTrace.Snapshot> eldest) {
            return size() > 20;
        }
    };
    private int nextRecipe;

    public IncidentManager(QuestsXL plugin, QEventManager events) {
        this.plugin = plugin;
        this.events = events;
    }

    public void load(File file) {
        IncidentPatterns.saveDefault(new File(file.getParentFile(), IncidentPatterns.FILE), plugin);
        catalog = IncidentCatalog.load(file);
        catalog.errors().forEach(message -> plugin.getLogger().warning("Incident catalog — " + message));
    }

    public void shutdown() {
        List.copyOf(active.keySet()).forEach(events::removeIncident);
        active.clear();
        refillAt.clear();
        retryRecipeAt.clear();
        nextRecipe = 0;
    }

    /** The recipes for named locations. Those for regions are in {@link #regionalRecipes()}. */
    public List<RecipeSummary> recipes() {
        return catalog.recipes().values().stream().filter(recipe -> recipe.regional() == null)
                .sorted(Comparator.comparing(IncidentRecipe::id))
                .map(recipe -> new RecipeSummary(recipe.id(), recipe.automatic(), recipe.slots().keySet().stream().sorted().toList()))
                .toList();
    }

    public List<String> diagnostics() {
        IncidentCatalog snapshot = catalog;
        List<String> messages = new ArrayList<>(snapshot.errors());
        Set<String> known = plugin.getNamedLocationRegistry().getLocations().stream()
                .map(NamedLocation::lookupKey).collect(Collectors.toSet());
        snapshot.siteTags().keySet().stream().filter(key -> !known.contains(key)).sorted()
                .forEach(key -> messages.add("Missing named location '" + key + "'."));
        return List.copyOf(messages);
    }

    /** Uses the same resolver as runtime, with no live player, chunk or cooldown requirements. */
    public Preview preview(String recipeId, long seed, String centerId) {
        IncidentCatalog snapshot = catalog;
        IncidentRecipe recipe = requireRecipe(snapshot, recipeId);
        IncidentSelector.Selection selection = IncidentSelector.select(recipe, sites(snapshot), seed, centerId,
                ignored -> true, ignored -> true, true);
        Map<String, SiteView> bindings = new LinkedHashMap<>();
        selection.sites().forEach((slot, site) -> bindings.put(slot, SiteView.of(site)));
        List<RejectionView> rejected = selection.rejected().stream()
                .map(rejection -> RejectionView.of(rejection)).toList();
        return new Preview(recipeId, Long.toString(seed), bindings, rejected, selection.searchLimited());
    }

    /** An administrative start still checks the layout, reservations, and normal event conditions. */
    public String start(String recipeId, long seed, String centerId) {
        return start(requireRecipe(catalog, recipeId), seed, centerId, false, false, System.currentTimeMillis());
    }

    public String playtest(String recipeId, long seed, String centerId) {
        return start(requireRecipe(catalog, recipeId), seed, centerId, false, true, System.currentTimeMillis());
    }

    /**
     * @param players how many players it is played for, at least. Enemies become as many and as strong as for them
     * @param stage   where to start, null for the first
     */
    public record Rehearsal(int players, Integer stage) {}

    /** Plays a draft without rewards or lasting effects. Nothing of it is saved. */
    public String rehearse(IncidentDrafts drafts, String recipeId, List<OfferedSite> sites, String centerId, Map<String, String> variables, long seed, Rehearsal rehearsal) {
        IncidentRecipe recipe = requireRecipe(drafts.catalog(), recipeId);
        long now = System.currentTimeMillis();
        IncidentSelector.Selection selection = IncidentSelector.select(recipe, drafts.sites(sites, plugin.getNamedLocationRegistry().getLocations()), seed, centerId,
                site -> centerAvailable(site, recipe, false), site -> siteAvailable(site, now), true);
        NamedLocation center = selection.sites().get(IncidentRecipe.CENTER);
        if (center == null) {
            throw new IllegalArgumentException("It does not fit here now. " + selection.rejected().stream().map(IncidentSelector.Rejection::reason).findFirst().orElse("There is no such place") + ".");
        }
        return rehearse(recipe, recipe.bind(selection.sites(), variables), selection.sites(), rehearsal);
    }

    /** Plays the draft of an ordinary event at its own place. */
    public String rehearse(String name, YamlConfiguration document, NamedLocation center, Rehearsal rehearsal) {
        IncidentRecipe recipe = IncidentRecipe.at(name, Math.max(1, document.getInt("range", 32)));
        if (!centerAvailable(center, recipe, false)) throw new IllegalArgumentException("Another event is running here. Wait until it ends.");
        return rehearse(recipe, document, Map.of(IncidentRecipe.CENTER, center), rehearsal);
    }

    private String rehearse(IncidentRecipe recipe, YamlConfiguration document, Map<String, NamedLocation> sites, Rehearsal rehearsal) {
        String eventId = "rehearsal-" + recipe.id() + "-" + UUID.randomUUID().toString().substring(0, 8);
        ownId(document, recipe.id(), eventId);
        QEvent event = QEvent.incident(eventId, document, sites.get(IncidentRecipe.CENTER).toBukkitLocation());
        if (!event.isValid()) throw new IllegalArgumentException("The event has errors. Fix them to play it.");
        event.setPlaytest(true);
        event.setAssumedPlayers(rehearsal.players());
        event.setCreditProgress(recipe.regional() != null);
        events.addEvent(event);
        active.put(event, new Run(recipe, sites, System.currentTimeMillis()));
        boolean started = false;
        try {
            started = event.forceStart();
            if (started && rehearsal.stage() != null) event.setCurrentStage(rehearsal.stage());
        } finally {
            if (!started) {
                events.removeIncident(event);
                active.remove(event);
            }
        }
        if (!started) throw new IllegalArgumentException("The event did not start.");
        return eventId;
    }

    /** Steps that name their own event have to mean the one that is played, not the published one. */
    private static void ownId(ConfigurationSection section, String id, String played) {
        for (String key : section.getKeys(false)) {
            ConfigurationSection child = section.getConfigurationSection(key);
            if (child != null) ownId(child, id, played);
            else if (Set.of("id", "event").contains(key) && Set.of("event_participation", "stop_event").contains(section.getString("type", "")) && id.equals(section.getString(key))) section.set(key, played);
        }
    }

    public void stopRehearsal(String id) {
        QEvent event = events.getByID(id);
        if (event == null || !event.isPlaytest() || active.remove(event) == null) return;
        finished.put(id, event.inspectRun());
        events.removeIncident(event);
    }

    /** @return the end of a playtest that is over, or null */
    public EventRunTrace.Snapshot finished(String id) {
        return finished.get(id);
    }

    public NamedLocation capture(Player player, String tag, String name) {
        IncidentRecipe.tags(List.of(tag, name));
        String id = "incident." + tag.toLowerCase(java.util.Locale.ROOT) + "." + name;
        if (runUses(id)) throw new IllegalStateException("An active incident is using " + id + ".");
        return plugin.getNamedLocationRegistry().save(NamedLocation.fromBukkit(
                id, player.getLocation(), "Incident site for " + tag, player.getName()));
    }

    private boolean runUses(String id) {
        String key = NamedLocation.lookupKey(id);
        return active.values().stream().anyMatch(run -> run.siteIds.contains(key));
    }

    /** A recipe for the regions of the living world. */
    public record RegionalRecipe(String id, String name, int range, Set<String> centerTags, RegionalRules rules) {}

    /** A place another plugin offers for an incident. */
    public record OfferedSite(NamedLocation location, Set<String> tags) {}

    public List<RegionalRecipe> regionalRecipes() {
        return catalog.recipes().values().stream().filter(recipe -> recipe.regional() != null).sorted(Comparator.comparing(IncidentRecipe::id))
                .map(recipe -> new RegionalRecipe(recipe.id(), String.valueOf(recipe.event().getOrDefault("displayName", recipe.id())), recipe.eventRange(),
                        recipe.slots().get(IncidentRecipe.CENTER).tags(), recipe.regional())).toList();
    }

    /**
     * Starts a recipe at places that are not named locations.
     *
     * @param sites the center and the places around it
     * @return the id of the event, or null if it does not fit there now
     */
    public String startRegional(String recipeId, List<OfferedSite> sites, String centerId, Map<String, String> variables) {
        IncidentRecipe recipe = requireRecipe(catalog, recipeId);
        if (recipe.regional() == null) throw new IllegalArgumentException("Recipe '" + recipeId + "' has no regional section.");
        List<IncidentSelector.Site> offered = sites.stream().map(site -> new IncidentSelector.Site(site.location(), site.tags())).toList();
        return start(recipe, offered, variables, ThreadLocalRandom.current().nextLong(), centerId, false, false, System.currentTimeMillis());
    }

    /** How long an incident still runs in milliseconds, or -1 if the event is none. */
    public long timeLeft(QEvent event) {
        Run run = active.get(event);
        return run == null ? -1 : Math.max(0, run.expiresAt - System.currentTimeMillis());
    }

    public boolean isRegional(QEvent event) {
        Run run = active.get(event);
        return run != null && run.recipe.regional() != null;
    }

    private long active(boolean regional) {
        return active.values().stream().filter(run -> (run.recipe.regional() != null) == regional).count();
    }

    public record RunSite(String recipe, String center) {}

    public RunSite runSite(QEvent event) {
        Run run = active.get(event);
        if (run == null) return null;
        return new RunSite(run.recipe.id(), run.sites.get(IncidentRecipe.CENTER).id());
    }

    public void update() {
        long now = System.currentTimeMillis();
        refillAt.values().removeIf(deadline -> deadline <= now);
        retryRecipeAt.values().removeIf(deadline -> deadline <= now);
        for (var entry : List.copyOf(active.entrySet())) {
            QEvent event = entry.getKey();
            Run run = entry.getValue();
            if (event.getState() == EventState.ACTIVE && !event.getPlayersInRange().isEmpty()) {
                run.lastOccupied = now;
            }
            if (event.getState() != EventState.ACTIVE || now >= run.expiresAt
                    || now - run.lastOccupied >= run.abandonedMillis()) {
                if (event.getState() == EventState.ACTIVE) {
                    events.recordRun(event, now >= run.expiresAt ? "timed_out" : "abandoned");
                }
                if (event.isPlaytest()) finished.put(event.getId(), event.inspectRun());
                events.removeIncident(event);
                active.remove(event);
                if (!event.isPlaytest() && run.recipe.regional() == null) run.sites.values().forEach(site ->
                        refillAt.put(site.lookupKey(), now + run.recipe.cooldownSeconds() * 1000L));
            }
        }
        if (active(false) >= MAX_ACTIVE || Bukkit.getOnlinePlayers().isEmpty()) {
            return;
        }
        List<IncidentRecipe> automatic = catalog.recipes().values().stream().filter(IncidentRecipe::automatic)
                .sorted(Comparator.comparing(IncidentRecipe::id)).toList();
        if (automatic.isEmpty()) {
            return;
        }
        IncidentRecipe recipe = automatic.get(Math.floorMod(nextRecipe++, automatic.size()));
        if (!retryRecipeAt.containsKey(recipe.id())) {
            start(recipe, ThreadLocalRandom.current().nextLong(), null, true, false, now);
        }
    }

    private String start(IncidentRecipe recipe, long seed, String centerId,
                         boolean requireNearbyPlayer, boolean playtest, long now) {
        if (recipe.regional() != null) {
            throw new IllegalArgumentException("Recipe '" + recipe.id() + "' needs a region. Start it with /living start.");
        }
        return start(recipe, sites(catalog), Map.of(), seed, centerId, requireNearbyPlayer, playtest, now);
    }

    private String start(IncidentRecipe recipe, List<IncidentSelector.Site> sites, Map<String, String> variables, long seed, String centerId,
                         boolean requireNearbyPlayer, boolean playtest, long now) {
        boolean regional = recipe.regional() != null;
        if (active(regional) >= (regional ? MAX_REGIONAL : MAX_ACTIVE)) {
            return null;
        }

        IncidentSelector.Selection selection = IncidentSelector.select(recipe, sites, seed, centerId,
                site -> centerAvailable(site, recipe, requireNearbyPlayer),
                site -> siteAvailable(site, now), false);
        NamedLocation center = selection.sites().get(IncidentRecipe.CENTER);
        if (center == null) {
            return null;
        }

        String eventId = "incident-" + recipe.id() + "-" + UUID.randomUUID();
        QEvent event = null;
        boolean started = false;
        try {
            event = QEvent.incident(eventId, recipe.bind(selection.sites(), variables), center.toBukkitLocation());
            if (!event.isValid()) {
                throw new IllegalArgumentException("The bound event is invalid.");
            }
            event.setPlaytest(playtest);
            event.setCreditProgress(regional);
            events.addEvent(event);
            active.put(event, new Run(recipe, selection.sites(), now));
            started = event.startFromAction(false);
            if (!started) {
                retryRecipeAt.put(recipe.id(), now + 15_000);
                return null;
            }
            plugin.getLogger().fine("Started incident " + recipe.id() + " at " + center.id() + " with seed " + seed);
            return eventId;
        } catch (RuntimeException exception) {
            retryRecipeAt.put(recipe.id(), now + 60_000);
            plugin.getLogger().warning("Incident " + recipe.id() + " could not start at " + center.id()
                    + " with seed " + seed + " — " + exception.getMessage());
            if (!requireNearbyPlayer) {
                throw exception;
            }
            return null;
        } finally {
            if (!started && event != null) {
                events.removeIncident(event);
                active.remove(event);
            }
        }
    }

    public boolean permitsFixedStart(QEvent event) {
        if (event.isIncident()) return true;
        Location center = event.getLocation();
        for (Run run : active.values()) {
            NamedLocation site = run.sites.get(IncidentRecipe.CENTER);
            if (!center.getWorld().getName().equals(site.world())) continue;
            double gap = event.getRange() + run.recipe.eventRange();
            double dx = center.getX() - site.x();
            double dy = center.getY() - site.y();
            double dz = center.getZ() - site.z();
            if (dx * dx + dy * dy + dz * dz < gap * gap) return false;
        }
        return true;
    }

    private boolean centerAvailable(NamedLocation site, IncidentRecipe recipe, boolean requireNearbyPlayer) {
        World world = Bukkit.getWorld(site.world());
        if (world == null) {
            return false;
        }
        for (Run run : active.values()) {
            double gap = recipe.eventRange() + run.recipe.eventRange();
            if (IncidentSelector.distanceSquared(site, run.sites.get(IncidentRecipe.CENTER)) < gap * gap) {
                return false;
            }
        }
        Location center = new Location(world, site.x(), site.y(), site.z());
        for (QEvent event : events.getActiveEvents()) {
            if (event.isIncident()) continue;
            Location other = event.getLocation();
            double gap = recipe.eventRange() + event.getRange();
            if (world.equals(other.getWorld()) && center.distanceSquared(other) < gap * gap) return false;
        }
        return !requireNearbyPlayer || !center.getNearbyPlayers(recipe.activationRange(), this::eligiblePlayer).isEmpty();
    }

    private boolean siteAvailable(NamedLocation site, long now) {
        String id = site.lookupKey();
        if (refillAt.getOrDefault(id, 0L) > now
                || active.values().stream().anyMatch(run -> run.siteIds.contains(id))) {
            return false;
        }
        World world = Bukkit.getWorld(site.world());
        if (world == null) {
            return false;
        }
        Location location = new Location(world, site.x(), site.y(), site.z());
        return location.getBlockY() >= world.getMinHeight() && location.getBlockY() < world.getMaxHeight()
                && world.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)
                && world.getWorldBorder().isInside(location);
    }

    private boolean eligiblePlayer(Player player) {
        if (player.getGameMode() != GameMode.SURVIVAL && player.getGameMode() != GameMode.ADVENTURE) {
            return false;
        }
        QPlayer character = plugin.getDatabaseManager().getCurrentPlayer(player);
        return character != null && character.isDataLoaded() && !character.isClosed()
                && plugin.getInstanceManager().getOccupiedInstance(character) == null;
    }

    private List<IncidentSelector.Site> sites(IncidentCatalog snapshot) {
        return snapshot.sites(plugin.getNamedLocationRegistry().getLocations());
    }

    private static IncidentRecipe requireRecipe(IncidentCatalog snapshot, String recipeId) {
        IncidentRecipe recipe = snapshot.recipes().get(recipeId);
        if (recipe == null) {
            throw new IllegalArgumentException("Unknown incident recipe '" + recipeId + "'.");
        }
        return recipe;
    }

    public record RecipeSummary(String id, boolean automatic, List<String> slots) {
    }

    public record Preview(String recipe, String seed, Map<String, SiteView> bindings, List<RejectionView> rejected,
                          boolean searchLimited) {
    }

    public record SiteView(String id, String world, double x, double y, double z) {
        static SiteView of(NamedLocation site) {
            return new SiteView(site.id(), site.world(), site.x(), site.y(), site.z());
        }
    }

    public record RejectionView(String site, String reason, String world, double x, double y, double z) {
        static RejectionView of(IncidentSelector.Rejection rejection) {
            NamedLocation site = rejection.site();
            return new RejectionView(site.id(), rejection.reason(), site.world(), site.x(), site.y(), site.z());
        }
    }

    private static final class Run {
        private final IncidentRecipe recipe;
        private final Map<String, NamedLocation> sites;
        private final Set<String> siteIds;
        private final long expiresAt;
        private long lastOccupied;

        private Run(IncidentRecipe recipe, Map<String, NamedLocation> sites, long now) {
            this.recipe = recipe;
            this.sites = sites;
            siteIds = sites.values().stream().map(NamedLocation::lookupKey).collect(Collectors.toUnmodifiableSet());
            expiresAt = now + recipe.durationSeconds() * 1000L;
            lastOccupied = now;
        }

        private long abandonedMillis() {
            return recipe.regional() == null ? ABANDONED_MILLIS : recipe.regional().abandonSeconds() * 1000L;
        }
    }
}
