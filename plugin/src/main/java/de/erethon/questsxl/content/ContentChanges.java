package de.erethon.questsxl.content;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/** What differs between two sets of content. Comments and formatting do not count, what a document uses from others does. */
public final class ContentChanges {

    /** One document that is new, different or gone.
     * @param before null if it is new
     * @param after  null if it is gone */
    public record Change(CompiledContent before, CompiledContent after) {
        public ContentSource source() {
            return (after == null ? before : after).source();
        }

        public String id() {
            return source().id();
        }
    }

    private final List<Change> changes;
    private final List<Pattern> changedNames;

    private ContentChanges(List<Change> changes, List<Pattern> changedNames) {
        this.changes = List.copyOf(changes);
        this.changedNames = List.copyOf(changedNames);
    }

    public static ContentChanges between(ContentSnapshot before, ContentSnapshot after) {
        Map<String, CompiledContent> old = byId(before), current = byId(after);
        ContentChanges result = new ContentChanges(List.of(), changedNames(before, after));
        List<Change> changes = new ArrayList<>();
        current.forEach((key, document) -> {
            CompiledContent previous = old.get(key);
            if (previous == null || !same(QxlDocuments.tree(previous.document()), QxlDocuments.tree(document.document()))
                    || result.affects(document.source().yaml())) {
                changes.add(new Change(previous, document));
            }
        });
        old.forEach((key, document) -> {
            if (!current.containsKey(key)) changes.add(new Change(document, null));
        });
        return new ContentChanges(changes, result.changedNames);
    }

    public List<Change> of(ContentKind kind) {
        return changes.stream().filter(change -> change.source().kind() == kind).toList();
    }

    public boolean touches(ContentKind... kinds) {
        return changes.stream().anyMatch(change -> List.of(kinds).contains(change.source().kind()));
    }

    public boolean isEmpty() {
        return changes.isEmpty();
    }

    /** @return whether a text uses a macro, template or participation profile that has changed */
    public boolean affects(String yaml) {
        return changedNames.stream().anyMatch(name -> name.matcher(yaml).find());
    }

    /**
     * The errors that speak against the new content. Those that the running content has as well do not, unless their document
     * is part of the change. Otherwise one old mistake would block everybody.
     */
    public List<ContentDiagnostic> blocking(List<ContentDiagnostic> running, List<ContentDiagnostic> found) {
        Set<List<String>> known = new HashSet<>();
        running.forEach(diagnostic -> known.add(identity(diagnostic)));
        Set<String> changed = new HashSet<>();
        changes.forEach(change -> changed.add(change.source().path()));
        return found.stream().filter(diagnostic -> diagnostic.severity() == DiagnosticSeverity.ERROR)
                .filter(diagnostic -> changed.contains(diagnostic.source()) || !known.contains(identity(diagnostic))).toList();
    }

    private static List<String> identity(ContentDiagnostic diagnostic) {
        return List.of(diagnostic.code(), String.valueOf(diagnostic.source()), String.valueOf(diagnostic.path()), String.valueOf(diagnostic.message()));
    }

    /** By id and not by path, so that a file can be moved to another folder. */
    private static Map<String, CompiledContent> byId(ContentSnapshot snapshot) {
        Map<String, CompiledContent> result = new LinkedHashMap<>();
        for (CompiledContent document : snapshot.documents()) {
            ContentSource source = document.source();
            // Such quests are not loaded, so moving one there is the same as deleting it
            if (source.kind() == ContentKind.QUEST && source.path().contains("disabled")) continue;
            String key = source.kind() + " " + source.id().toLowerCase(Locale.ROOT);
            if (result.putIfAbsent(key, document) != null) result.put(source.path(), document);
        }
        return result;
    }

    /** Maps with another order are equal, but the order of stages and actions matters. */
    private static boolean same(Object before, Object after) {
        return Objects.equals(before, after) && String.valueOf(before).equals(String.valueOf(after));
    }

    private static List<Pattern> changedNames(ContentSnapshot before, ContentSnapshot after) {
        Map<Pattern, String> texts = new LinkedHashMap<>();
        Map<String, Pattern> patterns = new LinkedHashMap<>();
        Map<String, Object> old = definitions(before), current = definitions(after);
        Set<String> names = new LinkedHashSet<>(old.keySet());
        names.addAll(current.keySet());
        Set<Pattern> changed = new LinkedHashSet<>();
        for (String name : names) {
            Pattern pattern = patterns.computeIfAbsent(name, ContentChanges::usage);
            texts.put(pattern, old.get(name) + "\n" + current.get(name));
            if (!same(old.get(name), current.get(name))) changed.add(pattern);
        }
        // Macros and templates can use others
        boolean found = true;
        while (found) {
            found = false;
            for (var entry : texts.entrySet()) {
                if (!changed.contains(entry.getKey()) && changed.stream().anyMatch(name -> name.matcher(entry.getValue()).find())) {
                    changed.add(entry.getKey());
                    found = true;
                    break;
                }
            }
        }
        return List.copyOf(changed);
    }

    /** What other documents use by its name, with the key that they use before it. */
    private static Map<String, Object> definitions(ContentSnapshot snapshot) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (CompiledContent document : snapshot.documents()) {
            ContentKind kind = document.source().kind();
            if (kind == ContentKind.PARTICIPATION_PROFILES) {
                QxlDocuments.tree(document.document()).forEach((id, profile) -> result.put("participationProfile " + id, profile));
            }
            if (kind != ContentKind.MACRO) continue;
            ConfigurationSection templates = document.document().getConfigurationSection("templates");
            QxlDocuments.tree(templates).forEach((id, template) -> result.put("template " + id, template));
            QxlDocuments.tree(document.document()).forEach((id, macro) -> {
                if (!id.equals("templates")) result.put("call " + id, macro);
            });
        }
        return result;
    }

    private static Pattern usage(String definition) {
        String key = definition.substring(0, definition.indexOf(' ')), name = Pattern.quote(definition.substring(key.length() + 1));
        return key.equals("call") ? Pattern.compile("call_" + name + "(_\\d+)?(?![A-Za-z0-9_])")
                : Pattern.compile("\\b" + key + "['\"]?\\s*[:=]\\s*['\"]?" + name + "(?![A-Za-z0-9_])");
    }
}
