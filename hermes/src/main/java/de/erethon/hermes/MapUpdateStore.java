package de.erethon.hermes;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/** The files of the map updates: uploaded maps, which map each region was made from, and the updates themselves. */
final class MapUpdateStore {

    enum State {
        RUNNING, FAILED, READY,
        /** Waits for the next start of the server. */
        SCHEDULED, APPLYING, APPLIED, UNDO_SCHEDULED, UNDOING, UNDONE
    }

    /** An area that somebody drew. Both corners belong to it. */
    record Zone(boolean keep, int x1, int z1, int x2, int z2) {
        String option() {
            return Math.min(x1, x2) + "," + Math.min(z1, z2) + "," + Math.max(x1, x2) + "," + Math.max(z1, z2);
        }
    }

    static final class Update {
        String id;
        List<String> regions = List.of(), names = List.of();
        String oldMap, newMap;
        /** Which map everything outside of the regions had, if the update changes that too. */
        String outsideMap;
        List<Zone> zones = List.of();
        State state;
        /** What is happening right now, or what went wrong. */
        String message = "";
        String author, createdAt, scheduledBy, appliedAt;
        /** Set while files of the world are being replaced. If the server stops then, the backup has to come back. */
        boolean replacing;
        /** Content files that moved, below the plugins folder, for the Git export after the start. */
        List<String> content = List.of();
    }

    static final class MapInfo {
        String uploadedBy, uploadedAt;
    }

    /** @param byRegion only the regions that were updated since */
    static final class Origin {
        String map;
        /** For everything that belongs to no region, or null if that was never updated. */
        String outside;
        Map<String, String> byRegion = new TreeMap<>();

        String ofOutside() {
            return outside == null ? map : outside;
        }

        String of(String region) {
            return byRegion.getOrDefault(region, map);
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path root;

    MapUpdateStore(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    Path root() {
        return root;
    }

    // ---- Maps

    Path map(String name) {
        if (name == null || !name.matches("[\\w][\\w .()+-]{0,80}\\.world")) {
            throw new IllegalArgumentException("The file must be a .world file of WorldPainter with a simple name.");
        }
        return root.resolve("maps").resolve(name);
    }

    List<Map<String, Object>> maps() throws IOException {
        Path folder = root.resolve("maps");
        if (!Files.isDirectory(folder)) return List.of();
        List<Map<String, Object>> maps = new ArrayList<>();
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".world")).sorted(Comparator.comparing(MapUpdateStore::modified).reversed()).toList()) {
                MapInfo info = read(info(file), MapInfo.class, new MapInfo());
                Map<String, Object> map = new LinkedHashMap<>();
                map.put("name", file.getFileName().toString());
                map.put("size", Files.size(file));
                map.put("uploadedBy", info.uploadedBy == null ? "" : info.uploadedBy);
                map.put("uploadedAt", info.uploadedAt == null ? Files.getLastModifiedTime(file).toInstant().toString() : info.uploadedAt);
                maps.add(map);
            }
        }
        return maps;
    }

    void describe(String map, String uploadedBy, String uploadedAt) throws IOException {
        MapInfo info = new MapInfo();
        info.uploadedBy = uploadedBy;
        info.uploadedAt = uploadedAt;
        write(info(map(map)), info);
    }

    void deleteMap(String name) throws IOException {
        Origin origin = origin();
        boolean open = updates().stream().anyMatch(update -> name.equals(update.newMap) && update.state != State.FAILED && update.state != State.APPLIED && update.state != State.UNDONE);
        if (name.equals(origin.map) || name.equals(origin.outside) || origin.byRegion.containsValue(name) || open) {
            throw new IllegalArgumentException("This map is still needed for updates.");
        }
        Files.deleteIfExists(map(name));
        Files.deleteIfExists(info(map(name)));
    }

    private static Path info(Path map) {
        return map.resolveSibling(map.getFileName() + ".json");
    }

    // ---- Which map the world was made from

    synchronized Origin origin() throws IOException {
        return read(root.resolve("origin.json"), Origin.class, new Origin());
    }

    synchronized void save(Origin origin) throws IOException {
        write(root.resolve("origin.json"), origin);
    }

    /** @return the map that all these regions have now */
    String originOf(List<String> regions) throws IOException {
        Origin origin = origin();
        List<String> maps = regions.stream().map(origin::of).distinct().toList();
        if (regions.isEmpty() && origin.map != null) return origin.ofOutside();
        if (maps.isEmpty() || maps.contains(null)) throw new IllegalArgumentException("First choose which map the world was made from.");
        if (maps.size() > 1) {
            throw new IllegalArgumentException("These regions were last updated from different maps (" + String.join(", ", maps) + "). Update them separately.");
        }
        return maps.getFirst();
    }

    /** The exports of what changes outside of the regions. They take long, so all updates between the same maps share them. */
    Path outside(String oldMap, String newMap) {
        map(oldMap);
        map(newMap);
        return root.resolve("outside").resolve(oldMap + " to " + newMap);
    }

    // ---- Updates

    Path folder(String id) {
        if (id == null || !id.matches("[0-9a-z-]{1,40}")) throw new IllegalArgumentException("There is no such update.");
        return root.resolve("updates").resolve(id);
    }

    synchronized Update update(String id) throws IOException {
        Update update = read(folder(id).resolve("update.json"), Update.class, null);
        if (update == null) throw new IllegalArgumentException("There is no such update.");
        return update;
    }

    synchronized void save(Update update) throws IOException {
        write(folder(update.id).resolve("update.json"), update);
    }

    /** @return the latest first */
    synchronized List<Update> updates() throws IOException {
        Path folder = root.resolve("updates");
        if (!Files.isDirectory(folder)) return List.of();
        List<Update> updates = new ArrayList<>();
        try (Stream<Path> folders = Files.list(folder)) {
            for (Path each : folders.toList()) {
                Update update = read(each.resolve("update.json"), Update.class, null);
                if (update != null && update.state != null) updates.add(update);
            }
        }
        updates.sort(Comparator.comparing((Update update) -> update.createdAt).reversed());
        return updates;
    }

    void deleteUpdate(String id) throws IOException {
        delete(folder(id));
    }

    static void delete(Path folder) throws IOException {
        if (!Files.exists(folder)) return;
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
        }
    }

    // ---- Files

    private static <T> T read(Path file, Class<T> type, T fallback) throws IOException {
        if (!Files.isRegularFile(file)) return fallback;
        T value = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), type);
        return value == null ? fallback : value;
    }

    /** The server may stop at any time, so a half written file must never replace a good one. */
    private static void write(Path file, Object value) throws IOException {
        Files.createDirectories(file.getParent());
        Path part = file.resolveSibling(file.getFileName() + ".part");
        Files.writeString(part, GSON.toJson(value), StandardCharsets.UTF_8);
        replace(part, file);
    }

    static void replace(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static long modified(Path file) {
        try {
            return Files.getLastModifiedTime(file).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }
}
