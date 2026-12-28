package de.erethon.hermes;

import org.bukkit.Material;
import org.bukkit.entity.EntityType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * What a change means for everything else on the server, before it is published.
 *
 * @param uses   what names the changed files
 * @param issues what is missing or breaks
 */
record BundleCheck(List<Uses> uses, List<Issue> issues) {

    record Uses(String type, String path, List<ContentUses.Use> users) {}

    /** @param needed a file that has to be published as well, null if there is none
     *  @param affects names of the quests, events and dungeons that would show it to players */
    record Issue(boolean error, String title, String message, String type, String path, String at, Needed needed, List<String> affects) {}

    record Needed(String type, String path, String author) {}

    /** @param before null for a new file */
    record Item(ContentUses.File before, ContentUses.File after) {}

    private static final Set<HermesContentType> EXPERIENCES = Set.of(HermesContentType.QUESTS, HermesContentType.EVENTS, HermesContentType.INCIDENTS, HermesContentType.INTERACTIONS,
            HermesContentType.DIALOGUES, HermesContentType.ARIADNE_DUNGEONS);
    /** Only these are checked for names that nothing has, because the names are always ids. */
    private static final Set<HermesContentType> STRICT = Set.of(HermesContentType.AETHER_MOBS, HermesContentType.HEPHAESTUS_ITEMS, HermesContentType.EVENTS, HermesContentType.QUESTS,
            HermesContentType.DIALOGUES, HermesContentType.HEPHAESTUS_SHOPS, HermesContentType.FACTIONS_HOME, HermesContentType.INCIDENT_PATTERNS);

    /** @param drafts unpublished files of others with who saved them */
    static BundleCheck of(List<Item> bundle, List<ContentUses.File> live, Map<ContentUses.File, String> drafts, Predicate<ContentUses.Reference> vanilla) {
        Set<String> replaced = new LinkedHashSet<>();
        bundle.forEach(item -> replaced.add(key(item.after())));
        List<ContentUses.File> together = new ArrayList<>(live.stream().filter(file -> !replaced.contains(key(file))).toList());
        bundle.forEach(item -> together.add(item.after()));

        List<Uses> uses = new ArrayList<>();
        List<Issue> issues = new ArrayList<>();
        for (Item item : bundle) {
            ContentUses.File file = item.after();
            List<ContentUses.Use> users = ContentUses.of(file, together);
            uses.add(new Uses(file.type().id(), file.path(), users));
            List<String> affects = affected(file, together);
            Set<String> old = new LinkedHashSet<>();
            if (item.before() != null) item.before().references().forEach(reference -> old.add(reference.type() + "/" + reference.id()));

            Map<String, ContentUses.Reference> names = new LinkedHashMap<>();
            file.references().forEach(reference -> names.putIfAbsent(reference.type() + "/" + reference.id().toLowerCase(Locale.ROOT), reference));
            for (ContentUses.Reference reference : names.values()) {
                if (together.stream().anyMatch(other -> ContentUses.defines(other, reference))) continue;
                var draft = drafts.entrySet().stream().filter(entry -> !replaced.contains(key(entry.getKey())) && ContentUses.defines(entry.getKey(), reference)).findFirst().orElse(null);
                if (draft != null) {
                    issues.add(new Issue(true, "Not published yet", reference.id() + " is only a draft" + (draft.getValue().isEmpty() ? "" : " of " + draft.getValue()) + ". Publish it together with this.",
                            file.type().id(), file.path(), reference.at(), new Needed(draft.getKey().type().id(), draft.getKey().path(), draft.getValue()), affects));
                } else if (STRICT.contains(reference.type()) && !vanilla.test(reference)) {
                    // What was wrong before is no reason to stop this change.
                    boolean before = old.contains(reference.type() + "/" + reference.id());
                    issues.add(new Issue(false, "Unknown " + singular(reference.type()), "Nothing is called " + reference.id() + (before ? ". The published version has the same problem." : "."),
                            file.type().id(), file.path(), reference.at(), null, affects));
                }
            }
            if (item.before() != null) {
                Set<String> gone = new LinkedHashSet<>(item.before().defines());
                gone.removeAll(file.defines());
                for (ContentUses.File other : together) {
                    if (key(other).equals(key(file))) continue;
                    for (ContentUses.Reference reference : other.references()) {
                        if (gone.stream().noneMatch(reference.id()::equalsIgnoreCase) || !ContentUses.defines(item.before(), reference)) continue;
                        issues.add(new Issue(true, "Still used", other.id() + " needs " + reference.id() + ", which this change removes or renames.", other.type().id(), other.path(), reference.at(), null, affected(other, together)));
                    }
                }
            }
            for (String at : file.halfTranslated()) {
                issues.add(new Issue(false, "Missing translation", "This text exists in only one language.", file.type().id(), file.path(), at, null, List.of()));
            }
        }
        // The same draft can be needed by many files.
        return new BundleCheck(uses, issues.stream().distinct().sorted(java.util.Comparator.comparing(Issue::error).reversed()).toList());
    }

    /** The quests, events and dungeons that players would notice it in, also through something in between. */
    private static List<String> affected(ContentUses.File file, List<ContentUses.File> files) {
        Set<String> result = new LinkedHashSet<>();
        Set<String> seen = new LinkedHashSet<>(Set.of(key(file)));
        List<ContentUses.File> next = List.of(file);
        for (int step = 0; step < 3 && !next.isEmpty(); step++) {
            List<ContentUses.File> found = new ArrayList<>();
            for (ContentUses.File each : next) {
                if (EXPERIENCES.contains(each.type())) result.add(each.name().isBlank() ? each.id() : each.name());
                if (step > 0 && EXPERIENCES.contains(each.type())) continue;
                for (ContentUses.File other : files) {
                    if (other.references().stream().anyMatch(reference -> ContentUses.defines(each, reference)) && seen.add(key(other))) found.add(other);
                }
            }
            next = found;
        }
        return result.stream().limit(8).toList();
    }

    static boolean isVanilla(ContentUses.Reference reference) {
        String id = reference.id().startsWith("minecraft:") ? reference.id().substring("minecraft:".length()) : reference.id();
        return switch (reference.type()) {
            case AETHER_MOBS -> {
                try {
                    EntityType.valueOf(id.toUpperCase(Locale.ROOT));
                    yield true;
                } catch (IllegalArgumentException unknown) {
                    yield false;
                }
            }
            case HEPHAESTUS_ITEMS -> Material.matchMaterial(id) != null || reference.id().contains(":");
            default -> false;
        };
    }

    private static String key(ContentUses.File file) {
        return file.type().id() + "/" + file.path();
    }

    private static String singular(HermesContentType type) {
        return switch (type) {
            case AETHER_MOBS -> "mob";
            case HEPHAESTUS_ITEMS -> "item";
            case FACTIONS_HOME -> "resident";
            case INCIDENT_PATTERNS -> "pattern";
            case HEPHAESTUS_SHOPS -> "shop";
            default -> type.label().toLowerCase(Locale.ROOT).replaceAll("s$", "");
        };
    }
}
