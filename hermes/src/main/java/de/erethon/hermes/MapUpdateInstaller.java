package de.erethon.hermes;

import de.erethon.hermes.MapUpdateStore.State;
import de.erethon.hermes.MapUpdateStore.Update;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * Puts scheduled updates into the world while the server starts, before it opens any region file.
 * <p>
 * Either everything of an update arrives or nothing: the files are saved before the first one is replaced, and come back if anything goes wrong.
 */
final class MapUpdateInstaller {

    /** Creates the files that change in a folder. They lie in "world" like in the folder of a world, and in "content" like in the plugins folder. */
    interface Merger {
        void merge(Update update, Path out) throws IOException, InterruptedException;

        /** Brings back the chunks that the update changed. */
        void restore(Update update, Path backup, Path chunks, Path out) throws IOException, InterruptedException;
    }

    /** Some files were replaced and could not be put back. */
    private static final class HalfReplaced extends IOException {
        HalfReplaced(Throwable cause) {
            super("The world could not be put back as it was", cause);
        }
    }

    private static final List<String> KINDS = List.of("region", "entities", "poi");
    private static final String DIMENSION = "world/dimensions/minecraft/overworld";

    private final MapUpdateStore store;
    private final Path dimension, plugins;
    private final Merger merger;
    private final Logger logger;

    /** @param dimension the folder with the region files of the overworld */
    MapUpdateInstaller(MapUpdateStore store, Path dimension, Path plugins, Merger merger, Logger logger) {
        this.store = store;
        this.dimension = dimension;
        this.plugins = plugins;
        this.merger = merger;
        this.logger = logger;
    }

    void run() throws IOException {
        List<Update> updates = store.updates().reversed();
        for (Update update : updates) {
            switch (update.state) {
                case RUNNING -> fail(update, State.FAILED, "The server restarted during the preview. Start it again.");
                case APPLYING, UNDOING -> interrupted(update);
                default -> {
                }
            }
        }
        for (Update update : updates) {
            if (update.state == State.SCHEDULED) apply(update);
            else if (update.state == State.UNDO_SCHEDULED) undo(update);
        }
    }

    private void interrupted(Update update) throws IOException {
        boolean undoing = update.state == State.UNDOING;
        if (update.replacing) putBack(update, undoing ? "undo-backup" : "backup");
        fail(update, undoing ? State.APPLIED : State.READY, "The server stopped while this was running. The world is as before, so you can try again.");
    }

    private void apply(Update update) throws IOException {
        logger.info("Updating the map of " + String.join(", ", update.names) + ". The start takes a little longer.");
        Path folder = store.folder(update.id), out = folder.resolve("apply");
        String outside = store.origin().ofOutside();
        update.outsideMap = update.newMap.equals(outside) ? null : outside;
        begin(update, State.APPLYING);
        try {
            MapUpdateStore.delete(out);
            merger.merge(update, out);
            List<String> content = files(out.resolve("content"));
            Files.move(out.resolve("chunks.txt"), folder.resolve("chunks.txt"), StandardCopyOption.REPLACE_EXISTING);
            install(update, out, "backup");
            update.content = content;
            update.state = State.APPLIED;
            update.appliedAt = Instant.now().toString();
            update.message = "";
            MapUpdateStore.Origin origin = store.origin();
            update.regions.forEach(region -> origin.byRegion.put(region, update.newMap));
            if (update.outsideMap != null) origin.outside = update.newMap;
            store.save(update);
            store.save(origin);
            logger.info("The map of " + String.join(", ", update.names) + " is up to date.");
        } catch (HalfReplaced e) {
            halfReplaced(update);
            throw e;
        } catch (IOException | InterruptedException | RuntimeException e) {
            logger.log(Level.WARNING, "The map update was not applied, the world is as before", e);
            fail(update, State.READY, "This could not be applied, the world is as before. " + e.getMessage());
            return;
        }
        // The world has them now, and they are large
        clean(out);
        clean(folder.resolve("work"));
        if (update.outsideMap != null) clean(store.outside(update.outsideMap, update.newMap));
    }

