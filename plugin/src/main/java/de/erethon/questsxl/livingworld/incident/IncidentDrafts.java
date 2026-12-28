package de.erethon.questsxl.livingworld.incident;

import de.erethon.questsxl.location.NamedLocation;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Recipes as an author has them in the editor, with the rules of the server. Nothing here changes what is running. */
public final class IncidentDrafts {

    /** @param regional null if it happens at named locations or fixed places */
    public record Recipe(String id, boolean automatic, RegionalRules regional, int eventRange, Set<String> centerTags, Set<String> slots, boolean fixed) {}

    /** NONE says that no place fits. LIMITED says that there are too many places to know. */
    public enum Outcome { FOUND, NONE, LIMITED }

    public record Placement(String seed, Outcome outcome, Map<String, IncidentManager.SiteView> bindings, List<IncidentManager.RejectionView> rejected) {}

    private final IncidentCatalog catalog;

    private IncidentDrafts(IncidentCatalog catalog) {
        this.catalog = catalog;
    }

    public static IncidentDrafts read(String incidents, String patterns) {
        return new IncidentDrafts(IncidentCatalog.read(yaml(incidents), IncidentPatterns.read(yaml(patterns))));
    }

    private static YamlConfiguration yaml(String text) {
        YamlConfiguration result = new YamlConfiguration();
        try {
            result.loadFromString(text == null ? "" : text);
        } catch (InvalidConfigurationException exception) {
            throw new IllegalArgumentException("The YAML has an error. Fix it first.", exception);
        }
        return result;
    }

    IncidentCatalog catalog() {
        return catalog;
    }

    List<IncidentSelector.Site> sites(List<IncidentManager.OfferedSite> offered, List<NamedLocation> named) {
        if (offered.isEmpty()) return catalog.sites(named);
        return offered.stream().map(site -> new IncidentSelector.Site(site.location(), site.tags())).toList();
    }

    public Recipe recipe(String id) {
        IncidentRecipe recipe = catalog.recipes().get(id);
        if (recipe == null) {
            throw new IllegalArgumentException(catalog.errors().stream().filter(error -> error.startsWith("Recipe " + id + " ")).findFirst().orElse("There is no recipe '" + id + "'."));
        }
        var center = recipe.slots().get(IncidentRecipe.CENTER);
        return new Recipe(id, recipe.automatic(), recipe.regional(), recipe.eventRange(), center.tags(), recipe.slots().keySet(), center.at() != null);
    }

    /** @param sites the places of a region, or empty for the named locations */
    public Placement place(String id, List<IncidentManager.OfferedSite> sites, List<NamedLocation> named, long seed, String center) {
        recipe(id);
        var selection = IncidentSelector.select(catalog.recipes().get(id), sites(sites, named), seed, center, ignored -> true, ignored -> true, true);
        Map<String, IncidentManager.SiteView> bindings = new LinkedHashMap<>();
        selection.sites().forEach((slot, site) -> bindings.put(slot, IncidentManager.SiteView.of(site)));
        return new Placement(Long.toString(seed), !bindings.isEmpty() ? Outcome.FOUND : selection.searchLimited() ? Outcome.LIMITED : Outcome.NONE,
                bindings, selection.rejected().stream().map(IncidentManager.RejectionView::of).toList());
    }

    /** The event at imaginary places that are as far apart as the recipe wants. */
    public YamlConfiguration sample(String id, Map<String, String> variables) {
        recipe(id);
        IncidentRecipe recipe = catalog.recipes().get(id);
        Map<String, NamedLocation> sites = new HashMap<>();
        List<String> slots = new ArrayList<>(recipe.slots().keySet());
        for (int index = 0; index < slots.size(); index++) {
            var slot = recipe.slots().get(slots.get(index));
            boolean center = slots.get(index).equals(IncidentRecipe.CENTER);
            double angle = 2 * Math.PI * index / slots.size(), distance = center ? 0 : (slot.minimumDistance() + slot.maximumDistance()) / 2.0;
            sites.put(slots.get(index), slot.at() != null ? slot.at() : new NamedLocation("sample." + index, "Erethon", Math.cos(angle) * distance, 64, Math.sin(angle) * distance, 0, 0, "", "", 0));
        }
        return recipe.bind(sites, variables);
    }

    /** What a region could fill in. The same numbers of enemies as in the game. */
    public static Map<String, String> variables(int level, int players, String enemy, String archer, String leader, String friend, String region) {
        Map<String, String> result = new HashMap<>(Map.of("enemy", enemy, "archer", archer, "leader", leader, "friend", friend, "region", region.replaceAll("[;=]", " ")));
        result.putAll(Map.of("theme_en", "Raiders", "theme_de", "Räuber", "leader_name", "Captain", "leader_name_en", "The captain", "leader_name_de", "Der Hauptmann",
                "leader_damage", "1.00", "leader_speed", "1.00", "leader_traits", "none", "leader_health", String.format(java.util.Locale.ROOT, "%.2f", 1 + .5 * (players - 1)), "level", String.valueOf(level)));
        result.put("count", String.valueOf(Math.clamp(2 + players, 3, 8)));
        result.put("few", String.valueOf(Math.clamp(1 + players / 2, 1, 4)));
        return result;
    }
}
