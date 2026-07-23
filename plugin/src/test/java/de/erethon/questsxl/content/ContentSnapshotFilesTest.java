package de.erethon.questsxl.content;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ContentSnapshotFilesTest {

    @TempDir
    Path root;

    @Test
    void swapsAndRestoresExactlyTheFilesOwnedByBothSnapshots() throws Exception {
        ContentSnapshot previous = snapshot(
                source("quests/shared.yml", "old: true\n"),
                source("events/old-only.yml", "enabled: true\n"));
        ContentSnapshot next = snapshot(
                source("quests/shared.yml", "new: true\n"),
                source("events/new-only.yml", "enabled: true\n"));
        ContentSnapshotFiles.replace(root, previous, next);

        ContentSnapshotFiles.replace(root, next, previous);
        assertEquals("old: true\n", Files.readString(root.resolve("quests/shared.yml")));
        assertEquals("enabled: true\n", Files.readString(root.resolve("events/old-only.yml")));
        assertFalse(Files.exists(root.resolve("events/new-only.yml")));

        ContentSnapshotFiles.replace(root, previous, next);
        assertEquals("new: true\n", Files.readString(root.resolve("quests/shared.yml")));
        assertEquals("enabled: true\n", Files.readString(root.resolve("events/new-only.yml")));
        assertFalse(Files.exists(root.resolve("events/old-only.yml")));
    }

    private static ContentSnapshot snapshot(ContentSource... sources) {
        List<CompiledContent> documents = java.util.Arrays.stream(sources)
                .map(source -> new CompiledContent(source, new YamlConfiguration()))
                .toList();
        return new ContentSnapshot(documents, new SymbolGraph(java.util.Map.of(), List.of()));
    }

    private static ContentSource source(String path, String yaml) {
        return new ContentSource(ContentKind.QUEST, path, path, yaml);
    }
}
