package de.erethon.hermes;

import de.erethon.questsxl.content.CompiledContent;
import de.erethon.questsxl.content.ContentKind;
import de.erethon.questsxl.content.ContentSnapshot;
import de.erethon.questsxl.livingworld.EventSelector;
import de.erethon.questsxl.livingworld.EventVariants;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Which events count toward which quests, now and with a draft.
 *
 * @param selections for a quest: what each of its objectives counts
 * @param quests     for an event: the quests that it counts toward
 */
record EventMatches(List<Selection> selections, List<Counted> quests) {

    record Event(String id, String name) {}

    /** @param reason why it does not count */
    record Skipped(String id, String name, String reason) {}

    record Selection(String path, List<Event> matched, List<Skipped> skipped, List<String> added, List<String> removed) {}

    /**
     * @param event  the event or incident of the file
     * @param period daily or weekly if the quest is in one of these pools, empty otherwise
     * @param change added, removed or same
     */
    record Counted(String event, String quest, String name, String period, String change) {}

    private record Known(String id, String name, EventSelector.Purpose purpose, boolean incident, String source, Set<String> mobs) {}

    /** @param source path of the file in the snapshots */
    static EventMatches of(ContentSnapshot live, ContentSnapshot draft, String source) {
        CompiledContent own = find(draft, source);
        if (own == null) return new EventMatches(List.of(), List.of());
        Map<String, Known> before = events(live), after = events(draft);
        if (own.source().kind() == ContentKind.QUEST) {
            CompiledContent published = find(live, source);
            Map<String, ConfigurationSection> old = published == null ? Map.of() : objectives(published.document(), "complete_event");
            List<Selection> selections = new ArrayList<>();
            objectives(own.document(), "complete_event").forEach((path, objective) -> selections.add(selection(path, objective, old.get(path), before, after)));
            return new EventMatches(selections, List.of());
        }
        List<Counted> counted = new ArrayList<>();
        Map<String, String> periods = periods(draft);
        for (CompiledContent quest : draft.documents()) {
            if (quest.source().kind() != ContentKind.QUEST) continue;
            CompiledContent published = find(live, quest.source().path());
            for (Known event : after.values()) {
                if (!event.source().equals(source)) continue;
                boolean now = counts(quest, event);
                Known earlier = before.get(event.id());
                boolean then = published != null && earlier != null && counts(published, earlier);
                if (now || then) {
                    counted.add(new Counted(event.id(), quest.source().id(), name(quest.document(), quest.source().id()),
                            periods.getOrDefault(quest.source().id().toLowerCase(Locale.ROOT), ""), now == then ? "same" : now ? "added" : "removed"));
                }
            }
        }
        return new EventMatches(List.of(), counted);
    }

    private static Selection selection(String path, ConfigurationSection objective, ConfigurationSection published, Map<String, Known> before, Map<String, Known> after) {
        Set<String> then = new TreeSet<>(), now = new TreeSet<>();
        if (published != null) before.values().stream().filter(event -> matches(published, event)).forEach(event -> then.add(event.id()));
        List<Event> matched = new ArrayList<>();
        List<Skipped> skipped = new ArrayList<>();
        for (Known event : after.values()) {
            if (matches(objective, event)) {
                now.add(event.id());
                matched.add(new Event(event.id(), event.name()));
            } else if (objective.contains("select")) skipped.add(new Skipped(event.id(), event.name(), reason(objective, event)));
        }
        Set<String> added = new TreeSet<>(now), removed = new TreeSet<>(then);
        added.removeAll(then);
        removed.removeAll(now);
        return new Selection(path, matched, skipped, List.copyOf(added), List.copyOf(removed));
    }

    private static String reason(ConfigurationSection objective, Known event) {
        if (event.purpose() == EventSelector.Purpose.TRAINING) return "Training";
        if (event.purpose() == EventSelector.Purpose.TEST) return "Test";
        return ids(objective, "exclude").contains(event.id().toLowerCase(Locale.ROOT)) ? "Excluded" : event.incident() ? "Incident" : "Fixed event";
    }

