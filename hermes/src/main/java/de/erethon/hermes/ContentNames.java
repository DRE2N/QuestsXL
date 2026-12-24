package de.erethon.hermes;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The names that players see for content files, so that authors can find a file by them.
 * A file is only read again after it has changed.
 */
final class ContentNames {

    private static final Pattern NAME = Pattern.compile("^(displayName|name|sender):(.*)$");
    private static final Pattern LANGUAGE = Pattern.compile("^\\s+(en|en_us|de|de_de):(.*)$");
    private static final Pattern INLINE_LANGUAGE = Pattern.compile("[{,]\\s*(?:en|en_us):\\s*(\"[^\"]*\"|'[^']*'|[^,}]*)");

    private record Known(String version, String name) {}

    private final Map<Path, Known> known = new ConcurrentHashMap<>();

    /** Adds the name to every entry that has one. The entries need the time and size of their file. */
    void addTo(Path root, Collection<Map<String, Object>> entries) {
        // Reading thousands of files one after the other takes seconds on a mounted folder.
        entries.parallelStream().forEach(entry -> {
            String name = nameOf(root.resolve(String.valueOf(entry.get("path"))), entry.get("updatedAt") + "/" + entry.get("size"));
            if (!name.isEmpty()) entry.put("name", name);
        });
    }

    private String nameOf(Path file, String version) {
        Known last = known.get(file);
        if (last != null && last.version().equals(version)) return last.name();
        String name = "";
        try (Stream<String> lines = Files.lines(file, StandardCharsets.UTF_8)) {
            name = read(lines.toList());
        } catch (IOException | RuntimeException ignored) {
            // A file that cannot be read is still listed by its ID.
        }
        known.put(file, new Known(version, name));
        return name;
    }

    /** @return the text as it is in the file, in the form {@code en=…; de=…} or just the English one */
    static String read(List<String> lines) {
        for (int index = 0; index < lines.size(); index++) {
            Matcher name = NAME.matcher(lines.get(index));
            if (!name.matches()) continue;
            String value = name.group(2).strip();
            if (value.startsWith("{")) {
                Matcher inline = INLINE_LANGUAGE.matcher(value);
                return inline.find() ? unquote(inline.group(1).strip()) : "";
            }
            if (!value.isEmpty() && !value.startsWith("#")) return unquote(value);
            String other = "";
            for (int next = index + 1; next < lines.size(); next++) {
                Matcher language = LANGUAGE.matcher(lines.get(next));
                if (!language.matches()) break;
                String text = unquote(language.group(2).strip());
                if (language.group(1).startsWith("en") && !text.isEmpty()) return text;
                if (other.isEmpty()) other = text;
            }
            return other;
        }
        return "";
    }

    private static String unquote(String value) {
        if (value.length() < 2) return value;
        char quote = value.charAt(0);
        if ((quote != '"' && quote != '\'') || value.charAt(value.length() - 1) != quote) return value;
        String inner = value.substring(1, value.length() - 1);
        return quote == '\'' ? inner.replace("''", "'") : inner.replace("\\\"", "\"");
    }
}
