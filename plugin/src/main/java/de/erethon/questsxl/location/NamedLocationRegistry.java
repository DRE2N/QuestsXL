package de.erethon.questsxl.location;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * File-backed registry for reusable authored world locations.
 */
public final class NamedLocationRegistry {

    private final File file;
    private final Consumer<String> warningSink;
    private final BiConsumer<String, Boolean> changeListener;
    private final Map<String, NamedLocation> locations = new LinkedHashMap<>();
    private final Map<String, String> references = new LinkedHashMap<>();

    public NamedLocationRegistry(File file, Consumer<String> warningSink,
                                 BiConsumer<String, Boolean> changeListener) {
        this.file = file;
        this.warningSink = warningSink == null ? ignored -> { } : warningSink;
        this.changeListener = changeListener == null ? (ignored, deleted) -> { } : changeListener;
        reload();
    }

    public synchronized List<NamedLocation> getLocations() {
        return locations.values().stream()
                .sorted(Comparator.comparing(NamedLocation::id, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public synchronized Optional<NamedLocation> get(String id) {
        return Optional.ofNullable(locations.get(NamedLocation.lookupKey(id)));
    }

    public synchronized List<NamedLocationEntry> getEntries() {
        Map<String, NamedLocationEntry> entries = new LinkedHashMap<>();
        references.forEach((key, id) -> entries.put(key, new NamedLocationEntry(id, locations.get(key))));
        locations.forEach((key, location) ->
                entries.put(key, new NamedLocationEntry(location.id(), location)));
        return entries.values().stream()
                .sorted(Comparator.comparing(NamedLocationEntry::id, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public synchronized List<String> getKnownIds() {
        return getEntries().stream().map(NamedLocationEntry::id).toList();
    }

    public synchronized void registerReference(String id) {
        String validId = NamedLocation.requireValidId(id);
        references.putIfAbsent(NamedLocation.lookupKey(validId), validId);
    }

    public synchronized void clearReferences() {
        references.clear();
    }

    public synchronized boolean isReferenced(String id) {
        return references.containsKey(NamedLocation.lookupKey(id));
    }

    public synchronized NamedLocation resolve(String id) {
        String key = NamedLocation.lookupKey(id);
        NamedLocation location = locations.get(key);
        if (location != null) {
            return location;
        }
        if (references.containsKey(key)) {
            throw new IllegalStateException("Named location '" + references.get(key)
                    + "' is referenced by content but has not been set.");
        }
        throw new IllegalArgumentException("Unknown named location reference '" + id + "'.");
    }

    public synchronized NamedLocation save(NamedLocation location) {
        String key = location.lookupKey();
        NamedLocation existing = locations.get(key);
        String storedId = existing == null ? location.id() : existing.id();
        NamedLocation stored = new NamedLocation(storedId, location.world(), location.x(), location.y(),
                location.z(), location.yaw(), location.pitch(), location.description(),
                location.updatedBy(), location.updatedAt());
        Map<String, NamedLocation> previous = new LinkedHashMap<>(locations);
        locations.put(key, stored);
        persistOrRestore(previous);
        changeListener.accept(stored.id(), false);
        return stored;
    }

    public synchronized boolean delete(String id) {
        String key = NamedLocation.lookupKey(id);
        NamedLocation existing = locations.get(key);
        if (existing == null) {
            return false;
        }
        Map<String, NamedLocation> previous = new LinkedHashMap<>(locations);
        locations.remove(key);
        persistOrRestore(previous);
        changeListener.accept(existing.id(), true);
        return true;
    }

    /**
     * Moves every location of a group, for places that were moved together with their blocks.
     *
     * @param group the part of the ids before a dot, e.g. "tutorial" for tutorial.start but not tutorial_exit.blue
     * @return how many locations were moved
     */
    public synchronized int move(String group, double x, double y, double z, String updatedBy) {
        String prefix = NamedLocation.lookupKey(group) + ".";
        Map<String, NamedLocation> previous = new LinkedHashMap<>(locations);
        List<String> moved = new ArrayList<>();
        locations.replaceAll((key, old) -> {
            if (!key.startsWith(prefix)) return old;
            moved.add(old.id());
            return new NamedLocation(old.id(), old.world(), old.x() + x, old.y() + y, old.z() + z, old.yaw(), old.pitch(),
                    old.description(), updatedBy, System.currentTimeMillis());
        });
        if (moved.isEmpty()) return 0;
        persistOrRestore(previous);
        moved.forEach(id -> changeListener.accept(id, false));
        return moved.size();
    }

    /**
     * Reloads the complete registry. Invalid files leave the previous working
     * snapshot active.
     *
     * @return true when the file was loaded successfully
     */
    public synchronized boolean reload() {
        try {
            Map<String, NamedLocation> loaded = parse();
            locations.clear();
            locations.putAll(loaded);
            return true;
        } catch (RuntimeException exception) {
            warningSink.accept("Could not load named locations from " + file + ": " + exception.getMessage()
                    + ". Keeping the previous working registry.");
            return false;
        }
    }

    /** @return brings back the locations as they are now, without writing them */
    public synchronized Runnable remember() {
        Map<String, NamedLocation> before = new LinkedHashMap<>(locations);
        return () -> {
            synchronized (this) {
                locations.clear();
                locations.putAll(before);
            }
        };
    }

    public File getFile() {
        return file;
    }

    private Map<String, NamedLocation> parse() {
        YamlConfiguration config = file.exists()
                ? YamlConfiguration.loadConfiguration(file)
                : new YamlConfiguration();
        Map<String, NamedLocation> loaded = new LinkedHashMap<>();
        int index = 0;
        for (Map<?, ?> entry : config.getMapList("locations")) {
            index++;
            NamedLocation location = fromMap(entry, index);
            if (loaded.putIfAbsent(location.lookupKey(), location) != null) {
                throw new IllegalArgumentException("Duplicate named location ID '" + location.id() + "'.");
            }
        }
        return loaded;
    }

    private NamedLocation fromMap(Map<?, ?> entry, int index) {
        String path = "locations[" + index + "]";
        return new NamedLocation(
                requiredString(entry, "id", path),
                requiredString(entry, "world", path),
                requiredDouble(entry, "x", path),
                requiredDouble(entry, "y", path),
                requiredDouble(entry, "z", path),
                optionalFloat(entry, "yaw"),
                optionalFloat(entry, "pitch"),
                optionalString(entry, "description"),
                optionalString(entry, "updatedBy"),
                optionalLong(entry, "updatedAt")
        );
    }

    private void persistOrRestore(Map<String, NamedLocation> previous) {
        try {
            persist();
        } catch (IOException exception) {
            locations.clear();
            locations.putAll(previous);
            throw new IllegalStateException("Could not save named locations to " + file, exception);
        }
    }

    private void persist() throws IOException {
        YamlConfiguration config = new YamlConfiguration();
        List<Map<String, Object>> entries = new ArrayList<>();
        for (NamedLocation location : getLocations()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", location.id());
            entry.put("world", location.world());
            entry.put("x", location.x());
            entry.put("y", location.y());
            entry.put("z", location.z());
            entry.put("yaw", location.yaw());
            entry.put("pitch", location.pitch());
            if (!location.description().isBlank()) {
                entry.put("description", location.description());
            }
            if (!location.updatedBy().isBlank()) {
                entry.put("updatedBy", location.updatedBy());
            }
            if (location.updatedAt() > 0) {
                entry.put("updatedAt", location.updatedAt());
            }
            entries.add(entry);
        }
        config.set("locations", entries);

        File parent = file.getAbsoluteFile().getParentFile();
        Files.createDirectories(parent.toPath());
        java.nio.file.Path temporary = Files.createTempFile(parent.toPath(), file.getName() + ".", ".tmp");
        try {
            Files.writeString(temporary, config.saveToString(), StandardCharsets.UTF_8);
            try {
                Files.move(temporary, file.toPath(), StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static String requiredString(Map<?, ?> entry, String key, String path) {
        String value = optionalString(entry, key);
        if (value.isBlank()) {
            throw new IllegalArgumentException(path + " is missing '" + key + "'.");
        }
        return value;
    }

    private static String optionalString(Map<?, ?> entry, String key) {
        Object value = entry.get(key);
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static double requiredDouble(Map<?, ?> entry, String key, String path) {
        Object value = entry.get(key);
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value != null) {
            try {
                return Double.parseDouble(String.valueOf(value));
            } catch (NumberFormatException ignored) {
                // Fall through to the author-facing error below.
            }
        }
        throw new IllegalArgumentException(path + " has an invalid or missing '" + key + "'.");
    }

    private static float optionalFloat(Map<?, ?> entry, String key) {
        Object value = entry.get(key);
        if (value instanceof Number number) {
            return number.floatValue();
        }
        if (value == null || String.valueOf(value).isBlank()) {
            return 0;
        }
        try {
            return Float.parseFloat(String.valueOf(value));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid '" + key + "' value: " + value);
        }
    }

    private static long optionalLong(Map<?, ?> entry, String key) {
        Object value = entry.get(key);
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value == null || String.valueOf(value).isBlank()) {
            return 0;
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid '" + key + "' value: " + value);
        }
    }
}
