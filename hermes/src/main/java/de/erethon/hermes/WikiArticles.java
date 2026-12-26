package de.erethon.hermes;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The articles of the Athena wiki. Every language has a Markdown file of its own, and Hermes edits them together as one
 * document with the Markdown below {@code en} and {@code de}. The settings are the same in both files.
 */
final class WikiArticles {

    static final List<String> LANGUAGES = List.of("en", "de");
    private static final String EXTENSION = ".md";
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]+");
    private static final Pattern TITLE = Pattern.compile("\\A\\s*#[ \\t]+(\\S.*)");
    private static final Pattern LINK = Pattern.compile("]\\(\\s*wiki:([^)\\s]*)\\s*\\)");
    private static final Pattern IMAGE = Pattern.compile("!\\[[^]]*]\\(");

    /** Settings in front of the title, between two lines of dashes. */
    private static final Pattern SETTINGS = Pattern.compile("\\A---[ \\t]*\\n((?:[a-z]+:.*\\n)*)---[ \\t]*(?:\\n|\\z)");

    /**
     * @param parent ID of the article it belongs to, or an empty text
     * @param first whether it comes before the others in a list
     * @param texts the Markdown by language, with an empty text for a missing one
     */
    record Article(String parent, boolean first, Map<String, String> texts) {
    }

    private final Path root;

    WikiArticles(Path root) {
        this.root = root;
    }

    /** @param itemPath an ID with or without {@code .yml}, as the editor names the document */
    static String id(String itemPath) {
        String id = itemPath == null ? "" : itemPath.trim().replaceFirst("\\.ya?ml$", "");
        if (!ID.matcher(id).matches()) {
            throw new IllegalArgumentException("Wiki articles cannot be in folders, and their ID can only have letters, numbers, _ and -.");
        }
        return id;
    }

    Path file(String language, String id) {
        return root.resolve(language).resolve(id + EXTENSION);
    }

    /** @return the files of an article that exist */
    List<Path> files(String id) {
        return LANGUAGES.stream().map(language -> file(language, id)).filter(Files::isRegularFile).toList();
    }

    Set<String> ids() throws IOException {
        Set<String> ids = new TreeSet<>();
        for (String language : LANGUAGES) {
            Path folder = root.resolve(language);
            if (!Files.isDirectory(folder)) continue;
            try (Stream<Path> files = Files.list(folder)) {
                files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(EXTENSION))
                        .map(name -> name.substring(0, name.length() - EXTENSION.length()))
                        .filter(id -> ID.matcher(id).matches()).forEach(ids::add);
            }
        }
        return ids;
    }

    Article read(String id) throws IOException {
        String parent = "";
        boolean first = false;
        Map<String, String> texts = new LinkedHashMap<>();
        for (String language : LANGUAGES) {
            Path file = file(language, id);
            String text = Files.isRegularFile(file) ? normalize(Files.readString(file, StandardCharsets.UTF_8)) : "";
            Matcher settings = SETTINGS.matcher(text);
            if (settings.find()) {
                for (String line : settings.group(1).lines().toList()) {
                    String value = line.substring(line.indexOf(':') + 1).strip();
                    if (line.startsWith("parent:") && parent.isEmpty()) parent = value;
                    if (line.startsWith("first:")) first |= value.equalsIgnoreCase("true");
                }
            }
            texts.put(language, withoutSettings(text));
        }
        return new Article(parent, first, texts);
    }

    /** Writes one file for every language that has a text and removes the others. */
    void write(String id, Article article) throws IOException {
        String settings = (article.parent().isEmpty() ? "" : "parent: " + article.parent() + "\n") + (article.first() ? "first: true\n" : "");
        for (String language : LANGUAGES) {
            Path file = file(language, id);
            String text = normalize(article.texts().getOrDefault(language, ""));
            if (text.isEmpty()) {
                Files.deleteIfExists(file);
            } else {
                Files.createDirectories(file.getParent());
                Files.writeString(file, (settings.isEmpty() ? "" : "---\n" + settings + "---\n") + text + "\n", StandardCharsets.UTF_8);
            }
        }
    }

    static String withoutSettings(String markdown) {
        return SETTINGS.matcher(normalize(markdown)).replaceFirst("");
    }

    /** The titles in the form {@code en=…; de=…} that Hermes uses for names. */
    static String name(Article article) {
        List<String> names = new ArrayList<>();
        article.texts().forEach((language, text) -> {
            String title = title(text);
            if (!title.isEmpty()) names.add(language + "=" + title.replace(';', ','));
        });
        return String.join("; ", names);
    }

    static String title(String markdown) {
        Matcher title = TITLE.matcher(markdown);
        return title.find() ? title.group(1).strip() : "";
    }

    /** The editor writes documents in exactly the same way, so that unchanged articles are not seen as edited. */
    static String toYaml(Article article) {
        StringBuilder yaml = new StringBuilder();
        if (!article.parent().isEmpty()) yaml.append("parent: \"").append(article.parent()).append("\"\n");
        if (article.first()) yaml.append("first: true\n");
        for (String language : LANGUAGES) {
            String text = article.texts().getOrDefault(language, "");
            if (text.isEmpty()) {
                yaml.append(language).append(": \"\"\n");
                continue;
            }
            yaml.append(language).append(": |2+\n");
            for (String line : text.split("\n", -1)) yaml.append(line.isEmpty() ? "" : "  ").append(line).append('\n');
        }
        return yaml.toString();
    }

    static Article fromYaml(String yaml) throws InvalidConfigurationException {
        YamlConfiguration document = new YamlConfiguration();
        document.loadFromString(yaml == null ? "" : yaml);
        Map<String, String> texts = new LinkedHashMap<>();
        for (String language : LANGUAGES) texts.put(language, normalize(document.getString(language, "")));
        return new Article(document.getString("parent", "").strip(), document.getBoolean("first"), texts);
    }

    /** @return what keeps an article from being published, in plain words */
    static List<String> problems(String id, Article article) {
        List<String> problems = new ArrayList<>();
        if (article.texts().values().stream().allMatch(String::isEmpty)) problems.add("The article is empty.");
        article.texts().forEach((language, text) -> {
            if (!text.isEmpty() && title(text).isEmpty()) problems.add("The " + label(language) + " article needs a title.");
        });
        if (!article.parent().isEmpty() && !ID.matcher(article.parent()).matches()) problems.add("“" + article.parent() + "” is not the ID of an article.");
        if (article.parent().equalsIgnoreCase(id)) problems.add("The article cannot belong to itself.");
        return problems;
    }

    /** @param known the IDs of all published articles */
    static List<String> warnings(String id, Article article, Set<String> known) {
        Set<String> all = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        all.addAll(known);
        all.add(id);
        List<String> warnings = new ArrayList<>();
        if (!article.parent().isEmpty() && !all.contains(article.parent())) {
            warnings.add("It belongs to “" + article.parent() + "”, which is not published. Until then it is listed in the contents.");
        }
        article.texts().forEach((language, text) -> {
            if (text.isEmpty()) {
                warnings.add("There is no " + label(language) + " text yet. Those players see the other language.");
                return;
            }
            for (String target : links(text)) {
                if (!all.contains(target)) warnings.add("The " + label(language) + " text links to “" + target + "”, which is not published. Players see plain text there.");
            }
            if (IMAGE.matcher(text).find()) warnings.add("The " + label(language) + " text has an image. The wiki cannot show images.");
        });
        return warnings;
    }

    /** @return other articles that link to this one or belong to it */
    List<String> linkingTo(String id) throws IOException {
        List<String> result = new ArrayList<>();
        for (String other : ids()) {
            if (other.equalsIgnoreCase(id)) continue;
            Article article = read(other);
            if (article.parent().equalsIgnoreCase(id) || article.texts().values().stream().anyMatch(text -> links(text).contains(id.toLowerCase(Locale.ROOT)))) result.add(other);
        }
        return result;
    }

    static Set<String> links(String markdown) {
        Set<String> targets = new TreeSet<>();
        Matcher link = LINK.matcher(markdown);
        while (link.find()) targets.add(link.group(1).toLowerCase(Locale.ROOT));
        return targets;
    }

    private static String label(String language) {
        return language.equals("de") ? "German" : "English";
    }

    private static String normalize(String text) {
        return text.replace("\r\n", "\n").replace('\r', '\n').stripTrailing();
    }
}
