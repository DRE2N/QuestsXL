package de.erethon.hermes;

import de.erethon.hermes.MapUpdateStore.State;
import de.erethon.hermes.MapUpdateStore.Update;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapUpdateInstallerTest {

    private static final String REGION = "region/r.0.0.mca", CONTENT = "Aether/spawners/rats.yml", OUT = "world/dimensions/minecraft/overworld/";

    @TempDir
    private Path folder;
    private Path world, plugins;
    private MapUpdateStore store;
    private boolean broken;

    @BeforeEach
    void setUp() throws IOException {
        world = folder.resolve("world");
        plugins = folder.resolve("plugins");
        store = new MapUpdateStore(folder.resolve("updates"));
        write(world.resolve(REGION), "old");
        write(plugins.resolve(CONTENT), "y: 1");
        MapUpdateStore.Origin origin = new MapUpdateStore.Origin();
        origin.map = "one.world";
        store.save(origin);
    }

    private static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private Update update(State state) throws IOException {
        Update update = new Update();
        update.id = "a";
        update.state = state;
        update.regions = List.of("7");
        update.names = List.of("Jorin");
        update.oldMap = "one.world";
        update.newMap = "two.world";
        update.createdAt = "2026-01-01T00:00:00Z";
        store.save(update);
        return update;
    }

    private void restart() throws IOException {
        new MapUpdateInstaller(store, world, plugins, new MapUpdateInstaller.Merger() {
            @Override
            public void merge(Update update, Path out) throws IOException {
                if (broken) throw new IOException("no");
                write(out.resolve(OUT + REGION), "new");
                write(out.resolve(OUT + "poi/r.0.0.mca"), "added");
                write(out.resolve("content/" + CONTENT), "y: 9");
                write(out.resolve("chunks.txt"), "0,0");
            }

            @Override
            public void restore(Update update, Path backup, Path chunks, Path out) throws IOException {
                assertTrue(Files.exists(chunks));
                write(out.resolve(OUT + REGION), Files.readString(backup.resolve("dimensions/minecraft/overworld").resolve(REGION)));
            }
        }, Logger.getAnonymousLogger()).run();
    }

    private void assertWorld(String region, String content) throws IOException {
        assertEquals(region, Files.readString(world.resolve(REGION)));
        assertEquals(content, Files.readString(plugins.resolve(CONTENT)));
    }

    @Test
    void appliesAndUndoes() throws IOException {
        update(State.SCHEDULED);
        restart();
        assertWorld("new", "y: 9");
        assertEquals("added", Files.readString(world.resolve("poi/r.0.0.mca")));
        assertEquals(State.APPLIED, store.update("a").state);
        assertEquals(List.of(CONTENT), store.update("a").content);
        assertEquals("two.world", store.originOf(List.of("7")));
        restart();
        assertWorld("new", "y: 9");

        Update applied = store.update("a");
        applied.state = State.UNDO_SCHEDULED;
        store.save(applied);
        restart();
        assertWorld("old", "y: 1");
        assertEquals(State.UNDONE, store.update("a").state);
        assertEquals("one.world", store.originOf(List.of("7")));
        assertEquals("one.world", store.origin().ofOutside());
    }

    @Test
    void onlyTheFirstUpdateChangesTheOutside() throws IOException {
        update(State.SCHEDULED);
        restart();
        assertEquals("one.world", store.update("a").outsideMap);
        assertEquals("two.world", store.origin().ofOutside());
        Update second = update(State.SCHEDULED);
        second.id = "b";
        second.regions = List.of("8");
        store.save(second);
        store.deleteUpdate("a");
        restart();
        assertEquals(State.APPLIED, store.update("b").state);
        assertNull(store.update("b").outsideMap);
        assertEquals("two.world", store.originOf(List.of()));
    }

    @Test
    void undoKeepsContentThatSomebodyChangedSince() throws IOException {
        update(State.SCHEDULED);
        restart();
        write(plugins.resolve(CONTENT), "y: 12");
        update(State.UNDO_SCHEDULED);
        restart();
        assertWorld("old", "y: 12");
        assertTrue(store.update("a").message.contains(CONTENT));
    }

    @Test
    void failureLeavesTheWorldAlone() throws IOException {
        update(State.SCHEDULED);
        broken = true;
        restart();
        assertWorld("old", "y: 1");
        assertEquals(State.READY, store.update("a").state);
        assertFalse(store.update("a").message.isEmpty());
    }

    @Test
    void bringsTheWorldBackAfterACrash() throws IOException {
        update(State.SCHEDULED);
        restart();
        // As if the server had stopped before the update was finished
        Update update = store.update("a");
        update.state = State.APPLYING;
        update.replacing = true;
        store.save(update);
        restart();
        assertWorld("old", "y: 1");
        assertFalse(Files.exists(world.resolve("poi/r.0.0.mca")));
        assertEquals(State.READY, store.update("a").state);
    }

    @Test
    void refusesRegionsWithDifferentMaps() throws IOException {
        update(State.SCHEDULED);
        restart();
        assertThrows(IllegalArgumentException.class, () -> store.originOf(List.of("7", "8")));
    }

    @Test
    void refusesPathsInNames() {
        assertThrows(IllegalArgumentException.class, () -> store.map("../a.world"));
        assertThrows(IllegalArgumentException.class, () -> store.folder(".."));
    }

    @Test
    void readsRegions() {
        MapUpdates.Region region = MapUpdates.region("7", List.of("name: 'Jorin'", "chunks:", "- 4,2", "- 1,2", "- 2,2", "- -1,3", "type: x"));
        assertEquals("Jorin", region.name());
        assertEquals(4, region.chunks());
        assertArrayEquals(new int[] {2, 1, 2, 4, 4}, region.rows().get(0));
        assertArrayEquals(new int[] {3, -1, -1}, region.rows().get(1));
    }
}
