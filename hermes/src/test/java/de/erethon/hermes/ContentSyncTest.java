package de.erethon.hermes;

import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContentSyncTest {

    @TempDir
    Path folder;
    private Path repo, live;
    private Git git;
    private String lastPull;
    private final ContentSync sync = new ContentSync("hermes@example.com");

    @BeforeEach
    void setUp() throws Exception {
        live = Files.createDirectories(folder.resolve("live"));
        repo = Files.createDirectories(folder.resolve("repo"));
        Files.createDirectories(repo.resolve("mobs"));
        git = Git.init().setDirectory(repo.toFile()).call();
        for (String name : List.of("same", "outdated", "removed", "edited", "both")) {
            Files.writeString(repo.resolve("mobs/" + name + ".yml"), name + "\n");
            Files.writeString(live.resolve(name + ".yml"), name + "\r\n");
        }
        commit();
        lastPull = git.getRepository().resolve("HEAD").name();
        Files.writeString(repo.resolve("mobs/outdated.yml"), "newer in git");
        Files.writeString(repo.resolve("mobs/both.yml"), "newer in git");
        Files.writeString(repo.resolve("mobs/added.yml"), "added in git");
        Files.delete(repo.resolve("mobs/removed.yml"));
        commit();
        Files.writeString(live.resolve("edited.yml"), "edited on the server");
        Files.writeString(live.resolve("both.yml"), "edited on the server");
        Files.writeString(live.resolve("new.yml"), "new on the server");
        Files.createDirectories(live.resolve("empty"));
    }

    @Test
    void pullKeepsWhatGitNeverHad() throws Exception {
        List<ContentSync.Difference> differences = compare(false);
        assertEquals(Set.of("mobs/edited.yml", "mobs/both.yml", "mobs/new.yml"),
                differences.stream().filter(ContentSync.Difference::unsaved).map(ContentSync.Difference::path).collect(Collectors.toSet()));
        assertTrue(differences.stream().filter(file -> file.path().equals("mobs/both.yml")).allMatch(ContentSync.Difference::changedInGit));
        assertFalse(differences.stream().filter(file -> file.path().equals("mobs/edited.yml")).anyMatch(ContentSync.Difference::changedInGit));

        ContentSync.takeOver(differences.stream().filter(file -> file.isTakenOver(false)).toList(), folder.resolve("backup"));
        assertEquals("newer in git", read("outdated"));
        assertEquals("added in git", read("added"));
        assertEquals("edited on the server", read("edited"));
        assertEquals("edited on the server", read("both"));
        assertEquals("new on the server", read("new"));
        assertFalse(Files.exists(live.resolve("removed.yml")));
        assertTrue(Files.isDirectory(live.resolve("empty")));
    }

    @Test
    void undoBringsEverythingBack() throws Exception {
        Path backup = folder.resolve("backup");
        ContentSync.takeOver(compare(false).stream().filter(file -> file.isTakenOver(true)).toList(), backup);
        assertEquals("edited", read("edited").strip());
        assertFalse(Files.exists(live.resolve("new.yml")));
        Files.writeString(live.resolve("outdated.yml"), "edited after the pull");

        assertEquals(List.of("mobs/outdated.yml"), ContentSync.undo(backup, Set.of()));
        assertEquals("edited on the server", read("edited"));
        assertEquals("new on the server", read("new"));
        assertEquals("removed", read("removed").strip());
        assertEquals("edited after the pull", read("outdated"));
        assertFalse(Files.exists(live.resolve("added.yml")));
        assertFalse(ContentSync.canUndo(backup));
    }

    @Test
    void filesRewrittenByThePluginAreNoEdits() throws Exception {
        assertEquals(Set.of("mobs/new.yml"), compare(true).stream().filter(ContentSync.Difference::unsaved).map(ContentSync.Difference::path).collect(Collectors.toSet()));
        assertFalse(compare(true).stream().filter(file -> file.path().equals("mobs/edited.yml")).anyMatch(file -> file.isTakenOver(false)));
        assertTrue(compare(true).stream().filter(file -> file.path().equals("mobs/both.yml")).allMatch(file -> file.isTakenOver(false)));
    }

    private List<ContentSync.Difference> compare(boolean rewritten) throws Exception {
        return sync.compare(git, lastPull, List.of(new ContentSync.Target("mobs/", live, rewritten)), Map.of());
    }

    private String read(String name) throws Exception {
        return Files.readString(live.resolve(name + ".yml"));
    }

    private void commit() throws Exception {
        git.add().addFilepattern(".").call();
        git.add().addFilepattern(".").setUpdate(true).call();
        git.commit().setMessage("change").setAuthor("test", "test@example.com").setCommitter("test", "test@example.com").setSign(false).call();
    }
}
