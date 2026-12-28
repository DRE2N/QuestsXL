package de.erethon.hermes;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** What was published together, with the version before it, so that a change can be taken back as a whole. */
final class PublishedBundles {
    private static final int KEPT = 40;
    private static final DateTimeFormatter ID = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    /** @param before null if the file did not exist */
    record Change(String type, String path, String before, String after) {}

    /** @param restored the bundle that this one takes back, empty for ordinary ones */
    record Bundle(String id, String author, long at, String restored, List<Change> changes) {}

    private final Path folder;

    PublishedBundles(Path folder) {
        this.folder = folder;
    }

    synchronized String save(String author, String restored, List<Change> changes) throws IOException {
        String id = LocalDateTime.now().format(ID);
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("author", author);
        yaml.set("at", System.currentTimeMillis());
        yaml.set("restored", restored);
        List<Map<String, String>> rows = new ArrayList<>();
        for (Change change : changes) {
            Map<String, String> row = new LinkedHashMap<>();
            row.put("type", change.type());
            row.put("path", change.path());
            if (change.before() != null) row.put("before", change.before());
            if (change.after() != null) row.put("after", change.after());
            rows.add(row);
        }
        yaml.set("changes", rows);
        Files.createDirectories(folder);
        yaml.save(folder.resolve(id + ".yml").toFile());
        List<Path> files = files();
        for (Path old : files.subList(Math.min(KEPT, files.size()), files.size())) Files.deleteIfExists(old);
        return id;
    }

    /** @return the latest first */
    synchronized List<Bundle> list() throws IOException {
        return files().stream().map(PublishedBundles::read).toList();
    }

    synchronized Bundle get(String id) {
        Path file = folder.resolve(id + ".yml").normalize();
        if (!id.matches("[0-9-]+") || !Files.isRegularFile(file)) throw new IllegalArgumentException("This change is not kept any more.");
        return read(file);
    }

    private List<Path> files() throws IOException {
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(file -> file.getFileName().toString().matches("[0-9-]+\\.yml")).sorted(Comparator.reverseOrder()).toList();
        }
    }

    private static Bundle read(Path file) {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file.toFile());
        List<Change> changes = new ArrayList<>();
        for (Map<?, ?> row : yaml.getMapList("changes")) {
            changes.add(new Change(text(row.get("type")), text(row.get("path")), text(row.get("before")), text(row.get("after"))));
        }
        return new Bundle(file.getFileName().toString().replace(".yml", ""), yaml.getString("author", ""), yaml.getLong("at"), yaml.getString("restored", ""), changes);
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }
}
