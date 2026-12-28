package de.erethon.hermes;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.common.script.QLocation;
import de.erethon.questsxl.content.QxlDocuments;
import de.erethon.questsxl.livingworld.incident.IncidentDrafts;
import de.erethon.questsxl.livingworld.incident.IncidentManager;
import de.erethon.questsxl.location.NamedLocation;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Lets authors play what is in the editor, without publishing it and without anything that stays. */
final class Rehearsals {
    private static final int MOST_PLAYERS = 40;

    /**
     * @param players how many players it should be as hard as
     * @param stage   null for the beginning
     * @param center  a place from the preview, or empty
     */
    record Request(HermesContentType type, String path, String yaml, String recipe, int players, int level, Integer stage, long seed, String center) {}

    record Started(String id, String seed, String note) {}

    private final InGameLink link;
    private final IncidentPlaces places;
    private final Map<UUID, String> running = new LinkedHashMap<>();

    Rehearsals(InGameLink link, IncidentPlaces places) {
        this.link = link;
        this.places = places;
    }

    Started start(HermesWebUser user, Request request, EventDraft.Context context) {
        stop(user);
        int party = Math.clamp(request.players(), 1, MOST_PLAYERS);
        IncidentManager.Rehearsal rehearsal = new IncidentManager.Rehearsal(party, request.stage());
        String id;
        if (request.type() == HermesContentType.INCIDENTS) {
            IncidentDrafts drafts = IncidentDrafts.read(request.yaml(), context.patterns());
            IncidentDrafts.Recipe recipe = drafts.recipe(request.recipe());
            var region = recipe.regional() == null ? null : places.region(recipe, request.center(), request.seed());
            List<IncidentManager.OfferedSite> offered = region == null ? List.of() : region.places();
            String wanted = region != null ? IncidentPlaces.center(region.site()) : request.center().isBlank() ? null : request.center();
            var placement = drafts.place(request.recipe(), offered, QuestsXL.get().getNamedLocationRegistry().getLocations(), request.seed(), wanted);
            var center = placement.bindings().get("center");
            if (center == null) throw new IllegalArgumentException(placement.outcome() == IncidentDrafts.Outcome.LIMITED ? "The search stopped before it found a place. Choose one on the map." : "No place fits. Look at the preview of the places.");
            Map<String, String> variables = new LinkedHashMap<>();
            if (region != null) {
                variables.putAll(context.variables(request.level(), Math.max(party, recipe.regional().group().players())));
                variables.put("region", region.name().replaceAll("[;=]", " "));
            }
            id = there(user, () -> new Location(WorldMap.world(center.world()), center.x(), center.y(), center.z()),
                    ignored -> incidents().rehearse(drafts, request.recipe(), offered, center.id(), variables, request.seed(), rehearsal));
        } else if (request.type() == HermesContentType.EVENTS) {
            YamlConfiguration document = new YamlConfiguration();
            try {
                document.loadFromString(request.yaml());
            } catch (InvalidConfigurationException exception) {
                throw new IllegalArgumentException("The YAML has an error. Fix it first.", exception);
            }
            QxlDocuments.prepare(document, context.templates());
            seed(document, (int) request.seed());
            ConfigurationSection start = document.getConfigurationSection("startLocation");
            if (start == null) throw new IllegalArgumentException("The event needs a place first.");
            String name = request.path().substring(request.path().lastIndexOf('/') + 1).replaceFirst("\\.ya?ml$", "");
            id = there(user, () -> new QLocation(start).get(new Location(WorldMap.world("Erethon"), 0, 0, 0)),
                    center -> incidents().rehearse(name, document, NamedLocation.fromBukkit("rehearsal." + name.replaceAll("[^A-Za-z0-9_.-]", "_"), center, "", ""), rehearsal));
        } else throw new IllegalArgumentException("Only events and incidents can be played.");
        synchronized (this) {
            running.put(user.playerId(), id);
        }
        GameMode mode = link.onServer(() -> InGameLink.player(user).getGameMode());
        return new Started(id, Long.toString(request.seed()), mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE ? ""
                : "You are in " + mode.name().toLowerCase(java.util.Locale.ROOT) + " mode, so the event does not count you as a player.");
    }

    void stop(HermesWebUser user) {
        String id;
        synchronized (this) {
            id = running.remove(user.playerId());
        }
        if (id != null) link.onServer(() -> {
            incidents().stopRehearsal(id);
            return null;
        });
    }

    /** Brings the player to a place whose chunks are loaded by then, and does something there. */
    private String there(HermesWebUser user, java.util.function.Supplier<Location> place, java.util.function.Function<Location, String> action) {
        CompletableFuture<String> result = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(link.plugin(), () -> {
            try {
                Player player = InGameLink.player(user);
                Location center = place.get();
                boolean near = player.getWorld().equals(center.getWorld()) && player.getLocation().distanceSquared(center) < 48 * 48;
                (near ? CompletableFuture.completedFuture(true) : player.teleportAsync(center.clone())).whenComplete((moved, failure) -> Bukkit.getScheduler().runTask(link.plugin(), () -> {
                    try {
                        if (failure != null || !moved) throw new IllegalArgumentException("You could not be brought to the event.");
                        result.complete(action.apply(center));
                    } catch (RuntimeException exception) {
                        result.completeExceptionally(exception);
                    }
                }));
            } catch (RuntimeException exception) {
                result.completeExceptionally(exception);
            }
        });
        try {
            return result.orTimeout(20, TimeUnit.SECONDS).join();
        } catch (java.util.concurrent.CompletionException exception) {
            if (exception.getCause() instanceof IllegalArgumentException refused) throw refused;
            throw exception;
        }
    }

    /** The same seed brings the same waves. */
    private static void seed(ConfigurationSection section, int seed) {
        if ("timed_defense".equals(section.getString("type")) && !section.contains("seed")) section.set("seed", seed);
        for (String key : section.getKeys(false)) {
            ConfigurationSection child = section.getConfigurationSection(key);
            if (child != null) seed(child, seed);
        }
    }

    private static IncidentManager incidents() {
        return QuestsXL.get().getEventManager().getIncidentManager();
    }
}