    private static boolean counts(CompiledContent quest, Known event) {
        return objectives(quest.document(), "complete_event").values().stream().anyMatch(objective -> matches(objective, event))
                || objectives(quest.document(), "kill_mob").values().stream().anyMatch(objective -> {
                    Set<String> wanted = ids(objective, objective.contains("mobs") ? "mobs" : "mob");
                    return event.mobs().stream().anyMatch(wanted::contains);
                });
    }

    private static boolean matches(ConfigurationSection objective, Known event) {
        if (ids(objective, "event").contains(event.id().toLowerCase(Locale.ROOT))) return true;
        String select = objective.getString("select", "");
        if (select.isBlank()) return false;
        try {
            return new EventSelector(EventSelector.Kind.byName(select), ids(objective, "exclude")).matches(event.id(), event.purpose(), event.incident());
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static Set<String> ids(ConfigurationSection section, String key) {
        Set<String> result = new TreeSet<>();
        List<?> values = section.isList(key) ? section.getList(key) : section.contains(key) ? List.of(section.getString(key, "").split(",")) : List.of();
        values.forEach(value -> result.add(String.valueOf(value).trim().toLowerCase(Locale.ROOT)));
        result.remove("");
        return result;
    }

    private static CompiledContent find(ContentSnapshot snapshot, String source) {
        return snapshot.documents().stream().filter(content -> content.source().path().equals(source)).findFirst().orElse(null);
    }

    private static Map<String, Known> events(ContentSnapshot snapshot) {
        Map<String, Known> events = new TreeMap<>();
        for (CompiledContent content : snapshot.documents()) {
            if (content.source().kind() == ContentKind.EVENT) {
                YamlConfiguration document = content.document();
                add(events, content.source().id(), document, false, content.source().path(), document);
                var variants = document.getConfigurationSection(EventVariants.VARIANTS);
                for (String variant : variants == null ? Set.<String>of() : variants.getKeys(false)) add(events, content.source().id() + "_" + variant, document, false, content.source().path(), document);
            } else if (content.source().kind() == ContentKind.INCIDENTS) {
                var recipes = content.document().getConfigurationSection("recipes");
                for (String id : recipes == null ? Set.<String>of() : recipes.getKeys(false)) {
                    var event = recipes.getConfigurationSection(id + ".event");
                    if (event != null) add(events, id, event, true, content.source().path(), event);
                }
            }
        }
        return events;
    }

    private static void add(Map<String, Known> events, String id, ConfigurationSection document, boolean incident, String source, ConfigurationSection script) {
        EventSelector.Purpose purpose;
        try {
            purpose = EventSelector.Purpose.byName(document.getString("purpose"));
        } catch (IllegalArgumentException exception) {
            purpose = EventSelector.Purpose.WORLD;
        }
        Set<String> mobs = new TreeSet<>();
        objectives(script, "spawn_mob").values().forEach(spawn -> mobs.addAll(ids(spawn, "mob")));
        events.put(id, new Known(id, name(document, id), purpose, incident, source, mobs));
    }

    private static String name(ConfigurationSection document, String id) {
        String text = document.getString("displayName", id);
        for (String part : text.split(";")) {
            if (part.strip().startsWith("en=")) return part.strip().substring(3).replaceAll("<[^>]*>", "");
        }
        return text;
    }

    private static Map<String, String> periods(ContentSnapshot snapshot) {
        Map<String, String> result = new LinkedHashMap<>();
        for (CompiledContent content : snapshot.documents()) {
            for (String period : List.of("daily", "weekly")) {
                content.document().getStringList(period + ".questPool").forEach(quest -> result.put(quest.toLowerCase(Locale.ROOT), period));
            }
        }
        return result;
    }

    /** @return the components of a type by their path */
    static Map<String, ConfigurationSection> objectives(ConfigurationSection section, String type) {
        Map<String, ConfigurationSection> found = new LinkedHashMap<>();
        collect(section, "", type, found);
        return found;
    }

    private static void collect(ConfigurationSection section, String path, String type, Map<String, ConfigurationSection> found) {
        if (type.equals(section.getString("type"))) found.put(path, section);
        for (String key : section.getKeys(false)) {
            ConfigurationSection child = section.getConfigurationSection(key);
            if (child != null) collect(child, path.isEmpty() ? key : path + "." + key, type, found);
        }
    }
}
