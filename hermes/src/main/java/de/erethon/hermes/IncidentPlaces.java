package de.erethon.hermes;

import de.erethon.factions.Factions;
import de.erethon.factions.region.living.SiteStore;
import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.livingworld.incident.IncidentDrafts;
import de.erethon.questsxl.livingworld.incident.IncidentManager;
import de.erethon.questsxl.location.NamedLocation;
import org.bukkit.Bukkit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** Tries an unpublished incident at the real places of the world. */
final class IncidentPlaces {
    /** The places around a site, like the regions look for them when an incident begins. */
    private static final int[] RINGS = {7, 12, 18, 26, 36, 46};
    private static final int RING_POINTS = 8;
    private static final int STEEPEST = 6;

    /** @param name the region, or empty for named locations */
    record Trial(String center, String name, IncidentDrafts.Placement placement) {}

    /** @param possible how many places have what the center needs */
    record Preview(int possible, List<Trial> trials) {}

    record Region(int site, String name, int level, List<IncidentManager.OfferedSite> places) {}

    private final InGameLink link;
    private final WorldMap map;

    IncidentPlaces(InGameLink link, WorldMap map) {
        this.link = link;
        this.map = map;
    }

    Preview preview(IncidentDrafts drafts, String id, long seed, int count) {
        IncidentDrafts.Recipe recipe = drafts.recipe(id);
        if (recipe.regional() == null) {
            List<NamedLocation> named = QuestsXL.get().getNamedLocationRegistry().getLocations();
            List<Trial> trials = new ArrayList<>();
            Set<String> centers = new java.util.HashSet<>();
            for (int trial = 0; trial < (recipe.fixed() ? 1 : count); trial++) {
                var placement = drafts.place(id, List.of(), named, seed + trial, null);
                var center = placement.bindings().get("center");
                if (center != null && !centers.add(center.id())) continue;
                trials.add(new Trial(center == null ? "" : center.id(), "", placement));
                if (center == null) break;
            }
            return new Preview(centers.size(), trials);
        }
        List<SiteStore.Site> sites = sites(recipe);
        List<Trial> trials = new ArrayList<>();
        Collections.shuffle(sites, new Random(seed));
        List<SiteStore.Site> sample = sites.subList(0, Math.min(count, sites.size()));
        List<CompletableFuture<Region>> around = sample.stream().map(site -> around(site, seed)).toList();
        for (CompletableFuture<Region> each : around) {
            Region region = each.join();
            trials.add(new Trial(center(region.site()), region.name(), drafts.place(id, region.places(), List.of(), seed, center(region.site()))));
        }
        return new Preview(sites.size(), trials);
    }

    /** @param center the center of a trial, or empty for any */
    Region region(IncidentDrafts.Recipe recipe, String center, long seed) {
        List<SiteStore.Site> sites = sites(recipe);
        if (!center.isBlank()) sites.removeIf(site -> !center(site.id()).equals(center));
        if (sites.isEmpty()) throw new IllegalArgumentException("No region has an accepted place for this incident.");
        Collections.shuffle(sites, new Random(seed));
        return around(sites.getFirst(), seed).join();
    }

    static String center(int site) {
        return "living." + site;
    }

    private List<SiteStore.Site> sites(IncidentDrafts.Recipe recipe) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Factions")) throw new IllegalArgumentException("Factions is not running, so there are no regions.");
        return link.onServer(() -> {
            var regions = Factions.get().getLivingRegions();
            if (regions == null) throw new IllegalArgumentException("The living regions are turned off.");
            return new ArrayList<>(regions.sites().all().stream().filter(site -> site.status() == SiteStore.Status.ACCEPTED && tags(site).containsAll(recipe.centerTags())).toList());
        });
    }

    private static Set<String> tags(SiteStore.Site site) {
        return Set.of("site", site.kind().name().toLowerCase(Locale.ROOT));
    }

    private CompletableFuture<Region> around(SiteStore.Site site, long seed) {
        Random random = new Random(seed ^ site.id());
        List<IncidentManager.OfferedSite> places = Collections.synchronizedList(new ArrayList<>());
        places.add(new IncidentManager.OfferedSite(place(center(site.id()), site.world(), site.x(), site.y() + 1, site.z()), tags(site)));
        List<CompletableFuture<?>> checks = new ArrayList<>();
        for (int radius : RINGS) {
            double turn = random.nextDouble() * Math.PI;
            for (int point = 0; point < RING_POINTS; point++) {
                double angle = turn + 2 * Math.PI * point / RING_POINTS;
                int x = site.x() + (int) Math.round(Math.cos(angle) * radius), z = site.z() + (int) Math.round(Math.sin(angle) * radius);
                String id = center(site.id()) + "." + radius + "." + point;
                checks.add(map.ground(site.world(), x, z, null).thenAccept(y -> {
                    if (y == null || Math.abs(y - 1 - site.y()) > STEEPEST) return;
                    places.add(new IncidentManager.OfferedSite(place(id, site.world(), x, y, z), Set.of("spot")));
                    places.add(new IncidentManager.OfferedSite(place(id + ".ground", site.world(), x, y - 1, z), Set.of("ground")));
                }));
            }
        }
        String[] name = {"Region " + site.region()};
        int[] level = {1};
        checks.add(CompletableFuture.runAsync(() -> {
            var region = Factions.get().getRegionManager().getRegionById(site.region());
            if (region == null) return;
            name[0] = region.getName();
            if (region instanceof de.erethon.factions.region.PvERegion pve) level[0] = Math.max(1, pve.getLowerLevelBound());
        }, Bukkit.getScheduler().getMainThreadExecutor(link.plugin())));
        return CompletableFuture.allOf(checks.toArray(CompletableFuture[]::new)).thenApply(ignored -> new Region(site.id(), name[0], level[0], List.copyOf(places)));
    }

    private static NamedLocation place(String id, String world, int x, int y, int z) {
        return new NamedLocation(id, world, x + .5, y, z + .5, 0, 0, "", "", 0);
    }
}
