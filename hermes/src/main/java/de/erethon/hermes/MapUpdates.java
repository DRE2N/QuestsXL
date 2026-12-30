package de.erethon.hermes;

import de.erethon.hermes.MapUpdateStore.State;
import de.erethon.hermes.MapUpdateStore.Update;
import de.erethon.hermes.MapUpdateStore.Zone;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Brings new versions of the WorldPainter map into regions of the world, without losing what was built there. */
final class MapUpdates {

    /** A region of Factions. Each row is a Z, followed by the first and last X of every run of chunks. */
    record Region(String id, String name, int chunks, List<int[]> rows) {
    }

    /** One update with more chunks would need more memory than the merge has. */
    private static final int MOST_CHUNKS = 6000;
    /** Large changes outside of the regions take about an hour to export. */
    private static final int MINUTES = 180;
    private static final int MANY_TILES = 1000;
    private static final int LOAD_MINUTES = 15;
    /** The server writes chunks in the background after a save. */
    private static final long SAVE_MILLIS = 3000;
    private static final int SAVE_TIMEOUT_MINUTES = 10;
    private static final int STOP_TIMEOUT_SECONDS = 60;

    private final Hermes plugin;
    private final MapUpdateStore store;
    private final Penelope penelope;
    private final Path plugins, dimension;
    private final String world;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> Thread.ofPlatform().daemon().name("Hermes map updates").unstarted(task));

    MapUpdates(Hermes plugin) {
        this.plugin = plugin;
        FileConfiguration config = plugin.getConfig();
        plugins = plugin.getDataFolder().toPath().toAbsolutePath().normalize().getParent();
        store = new MapUpdateStore(plugin.getDataFolder().toPath().resolve("map-updates"));
        penelope = new Penelope(plugins, Path.of(""), config);
        world = config.getString("mapUpdates.world", "Erethon");
        Path folder = Bukkit.getWorldContainer().toPath().toAbsolutePath().normalize().resolve(world), nested = folder.resolve("dimensions/minecraft/overworld");
        dimension = Files.isDirectory(nested.resolve("region")) ? nested : folder;
    }

    /** Has to run before the server loads the world. */
    void install() {
        try {
            new MapUpdateInstaller(store, dimension, plugins, new MapUpdateInstaller.Merger() {
                @Override
                public void merge(Update update, Path out) throws IOException, InterruptedException {
                    penelope.run(penelope.merge(store, update, dimension, plugins, out, false), Runtime.getRuntime().availableProcessors(), LOAD_MINUTES, plugin.getLogger()::fine);
                }

                @Override
                public void restore(Update update, Path backup, Path chunks, Path out) throws IOException, InterruptedException {
                    penelope.run(List.of("restore", "--backup", backup.toString(), "--world", dimension.toString(), "--chunks", chunks.toString(), "--out", out.toString()),
                            Runtime.getRuntime().availableProcessors(), LOAD_MINUTES, plugin.getLogger()::fine);
                }
            }, plugin.getLogger()).run();
        } catch (IOException | RuntimeException e) {
            // The server has to start in any case
            plugin.getLogger().log(Level.SEVERE, "Could not look for map updates", e);
        }
    }

    /** Lets Git know about the content that moved. */
    void exportContent() {
        try {
            HermesContentService content = new HermesContentService(plugin);
            for (Update update : store.updates()) {
                if (update.content == null || update.content.isEmpty()) continue;
                for (String file : update.content) {
                    HermesContentService.ContentFile found = content.contentFile(plugins.resolve(file));
                    if (found != null) plugin.getGitExportService().markDirty(found.type(), found.itemPath(), found.live(), false);
                }
                update.content = List.of();
                store.save(update);
            }
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Could not export the content that moved with the map", e);
        }
    }

    void close() {
        penelope.stop();
        worker.shutdownNow();
    }

    // ---- Overview

    Map<String, Object> status() throws IOException {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("installed", penelope.isInstalled());
        status.put("maps", store.maps());
        MapUpdateStore.Origin origin = store.origin();
        status.put("origin", origin.map == null ? "" : origin.map);
        status.put("outside", origin.map == null ? "" : origin.ofOutside());
        status.put("originByRegion", origin.byRegion);
        status.put("updates", store.updates().stream().map(MapUpdates::describe).toList());
        return status;
    }

    private static Map<String, Object> describe(Update update) {
        Map<String, Object> described = new LinkedHashMap<>();
        described.put("id", update.id);
        described.put("state", update.state.name());
        described.put("message", update.message);
        described.put("regions", update.regions);
        described.put("names", update.names);
        described.put("oldMap", update.oldMap);
        described.put("newMap", update.newMap);
        described.put("outsideMap", update.outsideMap == null ? "" : update.outsideMap);
        described.put("zones", update.zones);
        described.put("author", update.author);
        described.put("createdAt", update.createdAt);
        described.put("scheduledBy", update.scheduledBy == null ? "" : update.scheduledBy);
        described.put("appliedAt", update.appliedAt == null ? "" : update.appliedAt);
        return described;
    }

    List<Region> regions() throws IOException {
        Path folder = plugins.resolve("Factions/regions");
        if (!Files.isDirectory(folder)) return List.of();
        List<Region> regions = new ArrayList<>();
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".yml")).toList()) {
                Region region = region(file.getFileName().toString().replace(".yml", ""), Files.readAllLines(file));
                if (region.chunks() > 0) regions.add(region);
            }
        }
        regions.sort(Comparator.comparing(Region::name, String.CASE_INSENSITIVE_ORDER));
        return regions;
    }

    static Region region(String id, List<String> lines) {
        String name = id;
        TreeMap<Integer, TreeSet<Integer>> chunks = new TreeMap<>();
        int count = 0;
        boolean inChunks = false;
        for (String line : lines) {
            if (line.startsWith("name:")) name = line.substring(5).strip().replaceAll("^['\"]|['\"]$", "");
            if (inChunks && line.strip().startsWith("- ")) {
                String[] chunk = line.strip().substring(2).replaceAll("['\"]", "").split(",");
                if (chunks.computeIfAbsent(Integer.parseInt(chunk[1].strip()), _ -> new TreeSet<>()).add(Integer.parseInt(chunk[0].strip()))) count++;
            } else {
                inChunks = line.startsWith("chunks:");
            }
        }
        List<int[]> rows = new ArrayList<>();
        chunks.forEach((z, row) -> {
            List<Integer> runs = new ArrayList<>(List.of(z));
            int last = Integer.MIN_VALUE;
            for (int x : row) {
                if (x != last + 1 || last == Integer.MIN_VALUE) {
                    if (last != Integer.MIN_VALUE) runs.add(last);
                    runs.add(x);
                }
                last = x;
            }
            runs.add(last);
            rows.add(runs.stream().mapToInt(Integer::intValue).toArray());
        });
        return new Region(id, name, count, rows);
    }

    // ---- Maps

    /** Takes one part of a map. @return how much of it has arrived */
    long upload(String name, long offset, long total, InputStream body, String player) throws IOException {
        Path map = store.map(name), part = map.resolveSibling(name + ".part");
        synchronized (this) {
            if (Files.exists(map)) throw new IllegalArgumentException("There is already a map called " + name + ". Rename the new one.");
            Files.createDirectories(map.getParent());
            long has = Files.exists(part) ? Files.size(part) : 0;
            // The browser goes on from here
            if (offset != 0 && offset != has) return has;
            try (OutputStream out = offset == 0 ? Files.newOutputStream(part) : Files.newOutputStream(part, StandardOpenOption.APPEND)) {
                body.transferTo(out);
            }
            has = Files.size(part);
            if (has < total) return has;
            try (InputStream in = Files.newInputStream(part)) {
                if (has > total || in.read() != 0x1F || in.read() != 0x8B) {
                    Files.delete(part);
                    throw new IllegalArgumentException("This is not a map of WorldPainter, or it was damaged on the way.");
                }
            }
            MapUpdateStore.replace(part, map);
            store.describe(name, player, Instant.now().toString());
            return has;
        }
    }

    void deleteMap(String name) throws IOException {
        store.deleteMap(name);
    }

    void setOrigin(String map) throws IOException {
        if (!Files.isRegularFile(store.map(map))) throw new IllegalArgumentException("There is no map called " + map + ".");
        MapUpdateStore.Origin origin = store.origin();
        origin.map = map;
        store.save(origin);
    }

    // ---- Previews

    /** @param id an update to calculate again, or empty for a new one */
    synchronized Map<String, Object> start(String id, List<String> wanted, String newMap, List<Zone> zones, String player) throws IOException {
        if (!penelope.isInstalled()) throw new IllegalArgumentException("Map updates are not installed on this server.");
        if (store.updates().stream().anyMatch(update -> update.state == State.RUNNING)) {
            throw new IllegalArgumentException("Another preview is still running. Wait until it is done.");
        }
        Update update;
        if (id.isEmpty()) {
            update = new Update();
            update.id = Long.toString(System.currentTimeMillis(), 36);
            update.createdAt = Instant.now().toString();
            update.regions = List.copyOf(new java.util.LinkedHashSet<>(wanted));
            update.newMap = newMap;
        } else {
            update = store.update(id);
            if (update.state != State.READY && update.state != State.FAILED) throw new IllegalArgumentException("This update can't change any more.");
        }
        List<Region> regions = regions().stream().filter(region -> update.regions.contains(region.id())).toList();
        boolean outside = !Objects.equals(store.origin().ofOutside(), update.newMap);
        if (regions.isEmpty() && !outside || regions.size() != update.regions.size()) throw new IllegalArgumentException("Choose at least one region.");
        int chunks = regions.stream().mapToInt(Region::chunks).sum();
        if (chunks > MOST_CHUNKS) {
            throw new IllegalArgumentException("These regions have " + chunks + " chunks, one update can have " + MOST_CHUNKS + ". Split them into several updates.");
        }
        if (!Files.isRegularFile(store.map(update.newMap))) throw new IllegalArgumentException("Choose the new map.");
        update.oldMap = store.originOf(update.regions);
        if (!Files.isRegularFile(store.map(update.oldMap))) throw new IllegalArgumentException("The map " + update.oldMap + " that the world was made from is missing.");
        if (update.oldMap.equals(update.newMap)) throw new IllegalArgumentException("These regions have the map " + update.newMap + " already.");
        update.names = regions.isEmpty() ? List.of("Outside of the regions") : regions.stream().map(Region::name).toList();
        update.outsideMap = outside ? store.origin().ofOutside() : null;
        update.zones = List.copyOf(zones);
        update.author = player;
        update.state = State.RUNNING;
        update.message = "Saving the world";
        store.save(update);
        worker.execute(() -> preview(update, regions));
        return describe(update);
    }

    private void preview(Update update, List<Region> regions) {
        Path folder = store.folder(update.id), copy = folder.resolve("copy"), out = folder.resolve("out");
        try {
            MapUpdateStore.delete(copy);
            MapUpdateStore.delete(out);
            CompletableFuture<Void> saved = new CompletableFuture<>();
            Bukkit.getScheduler().runTask(plugin, () -> {
                try {
                    World loaded = Bukkit.getWorld(world);
                    if (loaded != null) loaded.save();
                    saved.complete(null);
                } catch (Throwable e) {
                    saved.completeExceptionally(e);
                }
            });
            try {
                saved.get(SAVE_TIMEOUT_MINUTES, TimeUnit.MINUTES);
            } catch (ExecutionException e) {
                throw new IOException("The world could not be saved: " + e.getCause(), e.getCause());
            } catch (TimeoutException e) {
                throw new IOException("The server did not save the world within " + SAVE_TIMEOUT_MINUTES + " minutes.", e);
            }
            Thread.sleep(SAVE_MILLIS);
            for (int attempt = 1; ; attempt++) {
                copyWorld(regions, copy);
                try {
                    penelope.run(penelope.merge(store, update, copy, plugins, out, true), Math.max(2, Runtime.getRuntime().availableProcessors() / 2), MINUTES, line -> progress(update, line));
                    break;
                } catch (Penelope.Failed e) {
                    // The server may have written to a file while it was copied
                    if (attempt == 2 || !e.getMessage().contains("damaged")) throw e;
                    MapUpdateStore.delete(copy);
                    MapUpdateStore.delete(out);
                }
            }
            // Only the pictures and the numbers are needed. The merge runs again when the update is applied
            MapUpdateStore.delete(out.resolve("world"));
            MapUpdateStore.delete(out.resolve("content"));
            finish(update, State.READY, "");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException e) {
            if (worker.isShutdown()) return;
            plugin.getLogger().log(Level.WARNING, "The preview of a map update failed", e);
            finish(update, State.FAILED, e.getMessage() == null ? e.toString() : e.getMessage());
        } finally {
            try {
                MapUpdateStore.delete(copy);
            } catch (IOException e) {
                plugin.getLogger().warning("Could not delete " + copy + ": " + e.getMessage());
            }
        }
    }

    private void progress(Update update, String line) {
        Matcher tiles = Pattern.compile("Exporting (\\d+) tiles .* 1 time").matcher(line);
        String message = tiles.matches() && Integer.parseInt(tiles.group(1)) > MANY_TILES ? "Reading " + tiles.group(1) + " tiles of the new map. This can take an hour, but only once"
                : line.startsWith("Exporting") ? "Reading the maps. This takes a few minutes the first time"
                : line.startsWith("Asking") || line.startsWith("Comparing") ? "Comparing the maps with the world" : "";
        if (!message.isEmpty()) finish(update, State.RUNNING, message);
    }

    private void finish(Update update, State state, String message) {
        synchronized (this) {
            update.state = state;
            update.message = message;
            try {
                // It may have been deleted in the meantime
                if (Files.isDirectory(store.folder(update.id))) store.save(update);
            } catch (IOException e) {
                plugin.getLogger().log(Level.WARNING, "Could not save a map update", e);
            }
        }
    }

    /** The server goes on writing, so the merge works on a copy. */
    private void copyWorld(List<Region> regions, Path copy) throws IOException {
        Set<String> files = new HashSet<>();
        for (Region region : regions) {
            for (int[] row : region.rows()) {
                for (int run = 1; run < row.length; run += 2) {
                    for (int x = row[run] - 1 >> 5; x <= row[run + 1] + 1 >> 5; x++) {
                        for (int z = row[0] - 1 >> 5; z <= row[0] + 1 >> 5; z++) files.add("r." + x + "." + z + ".mca");
                    }
                }
            }
        }
        for (String kind : List.of("region", "entities", "poi")) {
            Path from = dimension.resolve(kind), to = copy.resolve(kind);
            Files.createDirectories(to);
            if (!Files.isDirectory(from)) continue;
            for (String file : files) {
                if (Files.isRegularFile(from.resolve(file))) Files.copy(from.resolve(file), to.resolve(file), StandardCopyOption.REPLACE_EXISTING);
            }
            try (Stream<Path> large = Files.list(from)) {
                for (Path file : large.filter(path -> path.toString().endsWith(".mcc")).toList()) Files.copy(file, to.resolve(file.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    Path result(String id) throws IOException {
        return existing(store.update(id), "result.json");
    }

    Path picture(String id, String name) throws IOException {
        if (!Set.of("before", "after", "changes").contains(name)) throw new IllegalArgumentException("There is no such picture.");
        return existing(store.update(id), name + ".png");
    }

    private Path existing(Update update, String name) {
        Path file = store.folder(update.id).resolve("out").resolve(name);
        if (!Files.isRegularFile(file)) throw new IllegalArgumentException("This update has no preview.");
        return file;
    }

    // ---- Changes

    synchronized void schedule(String id, boolean wanted, String player) throws IOException {
        Update update = store.update(id);
        if (update.state != (wanted ? State.READY : State.SCHEDULED)) throw new IllegalArgumentException("This update was changed in the meantime.");
        if (wanted) {
            if (!store.originOf(update.regions).equals(update.oldMap)) throw new IllegalArgumentException("Another update changed these regions since. Start a new preview.");
            // If another update brought the same map there since, this one leaves it out
            String outside = store.origin().ofOutside();
            if (update.outsideMap != null && !update.outsideMap.equals(outside) && !update.newMap.equals(outside)) {
                throw new IllegalArgumentException("Another update changed the area outside of the regions since. Start a new preview.");
            }
            for (Update other : store.updates()) {
                if (other.state == State.SCHEDULED && !other.newMap.equals(update.newMap)) {
                    throw new IllegalArgumentException("An update with another new map is already waiting for the restart.");
                }
                if (other.state == State.SCHEDULED && other.regions.stream().anyMatch(update.regions::contains)) {
                    throw new IllegalArgumentException("Another update of these regions is already waiting for the restart.");
                }
            }
        }
        update.state = wanted ? State.SCHEDULED : State.READY;
        update.scheduledBy = wanted ? player : null;
        update.message = "";
        store.save(update);
    }

    synchronized void scheduleUndo(String id, boolean wanted, String player) throws IOException {
        Update update = store.update(id);
        if (update.state != (wanted ? State.APPLIED : State.UNDO_SCHEDULED)) throw new IllegalArgumentException("This update was changed in the meantime.");
        if (wanted) {
            for (Update other : store.updates()) {
                if (other != update && other.appliedAt != null && other.state != State.UNDONE && other.appliedAt.compareTo(update.appliedAt) > 0
                        && (other.regions.stream().anyMatch(update.regions::contains) || other.outsideMap != null && update.outsideMap != null)) {
                    throw new IllegalArgumentException("A later update changed the same area again. Undo that one first.");
                }
            }
        }
        update.state = wanted ? State.UNDO_SCHEDULED : State.APPLIED;
        update.scheduledBy = wanted ? player : null;
        update.message = "";
        store.save(update);
    }

    /** Also stops a preview that is running. */
    void delete(String id) throws IOException {
        Update update;
        synchronized (this) {
            update = store.update(id);
            if (update.state != State.RUNNING && update.state != State.READY && update.state != State.FAILED && update.state != State.UNDONE) {
                throw new IllegalArgumentException("Only updates that are not in the world can be deleted.");
            }
        }
        if (update.state == State.RUNNING) {
            penelope.stop();
            // The preview cleans up after itself first
            try {
                CompletableFuture.runAsync(() -> { }, worker).get(STOP_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while the preview was stopping.", e);
            } catch (ExecutionException | TimeoutException e) {
                throw new IllegalArgumentException("The preview is still stopping. Try again in a moment.");
            }
        }
        store.deleteUpdate(id);
        // They are large, and no other update may need them
        synchronized (this) {
            if (update.outsideMap != null && store.updates().stream().noneMatch(other -> update.outsideMap.equals(other.outsideMap) && update.newMap.equals(other.newMap)
                    && other.state != State.APPLIED && other.state != State.UNDONE)) {
                MapUpdateStore.delete(store.outside(update.outsideMap, update.newMap));
            }
        }
    }
}
