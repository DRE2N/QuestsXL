package de.erethon.questsxl.livingworld.incident;

import de.erethon.questsxl.location.NamedLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;

/** Pure placement selection shared by live starts and the authoring preview. */
final class IncidentSelector {

    private static final int MAX_CENTERS = 128;

    private IncidentSelector() {
    }

    static Selection select(IncidentRecipe recipe, List<Site> sites, long seed, String centerId,
                            Predicate<NamedLocation> centerAvailable, Predicate<NamedLocation> siteAvailable,
                            boolean explain) {
        NamedLocation fixed = recipe.slots().get(IncidentRecipe.CENTER).at();
        List<Site> ordered = new ArrayList<>(sites);
        if (fixed != null) ordered.add(new Site(fixed, recipe.slots().get(IncidentRecipe.CENTER).tags()));
        ordered.sort(Comparator.comparing(site -> site.location().lookupKey()));
        Collections.shuffle(ordered, new Random(seed));
        List<Rejection> rejected = new ArrayList<>();
        Map<String, NamedLocation> selected = Map.of();
        int checked = 0;
        boolean limited = false;

        for (Site site : ordered) {
            NamedLocation center = site.location();
            if (centerId != null && !center.id().equalsIgnoreCase(centerId)) {
                continue;
            }
            if (fixed != null && !center.equals(fixed)) continue;
            String reason;
            if (!site.tags().containsAll(recipe.slots().get(IncidentRecipe.CENTER).tags())) {
                reason = "Missing required center tags";
            } else if (!siteAvailable.test(center) || !centerAvailable.test(center)) {
                reason = "Center is currently unavailable";
            } else if (checked++ >= MAX_CENTERS) {
                limited = true;
                break;
            } else {
                Binding binding = bind(recipe, ordered, siteAvailable, center);
                reason = binding.reason();
                if (reason == null) {
                    selected = binding.sites();
                    break;
                }
            }
            if (explain && rejected.size() < 100) {
                rejected.add(new Rejection(center, reason));
            }
        }
        return new Selection(selected, List.copyOf(rejected), limited);
    }

    private static Binding bind(IncidentRecipe recipe, List<Site> sites, Predicate<NamedLocation> available,
                                NamedLocation center) {
        Map<String, List<NamedLocation>> candidates = new LinkedHashMap<>();
        for (String role : recipe.slots().keySet().stream().sorted().toList()) {
            if (role.equals(IncidentRecipe.CENTER)) {
                continue;
            }
            IncidentRecipe.Slot slot = recipe.slots().get(role);
            List<NamedLocation> matches = slot.at() != null ? java.util.stream.Stream.of(slot.at()).filter(available).toList() : sites.stream()
                    .filter(site -> site.tags().containsAll(slot.tags()))
                    .map(Site::location)
                    .filter(site -> !site.lookupKey().equals(center.lookupKey()))
                    .filter(site -> fits(center, site, slot))
                    .filter(available)
                    .toList();
            if (matches.isEmpty()) {
                return new Binding(Map.of(), slot.at() != null ? "The fixed place for '" + role + "' is not free" : "No nearby site fits slot '" + role + "'");
            }
            candidates.put(role, matches);
        }

        // Augmenting paths give every slot a distinct site, even when roles share eligible sites.
        Map<NamedLocation, String> rolesBySite = new LinkedHashMap<>();
        List<String> roles = candidates.keySet().stream()
                .sorted(Comparator.comparingInt(role -> candidates.get(role).size()))
                .toList();
        for (String role : roles) {
            if (!assign(role, candidates, rolesBySite, new java.util.HashSet<>())) {
                return new Binding(Map.of(), "Matching slots need more distinct sites");
            }
        }
        Map<String, NamedLocation> binding = new LinkedHashMap<>();
        binding.put(IncidentRecipe.CENTER, center);
        rolesBySite.forEach((site, role) -> binding.put(role, site));
        return new Binding(Collections.unmodifiableMap(binding), null);
    }

    private static boolean assign(String role, Map<String, List<NamedLocation>> candidates,
                                  Map<NamedLocation, String> rolesBySite, Set<NamedLocation> visited) {
        for (NamedLocation site : candidates.get(role)) {
            if (!visited.add(site)) {
                continue;
            }
            String current = rolesBySite.get(site);
            if (current == null || assign(current, candidates, rolesBySite, visited)) {
                rolesBySite.put(site, role);
                return true;
            }
        }
        return false;
    }

    private static boolean fits(NamedLocation center, NamedLocation site, IncidentRecipe.Slot slot) {
        double distance = distanceSquared(center, site);
        return distance >= (double) slot.minimumDistance() * slot.minimumDistance()
                && distance <= (double) slot.maximumDistance() * slot.maximumDistance();
    }

    static double distanceSquared(NamedLocation a, NamedLocation b) {
        if (!a.world().equals(b.world())) {
            return Double.POSITIVE_INFINITY;
        }
        double dx = a.x() - b.x();
        double dy = a.y() - b.y();
        double dz = a.z() - b.z();
        return dx * dx + dy * dy + dz * dz;
    }

    record Site(NamedLocation location, Set<String> tags) {
    }

    record Selection(Map<String, NamedLocation> sites, List<Rejection> rejected, boolean searchLimited) {
    }

    record Rejection(NamedLocation site, String reason) {
    }

    private record Binding(Map<String, NamedLocation> sites, String reason) {
    }
}
