package de.erethon.hermes;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HermesDraftsTest {

    private static final String FILE = "Lv1/Wolves.yml";

    @TempDir
    Path folder;
    private HermesDrafts drafts;

    @BeforeEach
    void setUp() {
        drafts = new HermesDrafts(folder.resolve("web-drafts"));
    }

    @Test
    void remembersAuthorAndBase() throws IOException {
        assertNull(save("a: 1", "Anna", HermesDrafts.MISSING));
        HermesDrafts.Draft draft = drafts.read("events", FILE);
        assertEquals("Anna", draft.author());
        assertEquals("base", draft.baseVersion());
        assertEquals(1, drafts.list().size());
    }

    @Test
    void doesNotReplaceADraftNobodyHasSeen() throws IOException {
        save("a: 1", "Anna", HermesDrafts.MISSING);
        HermesDrafts.Draft conflict = save("a: 2", "Ben", HermesDrafts.MISSING);
        assertNotNull(conflict);
        assertEquals("Anna", conflict.author());
        assertEquals("a: 1", drafts.read("events", FILE).yaml());

        assertNull(save("a: 2", "Ben", conflict.version()));
        assertEquals("Ben", drafts.read("events", FILE).author());
    }

    @Test
    void savingTheSameTextIsNoConflict() throws IOException {
        save("a: 1", "Anna", HermesDrafts.MISSING);
        assertNull(save("a: 1", "Ben", HermesDrafts.MISSING));
    }

    @Test
    void listsDraftsFromBeforeAuthorsWereRecorded() throws IOException {
        Path old = folder.resolve("web-drafts/quests/Old.yml");
        Files.createDirectories(old.getParent());
        Files.writeString(old, "stages: {}");
        HermesDrafts.Draft draft = drafts.list().getFirst();
        assertEquals("Old.yml", draft.path());
        assertEquals("", draft.author());
        assertNull(draft.baseVersion());
    }

    @Test
    void movingAndDeletingKeepsNothingBehind() throws IOException {
        save("a: 1", "Anna", HermesDrafts.MISSING);
        drafts.move("events", FILE, "Lv2/Wolves.yml", "Lv2/Wolves.yml");
        assertNull(drafts.read("events", FILE));
        assertEquals("Anna", drafts.read("events", "Lv2/Wolves.yml").author());
        assertTrue(drafts.delete("events", "Lv2/Wolves.yml"));
        assertTrue(drafts.list().isEmpty());
    }

    @Test
    void staysInTheDraftFolder() {
        assertThrows(IllegalArgumentException.class, () -> drafts.file("events", "../../config.yml"));
    }

    private HermesDrafts.Draft save(String yaml, String author, String known) throws IOException {
        return drafts.save("events", FILE, FILE, yaml, author, "base", known);
    }
}
