package de.erethon.hermes;

import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WikiArticlesTest {

    private static final String WORLD = "# The World\n\nTalk to the [factions](wiki:Factions).\n\n- One: \"two\"\n  - Three # four";

    private static WikiArticles.Article article(String en, String de) {
        return new WikiArticles.Article("", false, Map.of("en", en, "de", de));
    }

    @TempDir
    Path folder;

    @Test
    void documentKeepsTheMarkdown() throws InvalidConfigurationException {
        var article = new WikiArticles.Article("lore", true, Map.of("en", WORLD, "de", "# Die Welt\n\n  Eingerückt\n\nÄÖÜ 🗡"));
        assertEquals(article, WikiArticles.fromYaml(WikiArticles.toYaml(article)));
    }

    /** The web editor has the same check in wiki.test.ts. */
    @Test
    void documentHasTheFormThatTheEditorWrites() {
        assertEquals("parent: \"lore\"\nfirst: true\nen: |2+\n  # A\n\n  b\nde: \"\"\n",
                WikiArticles.toYaml(new WikiArticles.Article("lore", true, Map.of("en", "# A\n\nb", "de", ""))));
    }

    @Test
    void everyLanguageHasItsOwnFile() throws IOException {
        WikiArticles wiki = new WikiArticles(folder);
        wiki.write("world", article(WORLD + "\r\n\r\n", ""));
        assertEquals(WORLD + "\n", Files.readString(folder.resolve("en/world.md")).replace("\r\n", "\n"));
        assertFalse(Files.exists(folder.resolve("de/world.md")));

        wiki.write("world", article("", "# Die Welt"));
        assertFalse(Files.exists(folder.resolve("en/world.md")));
        assertEquals(Set.of("world"), wiki.ids());
        assertEquals("de=Die Welt", WikiArticles.name(wiki.read("world")));
    }

    @Test
    void findsLinks() throws IOException {
        WikiArticles wiki = new WikiArticles(folder);
        wiki.write("world", article(WORLD, ""));
        wiki.write("factions", new WikiArticles.Article("world", false, Map.of("en", "# Factions")));
        assertEquals(List.of("world"), wiki.linkingTo("factions"));
        assertEquals(List.of("factions"), wiki.linkingTo("world"));
        assertEquals(List.of(), wiki.linkingTo("skills"));
        assertEquals("---\nparent: world\n---\n# Factions\n", Files.readString(folder.resolve("en/factions.md")));
    }

    @Test
    void checksArticles() {
        assertEquals(List.of(), WikiArticles.problems("roads", article("# Roads\n\nLong.", "")));
        assertEquals(1, WikiArticles.problems("roads", article("", "")).size());
        assertEquals(1, WikiArticles.problems("roads", article("No title", "")).size());
        assertEquals(1, WikiArticles.problems("roads", new WikiArticles.Article("Roads", false, Map.of("en", "# Roads"))).size());
        assertTrue(WikiArticles.warnings("world", article(WORLD, "# Die Welt"), Set.of("factions")).isEmpty());
        assertEquals(1, WikiArticles.warnings("world", article(WORLD, "# Die Welt"), Set.of()).size());
        assertEquals(1, WikiArticles.warnings("world", new WikiArticles.Article("lore", false, Map.of("en", "# World")), Set.of()).size());
    }

    @Test
    void refusesOtherPaths() {
        assertEquals("old_roads", WikiArticles.id("old_roads.yml"));
        assertThrows(IllegalArgumentException.class, () -> WikiArticles.id("../en/world.yml"));
        assertThrows(IllegalArgumentException.class, () -> WikiArticles.id("lore/roads.yml"));
    }
}