    private void undo(Update update) throws IOException {
        logger.info("Undoing the map update of " + String.join(", ", update.names));
        Path folder = store.folder(update.id), out = folder.resolve("undo"), backup = folder.resolve("backup");
        begin(update, State.UNDOING);
        try {
            MapUpdateStore.delete(out);
            merger.restore(update, backup.resolve("world"), folder.resolve("chunks.txt"), out);
            List<String> kept = new ArrayList<>(), content = new ArrayList<>();
            for (String file : files(backup.resolve("content"))) {
                // Somebody may have worked on the file since
                Path applied = folder.resolve("applied").resolve(file), live = plugins.resolve(file);
                if (Files.isRegularFile(live) && Files.isRegularFile(applied) && Files.mismatch(applied, live) < 0) {
                    copy(backup.resolve("content").resolve(file), out.resolve("content").resolve(file));
                    content.add(file);
                } else {
                    kept.add(file);
                }
            }
            install(update, out, "undo-backup");
            update.content = content;
            update.state = State.UNDONE;
            update.message = kept.isEmpty() ? "" : "These files were changed since the update and kept their new heights: " + String.join(", ", kept);
            MapUpdateStore.Origin origin = store.origin();
            update.regions.forEach(region -> origin.byRegion.put(region, update.oldMap));
            if (update.outsideMap != null) origin.outside = update.outsideMap;
            store.save(update);
            store.save(origin);
        } catch (HalfReplaced e) {
            halfReplaced(update);
            throw e;
        } catch (IOException | InterruptedException | RuntimeException e) {
            logger.log(Level.WARNING, "The map update was not undone", e);
            fail(update, State.APPLIED, "This could not be undone. " + e.getMessage());
            return;
        }
        clean(out);
    }

    private void clean(Path folder) {
        try {
            MapUpdateStore.delete(folder);
        } catch (IOException e) {
            logger.warning("Could not delete " + folder + ": " + e.getMessage());
        }
    }

    private void begin(Update update, State state) throws IOException {
        update.state = state;
        update.message = "";
        update.replacing = false;
        store.save(update);
    }

    private void fail(Update update, State state, String message) throws IOException {
        update.state = state;
        update.message = message;
        update.replacing = false;
        store.save(update);
    }

    /**
     * The update stays as it is: like after a stop in the middle, the next start puts the saved files back, and until
     * then nothing else can be done with it. No other update goes on top of such a world either.
     */
    private void halfReplaced(Update update) throws IOException {
        logger.severe("The map update of " + String.join(", ", update.names) + " failed and the world could not be put back as it was. "
                + "Parts of it may be replaced and parts not. The next start tries again.");
        update.message = "This failed, and the world could not be put back as it was. Parts of it may be replaced and parts not. Restart the server, it tries again then.";
        store.save(update);
    }

    /** Replaces files of the world and the plugins, after saving them. */
    private void install(Update update, Path out, String backupName) throws IOException {
        Path folder = store.folder(update.id), backup = folder.resolve(backupName);
        MapUpdateStore.delete(backup);
        List<String> added = new ArrayList<>();
        List<Path[]> files = new ArrayList<>();
        for (String kind : KINDS) {
            for (String file : files(out.resolve(DIMENSION).resolve(kind))) {
                files.add(new Path[] {out.resolve(DIMENSION).resolve(kind).resolve(file), dimension.resolve(kind).resolve(file), backup.resolve(DIMENSION).resolve(kind).resolve(file)});
            }
        }
        for (String file : files(out.resolve("content"))) {
            files.add(new Path[] {out.resolve("content").resolve(file), plugins.resolve(file), backup.resolve("content").resolve(file)});
        }
        for (Path[] file : files) {
            if (Files.exists(file[1])) copy(file[1], file[2]);
            else added.add(file[1].toString());
        }
        Files.createDirectories(backup);
        Files.write(backup.resolve("added.txt"), added, StandardCharsets.UTF_8);
        MapUpdateStore.delete(folder.resolve("applied"));
        for (String file : files(out.resolve("content"))) copy(out.resolve("content").resolve(file), folder.resolve("applied").resolve(file));

        update.replacing = true;
        store.save(update);
        try {
            for (Path[] file : files) put(file[0], file[1]);
        } catch (IOException | RuntimeException e) {
            try {
                putBack(update, backupName);
            } catch (IOException | RuntimeException again) {
                e.addSuppressed(again);
                throw new HalfReplaced(e);
            }
            throw e;
        }
        update.replacing = false;
    }

    private void putBack(Update update, String backupName) throws IOException {
        Path backup = store.folder(update.id).resolve(backupName);
        for (String file : Files.readAllLines(backup.resolve("added.txt"), StandardCharsets.UTF_8)) Files.deleteIfExists(Path.of(file));
        for (String kind : KINDS) {
            Path saved = backup.resolve(DIMENSION).resolve(kind);
            for (String file : files(saved)) put(saved.resolve(file), dimension.resolve(kind).resolve(file));
        }
        for (String file : files(backup.resolve("content"))) put(backup.resolve("content").resolve(file), plugins.resolve(file));
    }

    /** A file is either the old or the new one, even if the server stops here. */
    private static void put(Path from, Path to) throws IOException {
        Files.createDirectories(to.getParent());
        Path part = to.resolveSibling(to.getFileName() + ".part");
        Files.copy(from, part, StandardCopyOption.REPLACE_EXISTING);
        MapUpdateStore.replace(part, to);
    }

    private static void copy(Path from, Path to) throws IOException {
        Files.createDirectories(to.getParent());
        Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
    }

    /** @return all files below a folder, relative to it */
    private static List<String> files(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile).map(file -> folder.relativize(file).toString().replace('\\', '/')).sorted().toList();
        }
    }
}
